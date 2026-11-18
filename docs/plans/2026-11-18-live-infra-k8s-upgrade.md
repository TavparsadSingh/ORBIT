# ORBIT Live Infrastructure & Kubernetes Upgrade Implementation Plan

> **Execution:** Follow this plan task-by-task within the user-authorized scope. This session executes Tasks 1–4 and commits to `main`.

**Goal:** Make the Docker Compose stack, Kind cluster automation, workload identity, and the `@Profile("k8s")` Kubernetes adapter operable end-to-end, and add real microservice endpoints plus a concurrent load/incident generator for live demos.

**Architecture:** Configuration-only fixes reconnect Compose observability and the frontend Nginx proxy; workload identity is unified on the Kubernetes object name (`<service>-service`) from seed data through `kubectl` argv; the adapter verifies live Deployment status instead of shadow state; a zero-dependency Python load generator closes the demo loop by creating an ORBIT incident from observed telemetry.

**Tech Stack:** Docker Compose, Kind, kubectl, Spring Boot 3.5/Java 21, FastAPI/Python 3.12, React 19/TypeScript/Vite/Nginx, PowerShell.

---

## Task 1: Compose, observability, frontend build args, backend image

**Files:**
- Modify: `docker-compose.yml`
- Modify: `backend/src/main/resources/application.yml`
- Create: `infrastructure/prometheus/prometheus.yml`
- Create: `infrastructure/grafana/provisioning/datasources/prometheus.yml`
- Create: `infrastructure/grafana/provisioning/dashboards/dashboards.yml`
- Modify: `frontend/Dockerfile`
- Modify: `frontend/src/config/env.ts`
- Modify: `backend/src/main/java/com/orbit/backend/config/CorsConfig.java`
- Modify: `backend/Dockerfile`

**Steps:**
1. Replace `ORBIT_AI_SERVICE_URL` with `AI_SERVICE_BASE_URL=http://ai-service:8000`; set `JWT_SECRET` to a ≥32-character value; delete `ORBIT_SECURITY_JWT_SECRET`.
2. Mount standalone Prometheus config into `/etc/prometheus/prometheus.yml`; mount Grafana datasource + dashboard provider files and the existing dashboard JSON.
3. Add `ARG VITE_API_BASE_URL=/api/v1` and `ARG VITE_USE_MOCK=false` before `npm run build`, exported as build-time env.
4. Normalize relative API base URLs in `env.ts`.
5. Allow `http://localhost` and `http://127.0.0.1` in CORS.
6. Install architecture-aware `kubectl` in the backend runtime image and expose `KUBECONFIG`.
7. Verify with `docker compose config`.

## Task 2: Kind config, real microservices, `weather-service`, bring-up script

**Files:**
- Modify: `services/orders-service/app.py`, `services/payments-service/app.py`, `services/inventory-service/app.py`
- Create: `services/weather-service/app.py`, `requirements.txt`, `Dockerfile`
- Modify: `infrastructure/k8s/deployments.yaml`
- Modify: `infrastructure/kind/kind-config.yaml`
- Create: `scripts/setup-kind.ps1`
- Modify: `services/README.md`

**Steps:**
1. Add thread-safe domain state, real endpoints, and Prometheus counters/gauges to the three existing services while preserving `/health`, `/metrics`, `/api/info`, `/admin/fault`.
2. Create `weather-service` with live-shaped weather for supported cities and the same operational surface.
3. Add weather Deployment + ClusterIP Service to `infrastructure/k8s/deployments.yaml`.
4. Remove unused Kind `extraPortMappings` and document ClusterIP access via `kubectl port-forward`.
5. Write an idempotent `scripts/setup-kind.ps1` that builds/loads four images, applies manifests, waits for rollout, and seeds `RELEASE_TAG=v1.0.1` on `orders-service`.
6. Syntax-check all Python files and parse all YAML/JSON.

## Task 3: Align workload identity

**Files:**
- Modify: `backend/src/main/java/com/orbit/backend/service/ClusterRuntime.java`
- Modify: `backend/src/main/java/com/orbit/backend/service/ClusterRuntimeService.java`
- Modify: `backend/src/main/java/com/orbit/backend/service/KubernetesClusterAdapter.java`
- Modify: `backend/src/main/java/com/orbit/backend/service/DataInitializer.java`
- Modify: `backend/src/main/java/com/orbit/backend/controller/ServiceController.java`
- Test: `backend/src/test/java/com/orbit/backend/KubernetesClusterAdapterTest.java`
- Test: `backend/src/test/java/com/orbit/backend/ClusterRuntimeServiceTest.java`

**Steps:**
1. Carry an explicit workload name through `registerWorkload`; default to the service name.
2. Seed `orders-service`, `payments-service`, `inventory-service` in `orbit-demo` with matching `workloadName`.
3. Resolve adapter targets as `workloadName -> serviceName -> serviceId`; use `app=<workloadName>` selectors; log deployment and selector per call.
4. Add tests asserting exact `deployment/<name>` and `-l app=<name>` argv for all four services (including dynamic `weather-service`).

## Task 4: Harden live execution and add load generator

**Files:**
- Modify: `backend/src/main/java/com/orbit/backend/service/KubernetesClusterAdapter.java`
- Create: `scripts/load_test.py`
- Test: `backend/src/test/java/com/orbit/backend/KubernetesClusterAdapterTest.java`

**Steps:**
1. Keep all mutations argv-only; assert exact commands in tests.
2. Fail closed with `503 KUBERNETES_UNAVAILABLE`; return `INCONCLUSIVE` when live state cannot be read.
3. Parse `kubectl get deployment ... -o json` and require `availableReplicas >= 1`, `updatedReplicas >= 1`, and `observedGeneration == generation` for `SUCCESS`.
4. Write `scripts/load_test.py` with stdlib concurrency, RPS/p95/2xx/5xx reporting, and an opt-in incident trigger with login support.

## Verification

1. `docker compose config`
2. Python compile + YAML/JSON parse for `infrastructure/` and `services/`
3. `ai-service\.venv\Scripts\python.exe -m pytest -q`
4. `mvn test` in `backend/`
5. `npm test`, `npm run lint`, `npm run build` in `frontend/`
6. Commit with the requested message.
