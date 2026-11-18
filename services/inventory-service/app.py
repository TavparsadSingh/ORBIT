"""
ORBIT Demo Microservice — Inventory Service
Tracks stock levels and warehouse catalog, health check, Prometheus metrics,
and runtime fault injection for ORBIT closed-loop recovery evaluation.
"""

import asyncio
import os
import time
from typing import Any, Dict, List, Optional
from fastapi import FastAPI, HTTPException, Request
from fastapi.responses import PlainTextResponse
from pydantic import BaseModel, Field

SERVICE_NAME = "inventory-service"
SERVICE_VERSION = os.getenv("SERVICE_VERSION", "v1.0.0")

app = FastAPI(
    title="ORBIT Inventory Service",
    description="Demo microservice for ORBIT inventory and catalog failure recovery",
    version=SERVICE_VERSION,
)

# Operational State
STATE = {
    "fail_mode": "healthy",  # "healthy", "crash", "oom", "latency"
    "latency_seconds": 0.0,
    "start_time": time.time(),
    "request_count": 0,
    "error_count": 0,
    "oom_buffer": [],  # type: List[bytes]
    "stock": {
        "item-101": {"name": "Kubernetes Cluster Node", "available": 42},
        "item-102": {"name": "Ingress Load Balancer", "available": 18},
        "item-103": {"name": "Persistent Volume 500GB", "available": 85},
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
    quantity: int = Field(gt=0)


@app.middleware("http")
async def monitor_and_fault_middleware(request: Request, call_next):
    STATE["request_count"] += 1

    # Inject simulated latency if configured
    if STATE["fail_mode"] == "latency" and not request.url.path.startswith("/admin"):
        delay = STATE["latency_seconds"]
        await asyncio.sleep(delay)

    try:
        response = await call_next(request)
        if response.status_code >= 500:
            STATE["error_count"] += 1
        return response
    except Exception:
        STATE["error_count"] += 1
        raise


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
    is_healthy = 1 if STATE["fail_mode"] == "healthy" else 0
    buffer_bytes = sum(len(chunk) for chunk in STATE["oom_buffer"])
    base_memory = 30 * 1024 * 1024  # Base ~30MB
    estimated_memory = base_memory + buffer_bytes

    metrics_text = (
        f"# HELP http_requests_total Total number of HTTP requests processed.\n"
        f"# TYPE http_requests_total counter\n"
        f'http_requests_total{{service="{SERVICE_NAME}"}} {STATE["request_count"]}\n'
        f"# HELP http_request_errors_total Total number of HTTP 5xx errors returned.\n"
        f"# TYPE http_request_errors_total counter\n"
        f'http_request_errors_total{{service="{SERVICE_NAME}"}} {STATE["error_count"]}\n'
        f"# HELP process_resident_memory_bytes Resident memory size in bytes.\n"
        f"# TYPE process_resident_memory_bytes gauge\n"
        f'process_resident_memory_bytes{{service="{SERVICE_NAME}"}} {estimated_memory}\n'
        f"# HELP service_health_status Binary health status (1 = healthy, 0 = degraded).\n"
        f"# TYPE service_health_status gauge\n"
        f'service_health_status{{service="{SERVICE_NAME}"}} {is_healthy}\n'
    )
    return PlainTextResponse(content=metrics_text, media_type="text/plain; version=0.0.4")


@app.get("/api/info")
def service_info() -> Dict[str, Any]:
    """Service metadata and active fault status."""
    return {
        "service": SERVICE_NAME,
        "version": SERVICE_VERSION,
        "fail_mode": STATE["fail_mode"],
        "uptime_seconds": int(time.time() - STATE["start_time"]),
        "requests_processed": STATE["request_count"],
        "errors_encountered": STATE["error_count"],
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

    STATE["fail_mode"] = mode

    if mode == "healthy":
        STATE["latency_seconds"] = 0.0
        STATE["oom_buffer"].clear()
    elif mode == "latency":
        STATE["latency_seconds"] = max(0.1, (req.latency_ms or 2000) / 1000.0)
    elif mode == "oom":
        for _ in range(4):
            STATE["oom_buffer"].append(b"\x00" * (16 * 1024 * 1024))
    elif mode == "crash":
        pass

    return {
        "status": "acknowledged",
        "service": SERVICE_NAME,
        "active_mode": mode,
        "latency_seconds": STATE["latency_seconds"],
        "simulated_memory_mb": sum(len(b) for b in STATE["oom_buffer"]) // (1024 * 1024),
    }


@app.get("/api/inventory")
def list_inventory():
    """Business logic endpoint: list current warehouse stock."""
    if STATE["fail_mode"] == "crash":
        raise HTTPException(status_code=503, detail="Inventory Redis store disconnected")
    return {"catalog": STATE["stock"], "service": SERVICE_NAME}


@app.post("/api/inventory/reserve")
def reserve_stock(req: ReserveStockRequest):
    """Business logic endpoint: reserve items."""
    if STATE["fail_mode"] == "crash":
        raise HTTPException(status_code=503, detail="Inventory lock manager unavailable")

    stock_item = STATE["stock"].get(req.item_id)
    if not stock_item:
        raise HTTPException(status_code=404, detail=f"Item {req.item_id} not found")

    if stock_item["available"] < req.quantity:
        raise HTTPException(status_code=409, detail="Insufficient stock")

    stock_item["available"] -= req.quantity
    return {
        "item_id": req.item_id,
        "reserved": req.quantity,
        "remaining": stock_item["available"],
        "service": SERVICE_NAME,
    }


if __name__ == "__main__":
    import uvicorn
    uvicorn.run("app:app", host="0.0.0.0", port=8002, reload=False)
