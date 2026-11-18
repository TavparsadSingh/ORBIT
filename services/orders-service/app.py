"""
ORBIT Demo Microservice — Orders Service
Coordinates order creation and listing, exposes health/Prometheus endpoints,
and supports runtime fault injection for ORBIT closed-loop failure scenarios.
"""

import asyncio
import os
import threading
import time
from collections import deque
from typing import Any, Dict, List, Optional

from fastapi import FastAPI, HTTPException, Request
from fastapi.responses import PlainTextResponse
from pydantic import BaseModel, Field

SERVICE_NAME = "orders-service"
SERVICE_VERSION = os.getenv("SERVICE_VERSION", "v1.0.0")
MAX_CONCURRENT_REQUESTS = int(os.getenv("MAX_CONCURRENT_REQUESTS", "64"))
MAX_RECENT_ORDERS = 100

app = FastAPI(
    title="ORBIT Orders Service",
    description="Demo microservice for ORBIT Kubernetes diagnosis and recovery",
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
    "orders_created": 0,
    "orders_rejected": 0,
    "revenue_total": 0.0,
    "recent_orders": deque(maxlen=MAX_RECENT_ORDERS),
    "oom_buffer": [],  # type: List[bytes]
}


class FaultInjectionRequest(BaseModel):
    mode: str = Field(
        ...,
        description="Fault mode: 'healthy', 'crash', 'oom', or 'latency'",
        examples=["healthy", "crash", "oom", "latency"],
    )
    latency_ms: Optional[int] = Field(
        default=2000,
        description="Simulated latency in milliseconds when mode is 'latency'",
    )


class OrderItem(BaseModel):
    item_id: str = Field(min_length=1)
    quantity: int = Field(gt=0, le=1000)
    unit_price: float = Field(gt=0.0)


class CreateOrderRequest(BaseModel):
    customer_id: str = Field(min_length=1)
    items: List[OrderItem] = Field(min_length=1, max_length=50)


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
    """Shed load with a retryable 503 instead of exhausting worker threads."""
    with LOCK:
        active = STATE["active_requests"]
    if active > MAX_CONCURRENT_REQUESTS:
        with LOCK:
            STATE["orders_rejected"] += 1
        raise HTTPException(
            status_code=503,
            detail=f"{SERVICE_NAME} overloaded: {active} concurrent requests",
            headers={"Retry-After": "1"},
        )


def _ensure_healthy(operation: str) -> None:
    _ensure_capacity()
    with LOCK:
        mode = STATE["fail_mode"]
    if mode == "crash":
        raise HTTPException(status_code=503, detail=f"Orders database unavailable during {operation}")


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
        orders_created = STATE["orders_created"]
        orders_rejected = STATE["orders_rejected"]
        revenue_total = STATE["revenue_total"]
        recent_count = len(STATE["recent_orders"])
        buffer_bytes = sum(len(chunk) for chunk in STATE["oom_buffer"])

    is_healthy = 1 if mode == "healthy" else 0
    average_latency = (latency_total / request_count) if request_count else 0.0
    estimated_memory = 32 * 1024 * 1024 + buffer_bytes + recent_count * 512  # Base ~32MB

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
        "# HELP orders_created_total Orders created successfully.\n"
        "# TYPE orders_created_total counter\n"
        f'orders_created_total{{service="{SERVICE_NAME}"}} {orders_created}\n'
        "# HELP orders_rejected_total Orders rejected under load or during faults.\n"
        "# TYPE orders_rejected_total counter\n"
        f'orders_rejected_total{{service="{SERVICE_NAME}"}} {orders_rejected}\n'
        "# HELP orders_revenue_total Total value of created orders.\n"
        "# TYPE orders_revenue_total counter\n"
        f'orders_revenue_total{{service="{SERVICE_NAME}"}} {revenue_total:.2f}\n'
        "# HELP orders_recent_count Orders currently retained in the recent-orders buffer.\n"
        "# TYPE orders_recent_count gauge\n"
        f'orders_recent_count{{service="{SERVICE_NAME}"}} {recent_count}\n'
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
            "orders_created": STATE["orders_created"],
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
            STATE["latency_seconds"] = max(0.1, (req.latency_ms or 2000) / 1000.0)
        elif mode == "oom":
            # Allocate 64MB chunks into buffer to spike memory metric
            for _ in range(4):
                STATE["oom_buffer"].append(b"\x00" * (16 * 1024 * 1024))

        return {
            "status": "acknowledged",
            "service": SERVICE_NAME,
            "active_mode": mode,
            "latency_seconds": STATE["latency_seconds"],
            "simulated_memory_mb": sum(len(b) for b in STATE["oom_buffer"]) // (1024 * 1024),
        }


@app.get("/api/orders")
def list_orders(limit: int = 20) -> Dict[str, Any]:
    """Business logic endpoint: list the most recent customer orders."""
    _ensure_healthy("order listing")
    capped_limit = max(1, min(limit, MAX_RECENT_ORDERS))

    with LOCK:
        orders = list(STATE["recent_orders"])[-capped_limit:]
        orders.reverse()
        total_created = STATE["orders_created"]

    return {
        "orders": orders,
        "returned": len(orders),
        "total_created": total_created,
        "service": SERVICE_NAME,
    }


@app.post("/api/orders")
def create_order(req: CreateOrderRequest) -> Dict[str, Any]:
    """Business logic endpoint: place a customer order."""
    _ensure_healthy("order creation")

    total_amount = round(sum(item.quantity * item.unit_price for item in req.items), 2)
    order_id = f"ORD-{int(time.time() * 1000) % 1000000}"

    order = {
        "order_id": order_id,
        "customer_id": req.customer_id,
        "item_count": sum(item.quantity for item in req.items),
        "total_amount": total_amount,
        "currency": "USD",
        "status": "CREATED",
        "created_at": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        "service": SERVICE_NAME,
    }

    with LOCK:
        STATE["recent_orders"].append(dict(order))
        STATE["orders_created"] += 1
        STATE["revenue_total"] = round(STATE["revenue_total"] + total_amount, 2)

    return order


if __name__ == "__main__":
    import uvicorn

    uvicorn.run("app:app", host="0.0.0.0", port=8000, reload=False)
