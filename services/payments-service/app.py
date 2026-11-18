"""
ORBIT Demo Microservice — Payments Service
Processes payment transactions, exposes health/Prometheus endpoints, and
supports runtime fault injection for ORBIT closed-loop testing.
"""

import asyncio
import os
import threading
import time
from typing import Any, Dict, List, Optional

from fastapi import FastAPI, HTTPException, Request
from fastapi.responses import PlainTextResponse
from pydantic import BaseModel, Field

SERVICE_NAME = "payments-service"
SERVICE_VERSION = os.getenv("SERVICE_VERSION", "v1.0.0")
MAX_CONCURRENT_REQUESTS = int(os.getenv("MAX_CONCURRENT_REQUESTS", "64"))

app = FastAPI(
    title="ORBIT Payments Service",
    description="Demo microservice for ORBIT payment processing and resilience testing",
    version=SERVICE_VERSION,
)

LOCK = threading.Lock()

STATE: Dict[str, Any] = {
    "fail_mode": "healthy",  # "healthy", "crash", "oom", "latency"
    "latency_seconds": 0.0,
    "start_time": time.time(),
    "request_count": 0,
    "error_count": 0,
    "active_requests": 0,
    "latency_total_seconds": 0.0,
    "latency_max_seconds": 0.0,
    "transactions_settled": 0,
    "transactions_failed": 0,
    "amount_settled": 0.0,
    "rejected_total": 0,
    "oom_buffer": [],  # type: List[bytes]
}


class FaultInjectionRequest(BaseModel):
    mode: str = Field(
        ...,
        description="Fault mode: 'healthy', 'crash', 'oom', or 'latency'",
        examples=["healthy", "crash", "oom", "latency"],
    )
    latency_ms: Optional[int] = Field(
        default=2500,
        description="Simulated latency in milliseconds when mode is 'latency'",
    )


class ChargeRequest(BaseModel):
    order_id: str = Field(min_length=1)
    amount: float = Field(gt=0.0, le=1_000_000.0)
    currency: str = Field(default="USD", min_length=3, max_length=3)
    payment_method: str = Field(default="credit_card")


def _record_request_outcome(status_code: int, elapsed: float) -> None:
    with LOCK:
        if status_code >= 500:
            STATE["error_count"] += 1
        STATE["latency_total_seconds"] += elapsed
        STATE["latency_max_seconds"] = max(STATE["latency_max_seconds"], elapsed)


@app.middleware("http")
async def monitor_and_fault_middleware(request: Request, call_next):
    started = time.perf_counter()
    with LOCK:
        STATE["request_count"] += 1
        STATE["active_requests"] += 1

    try:
        if STATE["fail_mode"] == "latency" and not request.url.path.startswith("/admin"):
            await asyncio.sleep(STATE["latency_seconds"])
        response = await call_next(request)
    except Exception:
        _record_request_outcome(500, time.perf_counter() - started)
        raise
    finally:
        with LOCK:
            STATE["active_requests"] -= 1

    _record_request_outcome(response.status_code, time.perf_counter() - started)
    return response


def _ensure_capacity() -> None:
    with LOCK:
        active = STATE["active_requests"]
    if active > MAX_CONCURRENT_REQUESTS:
        with LOCK:
            STATE["rejected_total"] += 1
            STATE["transactions_failed"] += 1
        raise HTTPException(
            status_code=503,
            detail=f"{SERVICE_NAME} overloaded: {active} concurrent requests",
            headers={"Retry-After": "1"},
        )


@app.get("/health")
def health_check():
    """Liveness and readiness probe endpoint. Returns 503 when degraded/failing."""
    mode = STATE["fail_mode"]
    if mode == "crash":
        raise HTTPException(
            status_code=503,
            detail=f"{SERVICE_NAME} in failure state: simulated CrashLoopBackOff",
        )
    if mode == "oom" and len(STATE["oom_buffer"]) > 0:
        raise HTTPException(
            status_code=503,
            detail=f"{SERVICE_NAME} in failure state: simulated OOMKilled condition",
        )

    return {
        "status": "healthy",
        "service": SERVICE_NAME,
        "version": SERVICE_VERSION,
        "fail_mode": mode,
        "uptime_seconds": int(time.time() - STATE["start_time"]),
    }


@app.get("/metrics", response_class=PlainTextResponse)
def prometheus_metrics():
    """Prometheus text exposition format for Prometheus scraping."""
    with LOCK:
        mode = STATE["fail_mode"]
        request_count = STATE["request_count"]
        error_count = STATE["error_count"]
        active_requests = STATE["active_requests"]
        latency_total = STATE["latency_total_seconds"]
        latency_max = STATE["latency_max_seconds"]
        settled = STATE["transactions_settled"]
        failed = STATE["transactions_failed"]
        amount_settled = STATE["amount_settled"]
        rejected_total = STATE["rejected_total"]
        buffer_bytes = sum(len(chunk) for chunk in STATE["oom_buffer"])

    is_healthy = 1 if mode == "healthy" else 0
    average_latency = (latency_total / request_count) if request_count else 0.0
    estimated_memory = 34 * 1024 * 1024 + buffer_bytes  # Base ~34MB

    metrics_text = (
        "# HELP http_requests_total Total number of HTTP requests processed.\n"
        "# TYPE http_requests_total counter\n"
        f'http_requests_total{{service="{SERVICE_NAME}"}} {request_count}\n'
        "# HELP http_request_errors_total Total number of HTTP 5xx errors returned.\n"
        "# TYPE http_request_errors_total counter\n"
        f'http_request_errors_total{{service="{SERVICE_NAME}"}} {error_count}\n'
        "# HELP http_request_duration_seconds_average Average request duration.\n"
        "# TYPE http_request_duration_seconds_average gauge\n"
        f'http_request_duration_seconds_average{{service="{SERVICE_NAME}"}} {average_latency:.6f}\n'
        "# HELP http_request_duration_seconds_max Maximum observed request duration.\n"
        "# TYPE http_request_duration_seconds_max gauge\n"
        f'http_request_duration_seconds_max{{service="{SERVICE_NAME}"}} {latency_max:.6f}\n'
        "# HELP http_requests_in_flight Requests currently being processed.\n"
        "# TYPE http_requests_in_flight gauge\n"
        f'http_requests_in_flight{{service="{SERVICE_NAME}"}} {active_requests}\n'
        "# HELP payment_transactions_total Payment transactions by outcome.\n"
        "# TYPE payment_transactions_total counter\n"
        f'payment_transactions_total{{service="{SERVICE_NAME}",status="settled"}} {settled}\n'
        f'payment_transactions_total{{service="{SERVICE_NAME}",status="failed"}} {failed}\n'
        "# HELP payment_amount_settled_total Total settled payment amount.\n"
        "# TYPE payment_amount_settled_total counter\n"
        f'payment_amount_settled_total{{service="{SERVICE_NAME}"}} {amount_settled:.2f}\n'
        "# HELP payment_rejected_requests_total Charges rejected under load.\n"
        "# TYPE payment_rejected_requests_total counter\n"
        f'payment_rejected_requests_total{{service="{SERVICE_NAME}"}} {rejected_total}\n'
        "# HELP process_resident_memory_bytes Resident memory size in bytes.\n"
        "# TYPE process_resident_memory_bytes gauge\n"
        f'process_resident_memory_bytes{{service="{SERVICE_NAME}"}} {estimated_memory}\n'
        "# HELP service_health_status Binary health status (1 = healthy, 0 = degraded).\n"
        "# TYPE service_health_status gauge\n"
        f'service_health_status{{service="{SERVICE_NAME}"}} {is_healthy}\n'
    )
    return PlainTextResponse(content=metrics_text, media_type="text/plain; version=0.0.4")


@app.get("/api/info")
def service_info() -> Dict[str, Any]:
    """Service metadata and active fault status."""
    with LOCK:
        return {
            "service": SERVICE_NAME,
            "version": SERVICE_VERSION,
            "fail_mode": STATE["fail_mode"],
            "uptime_seconds": int(time.time() - STATE["start_time"]),
            "requests_processed": STATE["request_count"],
            "errors_encountered": STATE["error_count"],
            "transactions_settled": STATE["transactions_settled"],
        }


@app.post("/admin/fault")
def trigger_fault(req: FaultInjectionRequest) -> Dict[str, Any]:
    """
    Triggers simulated failure classes aligned with ORBIT Phase 1:
    - 'healthy': Clears faults and frees memory
    - 'crash': Simulates CrashLoopBackOff via 503 health check failures
    - 'oom': Rapidly allocates memory to simulate OOMKilled event
    - 'latency': Introduces latency to cause timeout degradation
    """
    mode = req.mode.lower()
    if mode not in {"healthy", "crash", "oom", "latency"}:
        raise HTTPException(
            status_code=400,
            detail=f"Invalid fault mode '{req.mode}'. Allowed: healthy, crash, oom, latency",
        )

    with LOCK:
        STATE["fail_mode"] = mode
        if mode == "healthy":
            STATE["latency_seconds"] = 0.0
            STATE["oom_buffer"].clear()
        elif mode == "latency":
            STATE["latency_seconds"] = max(0.1, (req.latency_ms or 2500) / 1000.0)
        elif mode == "oom":
            for _ in range(4):
                STATE["oom_buffer"].append(b"\x00" * (16 * 1024 * 1024))

        return {
            "status": "acknowledged",
            "service": SERVICE_NAME,
            "active_mode": mode,
            "latency_seconds": STATE["latency_seconds"],
            "simulated_memory_mb": sum(len(b) for b in STATE["oom_buffer"]) // (1024 * 1024),
        }


@app.post("/api/payments/charge")
def charge_payment(req: ChargeRequest) -> Dict[str, Any]:
    """Business logic endpoint: charge a customer payment method."""
    _ensure_capacity()

    with LOCK:
        mode = STATE["fail_mode"]

    if mode == "crash":
        with LOCK:
            STATE["transactions_failed"] += 1
        raise HTTPException(status_code=503, detail="Payment gateway connection timeout")

    transaction_id = f"TXN-{int(time.time() * 1000) % 1000000}"
    with LOCK:
        STATE["transactions_settled"] += 1
        STATE["amount_settled"] = round(STATE["amount_settled"] + req.amount, 2)

    return {
        "transaction_id": transaction_id,
        "order_id": req.order_id,
        "amount": round(req.amount, 2),
        "currency": req.currency.upper(),
        "payment_method": req.payment_method,
        "status": "SETTLED",
        "service": SERVICE_NAME,
    }


@app.post("/api/payments")
def process_payment_legacy(req: ChargeRequest) -> Dict[str, Any]:
    """Backwards-compatible alias for the original /api/payments path."""
    return charge_payment(req)


if __name__ == "__main__":
    import uvicorn

    uvicorn.run("app:app", host="0.0.0.0", port=8001, reload=False)
