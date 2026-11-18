# ORBIT Demo Microservices (`services/`)

This directory contains three containerized Python FastAPI microservices used for ORBIT Kubernetes diagnosis and automated recovery evaluation:

1. **`orders-service`**: Order creation and transaction tracking.
2. **`payments-service`**: Payment processing, authorization, and settlement.
3. **`inventory-service`**: Stock reservation, warehouse catalog, and availability.

---

## 1. Architectural Design & Observability Standards

Every microservice implements identical telemetry and operational endpoints:

| Endpoint | Method | Purpose |
|---|---|---|
| `/health` | `GET` | Kubernetes Liveness & Readiness probe. Returns `200 OK` when healthy, or `503 Service Unavailable` when degraded. |
| `/metrics` | `GET` | Valid Prometheus text exposition format (version 0.0.4) exporting request counts, errors, memory bytes, and health status. |
| `/api/info` | `GET` | Metadata reporting service name, version tag, active `FAIL_MODE`, and uptime. |
| `/admin/fault` | `POST` | Dynamic runtime fault trigger supporting ORBIT's 3 frozen Phase 1 failure modes. |

---

## 2. Runtime Fault Injection API

You can dynamically trigger or recover faults at runtime using `POST /admin/fault`:

### Modes Supported:
1. **`healthy`**: Resets simulated errors, releases memory buffers, and sets latency to 0.
2. **`crash`**: Simulates `CrashLoopBackOff` failure. The service fails `/health` probes with `503 Service Unavailable`, causing Kubernetes kubelet restart loops.
3. **`oom`**: Simulates `OOMKilled` memory exhaustion by allocating 64MB memory chunks into an internal buffer and degrading `/health`.
4. **`latency`**: Injects simulated latency (configurable via `latency_ms`, default 2000ms) to trigger upstream client timeouts.

### Example Fault Triggers (cURL):

```bash
# Inject CrashLoopBackOff on orders-service
curl -X POST http://localhost:8000/admin/fault \
  -H "Content-Type: application/json" \
  -d '{"mode": "crash"}'

# Inject OOMKilled on payments-service
curl -X POST http://localhost:8001/admin/fault \
  -H "Content-Type: application/json" \
  -d '{"mode": "oom"}'

# Inject Latency on inventory-service (3000ms)
curl -X POST http://localhost:8002/admin/fault \
  -H "Content-Type: application/json" \
  -d '{"mode": "latency", "latency_ms": 3000}'

# Reset to healthy
curl -X POST http://localhost:8000/admin/fault \
  -H "Content-Type: application/json" \
  -d '{"mode": "healthy"}'
```

---

## 3. Building & Running with Docker

Each microservice includes an unprivileged multi-stage `Dockerfile` (`python:3.12-slim`, non-root `appuser`, healthcheck configured).

```bash
# Build orders-service
docker build -t orbit/orders-service:v1.0.0 services/orders-service

# Run locally on port 8000
docker run -d --name orders-service -p 8000:8000 orbit/orders-service:v1.0.0
```
