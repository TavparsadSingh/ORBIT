"""
ORBIT Demo Microservice — Weather Service
Serves realistic current conditions and a five-day forecast for a small set of
cities, with health, Prometheus metrics, and runtime fault injection.
No external API key or network access is required.
"""

import asyncio
import math
import os
import threading
import time
from typing import Any, Dict, List, Optional

from fastapi import FastAPI, HTTPException, Request
from fastapi.responses import PlainTextResponse
from pydantic import BaseModel, Field

SERVICE_NAME = "weather-service"
SERVICE_VERSION = os.getenv("SERVICE_VERSION", "v1.0.0")
MAX_CONCURRENT_REQUESTS = int(os.getenv("MAX_CONCURRENT_REQUESTS", "64"))

app = FastAPI(
    title="ORBIT Weather Service",
    description="Demo microservice for ORBIT live weather traffic and failure recovery",
    version=SERVICE_VERSION,
)

LOCK = threading.Lock()

# City climate profiles. Values are tuned to look plausible, not to be a
# meteorological source of record.
CITIES: Dict[str, Dict[str, Any]] = {
    "delhi": {
        "display_name": "Delhi",
        "country": "IN",
        "base_temp_c": 31.0,
        "base_humidity": 46,
        "base_aqi": 168,
        "conditions": ["Haze", "Sunny", "Partly cloudy"],
    },
    "tokyo": {
        "display_name": "Tokyo",
        "country": "JP",
        "base_temp_c": 22.0,
        "base_humidity": 64,
        "base_aqi": 42,
        "conditions": ["Partly cloudy", "Light rain", "Clear"],
    },
    "london": {
        "display_name": "London",
        "country": "GB",
        "base_temp_c": 15.0,
        "base_humidity": 76,
        "base_aqi": 35,
        "conditions": ["Overcast", "Drizzle", "Partly cloudy"],
    },
    "new york": {
        "display_name": "New York",
        "country": "US",
        "base_temp_c": 20.0,
        "base_humidity": 55,
        "base_aqi": 48,
        "conditions": ["Clear", "Humid", "Scattered showers"],
    },
}

CITY_ALIASES = {
    "newyork": "new york",
    "new-york": "new york",
    "nyc": "new york",
    "new_delhi": "delhi",
    "newdelhi": "delhi",
}

STATE: Dict[str, Any] = {
    "fail_mode": "healthy",  # "healthy", "crash", "oom", "latency"
    "latency_seconds": 0.0,
    "start_time": time.time(),
    "request_count": 0,
    "error_count": 0,
    "active_requests": 0,
    "latency_total_seconds": 0.0,
    "latency_max_seconds": 0.0,
    "forecasts_served": 0,
    "unknown_city_total": 0,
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
        default=2000,
        description="Simulated latency in milliseconds when mode is 'latency'",
    )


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
        raise HTTPException(
            status_code=503,
            detail=f"{SERVICE_NAME} overloaded: {active} concurrent requests",
            headers={"Retry-After": "1"},
        )


def _resolve_city(city: str) -> Dict[str, Any]:
    normalized = " ".join(city.strip().lower().replace("_", " ").split())
    normalized = CITY_ALIASES.get(normalized, normalized)
    profile = CITIES.get(normalized)
    if profile is None:
        with LOCK:
            STATE["unknown_city_total"] += 1
        raise HTTPException(
            status_code=404,
            detail=f"Unknown city '{city}'. Supported: Delhi, Tokyo, London, New York",
        )
    return profile


def _current_conditions(profile: Dict[str, Any], city_key: str) -> Dict[str, Any]:
    """Deterministic daily/hourly variation so repeated calls stay coherent."""
    now = time.gmtime()
    hour_fraction = (now.tm_hour + now.tm_min / 60.0) / 24.0
    day = now.tm_yday
    seed = sum(ord(ch) for ch in city_key)

    daily_swing = 6.0 * math.sin((hour_fraction - 0.25) * 2 * math.pi)
    seasonal = 3.0 * math.sin((day + seed) / 58.0)
    temperature = round(profile["base_temp_c"] + daily_swing + seasonal, 1)

    humidity = int(
        max(18, min(96, profile["base_humidity"] + 12 * math.sin((hour_fraction + 0.5) * 2 * math.pi)))
    )
    aqi = int(max(8, profile["base_aqi"] + 24 * math.sin((day + seed) / 11.0)))
    condition = profile["conditions"][(day + seed) % len(profile["conditions"])]

    if aqi <= 50:
        aqi_category = "Good"
    elif aqi <= 100:
        aqi_category = "Moderate"
    elif aqi <= 150:
        aqi_category = "Unhealthy for Sensitive Groups"
    elif aqi <= 200:
        aqi_category = "Unhealthy"
    else:
        aqi_category = "Very Unhealthy"

    return {
        "city": profile["display_name"],
        "country": profile["country"],
        "observed_at": time.strftime("%Y-%m-%dT%H:%M:%SZ", now),
        "temperature_c": temperature,
        "feels_like_c": round(temperature + (0.08 * humidity) - 3.0, 1),
        "humidity_percent": humidity,
        "condition": condition,
        "wind_kph": round(abs(9 + 7 * math.sin((day + seed) / 5.0)), 1),
        "aqi": aqi,
        "aqi_category": aqi_category,
        "visibility_km": round(max(1.5, 12.0 - aqi / 25.0), 1),
    }


def _build_forecast(profile: Dict[str, Any], city_key: str) -> List[Dict[str, Any]]:
    day_names = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"]
    now = time.gmtime()
    seed = sum(ord(ch) for ch in city_key)
    forecast: List[Dict[str, Any]] = []

    for offset in range(1, 6):
        day_index = now.tm_yday + offset
        swing = 4.0 * math.sin((day_index + seed) / 4.3)
        high = round(profile["base_temp_c"] + 5.0 + swing, 1)
        low = round(profile["base_temp_c"] - 4.0 + swing, 1)
        condition = profile["conditions"][(day_index + seed) % len(profile["conditions"])]
        forecast.append(
            {
                "day": day_names[(now.tm_wday + offset) % 7],
                "date": time.strftime("%Y-%m-%d", time.gmtime(time.time() + offset * 86400)),
                "high_c": high,
                "low_c": low,
                "condition": condition,
                "precipitation_probability": int(abs(35 * math.sin((day_index + seed) / 3.1))),
            }
        )
    return forecast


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
        forecasts_served = STATE["forecasts_served"]
        unknown_city_total = STATE["unknown_city_total"]
        rejected_total = STATE["rejected_total"]
        buffer_bytes = sum(len(chunk) for chunk in STATE["oom_buffer"])

    is_healthy = 1 if mode == "healthy" else 0
    average_latency = (latency_total / request_count) if request_count else 0.0
    estimated_memory = 28 * 1024 * 1024 + buffer_bytes  # Base ~28MB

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
        "# HELP weather_forecasts_served_total Forecast responses served.\n"
        "# TYPE weather_forecasts_served_total counter\n"
        f'weather_forecasts_served_total{{service="{SERVICE_NAME}"}} {forecasts_served}\n'
        "# HELP weather_unknown_city_total Requests for unsupported cities.\n"
        "# TYPE weather_unknown_city_total counter\n"
        f'weather_unknown_city_total{{service="{SERVICE_NAME}"}} {unknown_city_total}\n'
        "# HELP weather_rejected_requests_total Requests rejected under load.\n"
        "# TYPE weather_rejected_requests_total counter\n"
        f'weather_rejected_requests_total{{service="{SERVICE_NAME}"}} {rejected_total}\n'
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
            "supported_cities": [city["display_name"] for city in CITIES.values()],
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


@app.get("/api/weather/{city}")
def get_weather(city: str) -> Dict[str, Any]:
    """Business logic endpoint: live-shaped current conditions and forecast."""
    _ensure_capacity()
    with LOCK:
        mode = STATE["fail_mode"]
    if mode == "crash":
        raise HTTPException(status_code=503, detail="Weather upstream provider unavailable")

    profile = _resolve_city(city)
    city_key = profile["display_name"].lower()
    current = _current_conditions(profile, city_key)
    forecast = _build_forecast(profile, city_key)

    with LOCK:
        STATE["forecasts_served"] += 1

    return {
        "current": current,
        "forecast": forecast,
        "source": "orbit-weather-simulator",
        "service": SERVICE_NAME,
    }


@app.get("/api/weather")
def list_supported_cities() -> Dict[str, Any]:
    """Discovery endpoint for supported cities."""
    return {
        "cities": [city["display_name"] for city in CITIES.values()],
        "service": SERVICE_NAME,
    }


if __name__ == "__main__":
    import uvicorn

    uvicorn.run("app:app", host="0.0.0.0", port=8003, reload=False)
