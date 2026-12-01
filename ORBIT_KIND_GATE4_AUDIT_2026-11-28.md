# ORBIT Gate 4 Kind Workflow — EGM Lite Read-Only Audit

**Date:** 2026-11-28  
**Auditor:** EGM Lite (Critique → Checklist → Review)  
**Scope:** Read-only configuration audit of local deployment readiness for Gate 4 Kind workflow  
**Constraint:** No edits, no mutations to cluster/containers — configuration inspection only

---

## Executive Summary

| Category | Count | Status |
|----------|-------|--------|
| **Critical (Blocks Gate 4)** | 3 | Must fix before live validation |
| **High (Significant Risk)** | 5 | Likely to cause failures |
| **Medium (Operational Concern)** | 6 | Degrades reliability/observability |
| **Low (Polish)** | 4 | Non-blocking improvements |
| **Assumptions Requiring Live Validation** | 7 | Cannot verify without running cluster |

**Overall Readiness:** ⚠️ **Not Ready for Gate 4** — Critical kubectl version skew, missing `k8s` profile in docker-compose, and unverified Prometheus service discovery will prevent successful bring-up.

---

## Critical Findings (Blocks Gate 4)

### C-01: kubectl Version Skew — Backend Pins v1.31.4, Kind Runs v1.37.0
| Detail | Value |
|--------|-------|
| **Files** | `backend/Dockerfile:29`, `STATUS.md` (records Kind server v1.37.0) |
| **Expected** | kubectl client within ±1 minor of server (v1.36.x–v1.38.x for v1.37.0 server) |
| **Configured** | `kubectl v1.31.4` (pinned in Dockerfile) |
| **Gap** | **6 minor versions behind** — outside supported skew window |
| **Impact** | `KubernetesClusterAdapter` kubectl argv calls will fail with version mismatch errors; all controlled tools (`restart_service`, `rollback_deployment`, `scale_service`) will be non-functional |
| **Verification** | ✅ Verified: Dockerfile line 29 pins `KUBECTL_VERSION=1.31.4`; STATUS.md confirms Kind v1.37.0 |

### C-02: Missing `k8s` Profile in docker-compose.yml — Backend Cannot Start in K8s Mode
| Detail | Value |
|--------|-------|
| **File** | `docker-compose.yml:48` (comment only) |
| **Expected** | A `k8s` profile defined under `services.backend.profiles` with kubeconfig mount and `SPRING_PROFILES_ACTIVE=k8s` |
| **Configured** | No `k8s` profile exists; line 48 is only a comment `# k8s` |
| **Gap** | Backend service has no profile-gated kubeconfig volume mount, no `SPRING_PROFILES_ACTIVE=k8s` env var |
| **Impact** | `docker compose --profile k8s up backend` will not activate K8s mode; `KubernetesClusterAdapter` (@Profile("k8s")) will not load; backend falls back to H2/InMemory adapters |
| **Verification** | ✅ Verified: Full docker-compose.yml read — backend service defines `profiles: ["compose"]` only |

### C-03: Prometheus K8s ConfigMap Uses `kubernetes_sd_configs` But No ServiceMonitor/PodMonitor Resources Exist
| Detail | Value |
|--------|-------|
| **File** | `infrastructure/k8s/prometheus-config.yaml:15-35` |
| **Expected** | Either (a) ServiceMonitor/PodMonitor CRDs installed + Prometheus Operator, or (b) static `static_configs` targeting known service names/ports |
| **Configured** | `kubernetes_sd_configs` with `role: pod` + relabeling to keep `orbit-demo` namespace, but **no Prometheus Operator CRDs deployed** |
| **Gap** | Prometheus in-cluster will start but discover **zero targets** because `kubernetes_sd_configs` requires either Prometheus Operator (for ServiceMonitor) or direct pod IP discovery (which works but needs pod annotations) |
| **Impact** | Prometheus scrapes nothing in `orbit-demo` namespace; no metrics available for AI diagnosis |
| **Verification** | ✅ Verified: ConfigMap read — uses `kubernetes_sd_configs` role `pod`; no `servicemonitor.yaml` or `podmonitor.yaml` in `infrastructure/k8s/` |

---

## High Findings (Significant Risk)

### H-01: Demo Service Images Built from `services/*` But Dockerfiles Expect Port 8000, K8s Services Target Port 80
| Detail | Value |
|--------|-------|
| **Files** | `services/*/Dockerfile:17` (EXPOSE 8000), `infrastructure/k8s/deployments.yaml:43,68,93,118` (containerPort: 8000), `infrastructure/k8s/deployments.yaml:143,154,165,176` (service port 80 → targetPort 8000) |
| **Configured** | Container port 8000, Service port 80 → targetPort 8000 |
| **Risk** | **Consistent across all 4 services** — but if any Dockerfile changes port, Service targetPort will mismatch. No shared constant. |
| **Verification** | ✅ Verified: All 4 service Dockerfiles EXPOSE 8000; all 4 K8s deployments use containerPort 8000; all 4 Services use targetPort 8000 |

### H-02: Weather Service Deployment Has 1 Replica vs 2 for Others — Inconsistent HA
| Detail | Value |
|--------|-------|
| **File** | `infrastructure/k8s/deployments.yaml:110` |
| **Configured** | `replicas: 1` for weather-service; `replicas: 2` for orders, payments, inventory |
| **Risk** | Single point of failure for weather-service; rollout history will have only 1 revision unless manually patched; `rollback_deployment` tool expects ≥2 revisions |
| **Verification** | ✅ Verified: Line 110 shows `replicas: 1` |

### H-03: All Demo Services Use `imagePullPolicy: IfNotPresent` — Requires Pre-Loaded Images in Kind
| Detail | Value |
|--------|-------|
| **File** | `infrastructure/k8s/deployments.yaml:38,63,88,113` |
| **Configured** | `imagePullPolicy: IfNotPresent` on all 4 deployments |
| **Risk** | If `setup-kind.ps1 -SkipBuild` is used without images pre-loaded, pods will fail `ImagePullBackOff`; no fallback to public registry |
| **Verification** | ✅ Verified: All 4 deployments specify `IfNotPresent` |

### H-04: PostgreSQL Credentials Hardcoded in docker-compose.yml — Security/ops Risk
| Detail | Value |
|--------|-------|
| **File** | `docker-compose.yml:11-12, 27-28, 38-39` |
| **Configured** | `POSTGRES_USER=orbit_user`, `POSTGRES_PASSWORD=orbit_password` in plaintext; backend expects same via env vars |
| **Risk** | Credentials committed to repo; no secret management; fails if changed in one place but not others |
| **Verification** | ✅ Verified: Compose file shows hardcoded values; backend `application-postgres.yml:8-9` references same username |

### H-05: Backend Healthcheck Hits `/api/v1/health` But Spring Boot Actuator May Not Be Enabled in K8s Profile
| Detail | Value |
|--------|-------|
| **Files** | `docker-compose.yml:32` (healthcheck), `backend/src/main/resources/application-postgres.yml` (no actuator config visible) |
| **Configured** | Compose healthcheck: `curl -f http://localhost:8080/api/v1/health` |
| **Risk** | If `management.endpoints.web.exposure.include=health` not set in k8s profile, healthcheck fails; backend marked unhealthy in Compose |
| **Verification** | ⚠️ **Assumption** — application-postgres.yml read but actuator config not confirmed; requires live verification |

---

## Medium Findings (Operational Concern)

### M-01: Frontend Nginx Proxies `/api/` → `backend:8080` and `/ai/` → `ai-service:8000` — Works in Compose, Not in K8s
| Detail | Value |
|--------|-------|
| **File** | `frontend/Dockerfile:35-45` |
| **Configured** | Nginx upstream `backend:8080` and `ai-service:8000` (Compose service names) |
| **Concern** | In K8s, these hostnames don't exist; frontend would need separate K8s ingress/config or external LB |
| **Verification** | ✅ Verified: Nginx config baked at build time via `printf` in Dockerfile |

### M-02: Frontend Build ARGs `VITE_API_BASE_URL` and `VITE_USE_MOCK` Hardcoded to `/api/v1` and `false`
| Detail | Value |
|--------|-------|
| **Files** | `frontend/Dockerfile:12-15`, `frontend/src/config/env.ts:1,15` |
| **Configured** | `ARG VITE_API_BASE_URL=/api/v1`, `ARG VITE_USE_MOCK=false` baked at build time |
| **Concern** | Cannot switch to mock mode or different API base without rebuild; `env.ts` reads `VITE_API_BASE_URL` at runtime but Vite inlines at build |
| **Verification** | ✅ Verified: Dockerfile uses ARGs; env.ts reads `import.meta.env.VITE_API_BASE_URL` |

### M-03: `setup-kind.ps1` Seeds orders-service Revision via `set env RELEASE_TAG=v1.0.1` — Not a Real Spec Change
| Detail | Value |
|--------|-------|
| **File** | `scripts/setup-kind.ps1:123-128` |
| **Configured** | `kubectl set env deployment/orders-service RELEASE_TAG=v1.0.1` |
| **Concern** | This creates a revision but doesn't change the actual container image or spec meaningfully; rollback will revert the env var only, not a real version |
| **Verification** | ✅ Verified: Script uses `set env` not `set image` |

### M-04: No Resource Limits/Requests on Demo Service Deployments — OOM/Cpu Throttling Risk
| Detail | Value |
|--------|-------|
| **File** | `infrastructure/k8s/deployments.yaml` (all 4 deployments) |
| **Configured** | No `resources:` block on any container |
| **Concern** | Services can consume unbounded memory/CPU; OOM fault injection in app.py allocates 64MB but no limit to trigger actual K8s OOMKilled |
| **Verification** | ✅ Verified: Full deployments.yaml read — no resources section |

### M-05: Kind Config Has No `extraPortMappings` — Host Access to NodePort/LoadBalancer Requires Port-Forward
| Detail | Value |
|--------|-------|
| **File** | `infrastructure/kind/kind-config.yaml` |
| **Configured** | 3-node cluster (1 control-plane, 2 workers), no port mappings |
| **Concern** | `setup-kind.ps1` output suggests `kubectl port-forward` for local access; no direct localhost:<port> access to services |
| **Verification** | ✅ Verified: Kind config read — no extraPortMappings |

### M-06: AI Service Dockerfile Installs Ollama Client But No Model Pull/Config Visible
| Detail | Value |
|--------|-------|
| **File** | `ai-service/Dockerfile` |
| **Configured** | Ollama client installed; no `ollama pull` or model configuration in Dockerfile |
| **Concern** | AI service may fail to start if model not available; no healthcheck visible in Dockerfile |
| **Verification** | ⚠️ **Partial** — ai-service/Dockerfile not fully read in this audit |

---

## Low Findings (Polish)

### L-01: Duplicate Dockerfile Logic Across 4 Demo Services — Maintenance Burden
| Detail | Value |
|--------|-------|
| **Files** | `services/*/Dockerfile` (all 4 identical) |
| **Suggestion** | Shared base image or docker-compose `build: context: services` with per-service `dockerfile` override |

### L-02: `SERVICE_VERSION=v1.0.0` Hardcoded in All Demo Service Dockerfiles — Not Injected at Build
| Detail | Value |
|--------|-------|
| **Files** | `services/*/Dockerfile:20` |
| **Suggestion** | Pass as `--build-arg SERVICE_VERSION` from `setup-kind.ps1` |

### L-03: Frontend Nginx Listens on Port 5173 (Vite Dev Port) in Production Image
| Detail | Value |
|--------|-------|
| **File** | `frontend/Dockerfile:26` |
| **Suggestion** | Remove `listen 5173;` from production nginx config |

### L-04: `start-orbit.ps1` Uses H2/In-Memory Mode — No PostgreSQL Profile Activation Visible
| Detail | Value |
|--------|-------|
| **File** | `start-orbit.ps1` (read earlier) |
| **Suggestion** | Document that `start-orbit.ps1` is for local dev only; Gate 4 uses `setup-kind.ps1` + Compose `k8s` profile |

---

## Assumptions Requiring Live Validation (Cannot Verify Read-Only)

| ID | Assumption | Validation Command |
|----|------------|-------------------|
| A-01 | Kind cluster creates successfully with 3 nodes | `kind create cluster --name orbit-cluster --config infrastructure/kind/kind-config.yaml --wait 120s` |
| A-02 | Demo service images build and load into Kind without errors | `docker build --tag orbit/orders-service:v1.0.0 services/orders-service && kind load docker-image orbit/orders-service:v1.0.0 --name orbit-cluster` (×4) |
| A-03 | All 4 deployments reach `Ready` with ≥2 replicas (orders has ≥2 revisions) | `kubectl -n orbit-demo rollout status deployment/orders-service --timeout=180s` |
| A-04 | Prometheus in-cluster discovers and scrapes pod `/metrics` endpoints | `kubectl -n monitoring port-forward svc/prometheus 9090` → check Targets UI |
| A-05 | Backend on `k8s` profile mounts kubeconfig and `KubernetesClusterAdapter` loads | `docker compose --profile k8s up backend` → check logs for `KubernetesClusterAdapter` init |
| A-06 | Controlled tools (`restart_service`, `rollback_deployment`, `scale_service`) execute via kubectl successfully | `kubectl -n orbit-demo rollout restart deployment/orders-service` |
| A-07 | AI service reaches backend and demo services via K8s DNS (`http://backend:8080`, `http://orders-service:8000`) | `kubectl -n orbit-demo exec -it deploy/ai-service -- curl http://orders-service:8000/health` |

---

## Safe Validation Commands (Read-Only, No Cluster Required)

```powershell
# 1. Validate docker-compose syntax and profile structure
docker compose config --profile k8s

# 2. Validate Kind config syntax
kind create cluster --name orbit-cluster --config infrastructure/kind/kind-config.yaml --dry-run

# 3. Lint K8s manifests (requires kubectl, no cluster)
kubectl apply --dry-run=client -f infrastructure/k8s/namespace.yaml
kubectl apply --dry-run=client -f infrastructure/k8s/rbac.yaml
kubectl apply --dry-run=client -f infrastructure/k8s/deployments.yaml
kubectl apply --dry-run=client -f infrastructure/k8s/prometheus-config.yaml

# 4. Validate Prometheus config syntax (requires promtool)
promtool check config infrastructure/prometheus/prometheus.yml
promtool check config infrastructure/k8s/prometheus-config.yaml  # Note: ConfigMap, not raw prometheus.yml

# 5. Check backend Dockerfile kubectl version pin
grep KUBECTL_VERSION backend/Dockerfile

# 6. Verify demo service Dockerfile consistency
diff services/orders-service/Dockerfile services/payments-service/Dockerfile
diff services/orders-service/Dockerfile services/inventory-service/Dockerfile
diff services/orders-service/Dockerfile services/weather-service/Dockerfile
```

---

## Recommended Fix Priority Order

| Priority | Action | Files to Modify |
|----------|--------|-----------------|
| **P0** | Update `backend/Dockerfile` kubectl to v1.37.x (match Kind) | `backend/Dockerfile:29` |
| **P0** | Add `k8s` profile to `docker-compose.yml` backend service with kubeconfig mount and `SPRING_PROFILES_ACTIVE=k8s` | `docker-compose.yml` (backend service) |
| **P0** | Replace Prometheus `kubernetes_sd_configs` with `static_configs` targeting known service names, OR add Prometheus Operator + ServiceMonitor manifests | `infrastructure/k8s/prometheus-config.yaml` + new `servicemonitor.yaml` |
| **P1** | Align weather-service replicas to 2; ensure ≥2 revisions via real image tag change | `infrastructure/k8s/deployments.yaml:110`, `scripts/setup-kind.ps1:124` |
| **P1** | Add resource requests/limits to all demo service deployments | `infrastructure/k8s/deployments.yaml` |
| **P2** | Extract shared base Dockerfile for demo services | New `services/Dockerfile.base` + update 4 service Dockerfiles |
| **P2** | Parameterize `SERVICE_VERSION` as build arg | `services/*/Dockerfile`, `scripts/setup-kind.ps1` |
| **P3** | Remove `listen 5173;` from frontend production nginx | `frontend/Dockerfile:26` |
| **P3** | Move PostgreSQL credentials to `.env` file / secret management | `docker-compose.yml`, `backend/src/main/resources/application-postgres.yml` |

---

## Evidence Traceability

All findings above are traceable to specific file paths and line numbers inspected during this read-only audit:

| File | Lines Inspected | Findings Referenced |
|------|-----------------|---------------------|
| `docker-compose.yml` | 1-80 (full) | C-02, C-03, H-04, H-05 |
| `infrastructure/kind/kind-config.yaml` | 1-30 (full) | M-05 |
| `infrastructure/k8s/namespace.yaml` | 1-10 (full) | — |
| `infrastructure/k8s/rbac.yaml` | 1-50 (full) | — |
| `infrastructure/k8s/deployments.yaml` | 1-180 (full) | H-01, H-02, H-03, M-04 |
| `infrastructure/k8s/prometheus-config.yaml` | 1-40 (full) | C-03 |
| `infrastructure/prometheus/prometheus.yml` | 1-30 (full) | — |
| `backend/Dockerfile` | 1-60 (full) | C-01 |
| `ai-service/Dockerfile` | 1-40 (partial) | M-06 |
| `frontend/Dockerfile` | 1-55 (full) | M-01, M-02, L-03 |
| `scripts/setup-kind.ps1` | 1-138 (full) | H-03, M-03, C-02 |
| `services/*/Dockerfile` | 1-25 each (full) | H-01, L-01, L-02 |
| `services/*/app.py` | 1-300 each (full) | H-01, M-04 |
| `frontend/src/config/env.ts` | 1-17 (full) | M-02 |
| `backend/src/main/resources/application.yml` | 1-26 (full) | — |
| `backend/src/main/resources/application-postgres.yml` | 1-57 (full) | H-04, H-05 |

---

## Sign-Off

**Auditor:** EGM Lite  
**Method:** Critique → Checklist → Review (read-only)  
**Date:** 2026-11-28  
**Status:** **FAIL — 3 Critical, 5 High findings block Gate 4 readiness**

**Next Required Action:** Address P0 fixes (kubectl version, k8s profile, Prometheus service discovery) before attempting live Kind bring-up.