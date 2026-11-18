"""
ORBIT Demo Microservice — Inventory Service
Tracks stock levels and warehouse reservations, exposes health/Prometheus
endpoints, and supports runtime fault injection for ORBIT failure scenarios.
"""

import asyncio
import os
import threading
import time
from typing import Any, Dict, List, Optional

from fastapi import FastAPI, HTTPException, Request
from fastapi.responses import PlainTextResponse
from pydantic import BaseModel, Field

SERVICE_NAME = "inventory-service"
SERVICE_VERSION = os.getenv("SERVICE_VERSION", "v1.0.0")
MAX_CONCURRENT_REQUESTS = int(os.getenv("MAX_CONCURRENT_REQUESTS", "64"))

app = FastAPI(
    title="ORBIT Inventory Service",
    description="Demo microservice for ORBIT inventory and catalog failure recovery",
    version=SERVICE_VERSION,
)

LOCK = threading.Lock()

# Operational state. Every mutation is guarded by LOCK because FastAPI runs
# synchronous endpoints in a worker-thread pool under concurrent load.
STATE: Dict[str, Any] = {
    "fail_mode": "healthy",  # "healthy", "crash", "oom", "latency"
    "latency_seconds": 0.0,
    "start_time": time.time(),
    "request_count": 0,
    "error_count": 0,
    "active_requests": 0,
    "latency_total_seconds": 0.0,
    "latency_max_seconds": 0.0,
    "reserved_total": 0,
    "rejected_total": 0,
    "oom_buffer": [],  # type: List[bytes]
    "stock": {
        "item-101": {"name": "Kubernetes Cluster Node", "available": 42, "reserved": 0},
        "item-102": {"name": "Ingress Load Balancer", "available": 18, "reserved": 0},
        "item-103": {"name": "Persistent Volume 500GB", "available": 85, "reserved": 0},
    },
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


class ReserveStockRequest(BaseModel):
    item_id: str
    quantity: int = Field(gt=0, le=1000)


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
    """Fail fast with a retryable 503 instead of collapsing under load."""
    with LOCK:
        active = STATE["active_requests"]
    if active > MAX_CONCURRENT_REQUESTS:
        with LOCK:
            STATE["rejected_total"] += 1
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
        raise HTTPException(status_code=503, detail=f"Inventory store unavailable during {operation}")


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
        reserved_total = STATE["reserved_total"]
        rejected_total = STATE["rejected_total"]
        buffer_bytes = sum(len(chunk) for chunk in STATE["oom_buffer"])

    is_healthy = 1 if mode == "healthy" else 0
    average_latency = (latency_total / request_count) if request_count else 0.0
    estimated_memory = 30 * 1024 * 1024 + buffer_bytes  # Base ~30MB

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
        "# HELP inventory_reserved_units_total Units reserved successfully.\n"
        "# TYPE inventory_reserved_units_total counter\n"
        f'inventory_reserved_units_total{{service="{SERVICE_NAME}"}} {reserved_total}\n'
        "# HELP inventory_rejected_reservations_total Reservations rejected under load.\n"
        "# TYPE inventory_rejected_reservations_total counter\n"
        f'inventory_rejected_reservations_total{{service="{SERVICE_NAME}"}} {rejected_total}\n'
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
            "reserved_units": STATE["reserved_total"],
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
            for _ in range(4):
                STATE["oom_buffer"].append(b"\x00" * (16 * 1024 * 1024))

        return {
            "status": "acknowledged",
            "service": SERVICE_NAME,
            "active_mode": mode,
            "latency_seconds": STATE["latency_seconds"],
            "simulated_memory_mb": sum(len(b) for b in STATE["oom_buffer"]) // (1024 * 1024),
        }


@app.get("/api/inventory")
def list_inventory() -> Dict[str, Any]:
    """Business logic endpoint: list current warehouse stock."""
    _ensure_healthy("inventory listing")
    with LOCK:
        catalog = {item_id: dict(item) for item_id, item in STATE["stock"].items()}
    return {
        "catalog": catalog,
        "total_available": sum(item["available"] for item in catalog.values()),
        "total_reserved": sum(item["reserved"] for item in catalog.values()),
        "service": SERVICE_NAME,
    }


@app.post("/api/inventory/reserve")
def reserve_stock(req: ReserveStockRequest) -> Dict[str, Any]:
    """Business logic endpoint: reserve items with an atomic stock check."""
    _ensure_healthy("stock reservation")

    with LOCK:
        stock_item = STATE["stock"].get(req.item_id)
        if not stock_item:
            raise HTTPException(status_code=404, detail=f"Item {req.item_id} not found")
        if stock_item["available"] < req.quantity:
            raise HTTPException(status_code=409, detail="Insufficient stock")

        stock_item["available"] -= req.quantity
        stock_item["reserved"] += req.quantity
        STATE["reserved_total"] += req.quantity
        remaining = stock_item["available"]
        reserved = stock_item["reserved"]

    return {
        "item_id": req.item_id,
        "reserved": req.quantity,
        "remaining": remaining,
        "lifetime_reserved": reserved,
        "service": SERVICE_NAME,
    }


if __name__ == "__main__":
    import uvicorn

    uvicorn.run("app:app", host="0.0.0.0", port=8002, reload=False)
