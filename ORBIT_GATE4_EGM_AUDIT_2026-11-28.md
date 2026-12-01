# ORBIT Gate 4 Readiness Audit (EGM Review)

**Date:** 2026-11-28 (Asia/Kolkata)  
**Repository:** `A:\AI-Projects\ORBIT-deepseek-phase1`  
**Branch:** `agent/deepseek-phase1`  
**Base Commit (HEAD):** `c28ab96a24b33269db9e32138c9f7d2b9da634c6` (uncommitted Phase 1, Gate 2, and Gate 3 work in working tree)  
**Plan:** `ORBIT_FAST_TRACK_PLAN_2026-11-27.md`  
**Implementation Log:** `ORBIT_IMPLEMENTATION_LOG_2026-11-27.md`  
**Audit Mode:** Read-only code inspection + read-only runtime checks (`docs/` untouched; no source or cluster mutations)

---

## 1. Executive Verdict

**Gate 4 Status: NOT READY (Blocked on P0/P1 runtime, configuration, and UI/contract gaps).**

The core backend safety boundaries (target credential/context validation, selector-bound Deployment registration, fresh-evidence incident intake, fingerprint v2 approval binding, allow-listed execution, and fresh post-action verification) are largely implemented in the uncommitted working tree. However, **end-to-end Gate 4 execution has never been run**, and several concrete blockers prevent a user from completing the workflow out of the box:

1. **No UI to configure or enable a `ClusterTarget`** (`createClusterTarget` / `updateClusterTarget` exist in `httpApi.ts`, but no UI component calls them; `DataInitializer` seeds `local-kind` as `enabled = false`).
2. **Compose & environment wiring mismatches**:
   - `docker-compose.yml` defaults `SPRING_PROFILES_ACTIVE` to `k8s` (omitting `postgres`), sets `SPRING_JPA_HIBERNATE_DDL_AUTO: update`, omits `PROMETHEUS_URL=http://prometheus:9090`, and mounts `./infrastructure/kubeconfig` which **does not exist** on disk.
   - `application-postgres.yml` still contains a hardcoded `orbit.jwt.secret` fallback (`orbit-agentic-devops-jwt-signing-secret-key-32-chars-min-secure-2026`).
   - `ai-service/app/config.py` and `docker-compose.yml` default `OLLAMA_MODEL` to `qwen2.5-coder:7b`, whereas the host Ollama instance only has `qwen3.5:4b-q4_K_M` installed.
   - `backend/Dockerfile` pins `kubectl` `v1.31.4` against Kind Kubernetes `v1.37.0` (6 minor versions behind).
3. **Live-mode UI & adapter shortcuts still exposed**:
   - `PolicyApprovalSection.tsx` imports `setMockActionPolicy` from `mockApi.ts` and renders a mock guardrail toggle in live mode.
   - `VerificationSection.tsx` exposes `SIMULATE_FAILED` / `SIMULATE_INCONCLUSIVE` in live mode, and `KubernetesClusterAdapter.verifyAction()` still honors those modes while returning `source: "KUBERNETES"`.
   - `DashboardPage.tsx` and `ServiceDetailsPage.tsx` still render legacy `NewIncidentModal` (hardcoded `svc-orders` IDs) and `FaultInjector` (which hits a disabled `501` endpoint).
4. **Diagnosis / Evidence contract gaps**:
   - `IncidentController.requestDiagnosis()` does not store `recommendation` at top-level `modelMetadata`, forcing `generateRecommendation()` to make a duplicate `/ai/v1/diagnose` call.
   - `KubernetesClusterAdapter.gatherEvidenceCore()` populates `evidence.deployment` from the unpopulated `workloadCache` (`0/0` replicas, missing `image`, `revision`, `previousRevision`, `updatedAt`), and `collectPrometheusMetrics()` omits `state` (which `EvidenceSection.tsx` renders) and emits numeric `value` (which risks `TypeError` in `workflow.py` if a Latency rule matches).

---

## 2. End-to-End Gate 4 Workflow Trace

| Step | Expected Gate 4 Behavior | Actual Code Path & Status | Gaps / Risks |
|---|---|---|---|
| **1. Configure Target** | Operator creates/enables a project-scoped `ClusterTarget` with read-only kubeconfig ref, context, and allowed namespaces. | **Backend:** `ClusterTargetController` (`POST/GET/PUT /api/v1/projects/{projectId}/cluster-targets`) → `ClusterTargetService` → `KubeconfigResolver.validate()`. Enforces `PROJECT_ADMIN` / `ADMIN`, read-only file, no symlinks/traversal, exec-plugin allowlist, exact `kubectl config get-contexts -o name`.<br>**Frontend:** `DashboardPage.tsx` lists targets read-only; `httpApi.ts` defines `createClusterTarget`/`updateClusterTarget`. | **P0:** **No UI component calls `createClusterTarget` or `updateClusterTarget`.** `DataInitializer` seeds `local-kind` with `enabled=false`. `infrastructure/kubeconfig` does not exist on disk. |
| **2. Register Deployment** | Operator registers a real Kubernetes `Deployment` with exact `matchLabels` selector. | **Backend:** `ServiceController.registerService()` (`POST /api/v1/projects/{projectId}/services`) → `ClusterTargetService` → `KubernetesClusterAdapter.validateWorkload()`. Verifies target enabled, namespace allowed, `workloadKind == "Deployment"`, exact `spec.selector.matchLabels` match, and unambiguous Deployment in namespace.<br>**Frontend:** `RegisterServiceModal.tsx` selects enabled target, allowed namespace, workload name, and `matchLabels` pair. | **P2:** `RegisterServiceModal.tsx` supports only a single `key=value` label pair in the UI (backend supports 1–32 pairs). |
| **3. Live Health & Evidence** | Dashboard/Services show real `KUBERNETES` health with `source`, `observedAt`, `stale`, and `reason`. | **Backend:** `ServiceController.toSummary()` / `toDetails()` → `KubernetesClusterAdapter.getHealthSnapshot()` reads `deployment,pods` with 3s coalesce, 10s max age, and detects incomplete rollouts (`updated < desired` → `DEGRADED`).<br>**Frontend:** `DashboardPage.tsx` and `ServicesPage.tsx` poll `getServices()`. | **P1:** `DashboardPage.tsx` and `ServicesPage.tsx` do **not** render `source`, `observedAt`, `stale`, or `reason`. `ServiceDetailsPage.tsx` shows `lastScannedAt` only. `gatherEvidenceCore()` puts `0/0` replicas and omits `image`/`revision`/`previousRevision` in `evidence.deployment`. `collectPrometheusMetrics()` omits `state`. |
| **4. Cause Failure & Investigate** | Real failure in disposable Kind Deployment → operator clicks Investigate → incident created only on fresh `DEGRADED`/`UNHEALTHY` K8s state. | **Backend:** `IncidentController.createIncident()` (`POST /api/v1/incidents`) requires `source == "KUBERNETES"`, `!stale`, `observedAt` within 120s, status in `{UNHEALTHY, DEGRADED}`. `POST /services/{id}/inject-fault` fails closed (`501 LIVE_FAULT_INJECTION_DISABLED`).<br>**Frontend:** `ServiceDetailsPage.tsx` has `Investigate` button. | **P1:** `ServiceDetailsPage.tsx` still renders `<FaultInjector />` (always fails with 501) and enables `Investigate` when `service.status !== 'HEALTHY'` (including `UNKNOWN`, which backend rejects with 409). `DashboardPage.tsx` still renders `NewIncidentModal` with hardcoded `svc-orders` IDs. |
| **5. Ask Orbit (Chat)** | Operator discusses live workload evidence with selectable configured provider; read-only; external API consent enforced. | **Backend:** `AgentController.chat()` (`POST /api/v1/agent/chat`) requires fresh `KUBERNETES` snapshot, reachable cluster evidence (`rawPods` stripped), validates history (≤10 turns), enforces `externalDataConsent` for `openai-compatible`, calls `AiClientService.chat()`.<br>**AI:** `main.py` `/ai/v1/chat` sanitizes inputs, enforces 64 KiB cap, calls `providers.invoke_chat()`, validates strict `AgentReplyModel`.<br>**Frontend:** `AskOrbitDrawer.tsx` filters to fresh `KUBERNETES` services, lists configured providers, enforces consent checkbox. | **P0:** Host Ollama has `qwen3.5:4b-q4_K_M`, but default `OLLAMA_MODEL` is `qwen2.5-coder:7b` → `probe_provider` / `invoke_chat` will fail with 503 unless overridden. |
| **6. Diagnose & Validate Proposal** | Diagnosis uses fresh evidence and configured AI provider; recommendation is validated by PolicyEngine; missing/invalid AI fails closed. | **Backend:** `IncidentController.requestDiagnosis()` → `AiClientService.requestDiagnosis()` → `DIAGNOSTIC_GRAPH` (4 nodes) → `IncidentController.generateRecommendation()` → `normalizeToolName()` → `PolicyEngine.evaluatePolicy()`.<br>**AI:** `workflow.py` + `llm.py` fail closed (`ProviderUnavailable`) when provider unavailable or citations invalid. | **P1:** `requestDiagnosis()` omits `recommendation` from `modelMetadata`, so `generateRecommendation()` always makes a **second** `/ai/v1/diagnose` call. `extractAiRecommendation()` passes `inc.getServiceId().toString()` as `"service"` instead of `svc.getName()`. |
| **7. Human Approval** | Operator approves/rejects pending action; approval binds v2 fingerprint to exact target, namespace, selector, workload, action, and params. | **Backend:** `ApprovalController.approve()` / `reject()` → `ActionTransitionService.decideApproval()` (transactional, computes `FINGERPRINT_VERSION = 2` canonical JSON).<br>**Frontend:** `PolicyApprovalSection.tsx` displays policy & Approve/Reject buttons. | **P1:** `PolicyApprovalSection.tsx` renders a **"Test Policy Guardrail"** button wired to `setMockActionPolicy` from `mockApi.ts` even in live mode. |
| **8. Controlled Action Execution** | Only approved, policy-passed, identity-confirmed, fingerprint-matching actions execute via bounded `kubectl`. | **Backend:** `ActionController.executeAction()` checks `OPERATOR`/`ADMIN` role, `APPROVED` decision, target enabled, `confirmWorkloadIdentity()`, `fingerprintMatches()`, strict JSON params (`RESTART`/`SCALE 1–5`/`ROLLBACK` with fresh `getRollbackHistory()`), recomputes `PolicyEngine`, executes `ClusterRuntime`, marks `EXECUTED`. | **P1 (Runtime Packaging):** `backend/Dockerfile` pins `kubectl v1.31.4` against Kind `v1.37.0` (6 minor versions skew). |
| **9. Fresh Verification & Audit** | Post-action verification reads fresh live K8s state newer than `executedAt`; inconclusive/failed stays non-resolved; audit timeline persisted. | **Backend:** `ActionController.verifyAction()` requires `OPERATOR`/`ADMIN` and `EXECUTED` status; enforces `observedAt.isAfter(executedAt)` and `source in {KUBERNETES, SIMULATOR}`; persists `execution_result.verification` and `VERIFICATION_COMPLETED` audit log.<br>**Frontend:** `VerificationSection.tsx` + `AuditSection.tsx`. | **P1:** `VerificationSection.tsx` exposes `SIMULATE_FAILED` / `SIMULATE_INCONCLUSIVE` in live mode, and `KubernetesClusterAdapter.verifyAction()` still honors those flags while returning `source: "KUBERNETES"`. |

---

## 3. Read-Only Runtime Checks Performed (2026-11-28 IST)

All checks were strictly read-only; no Kind workloads, database rows, or files under `docs/` were modified.

| Check | Command / Target | Observed Result |
|---|---|---|
| **Git state** | `git branch --show-current`, `git rev-parse HEAD`, `git status --short`, `git status --short -- docs` | Branch `agent/deepseek-phase1`, HEAD `c28ab96a24b33269db9e32138c9f7d2b9da634c6`, uncommitted Phase 1/Gate 2/Gate 3 work present, `docs/` clean. |
| **Running containers** | `docker ps --format "table {{.Names}}\t{{.Status}}\t{{.Ports}}"` | Running: `orbit-phase1-pg` (`55432`), `orbit-postgres` (`5432`, healthy), `orbit-grafana` (`3000`), `orbit-prometheus` (`9090`), and 3 Kind nodes. **Not running:** `orbit-backend`, `orbit-ai-service`, `orbit-frontend`. |
| **Kind cluster** | `kubectl --context kind-orbit-cluster get nodes -o wide` | 3/3 nodes `Ready`, Kubernetes `v1.37.0`. |
| **Demo workloads** | `kubectl --context kind-orbit-cluster -n orbit-demo get deployments,pods -o wide` | `inventory-service` `2/2`, `orders-service` `2/2`, `payments-service` `2/2`, `weather-service` `1/1`; all 7 Pods `Running`. |
| **Cluster RBAC** | `kubectl --context kind-orbit-cluster -n orbit-demo get serviceaccount,role,rolebinding` | `serviceaccount/orbit-controller-sa`, `role/orbit-bounded-operator`, `rolebinding/orbit-bounded-operator-binding` present. |
| **Host `kubectl`** | `kubectl version --client` | Client `v1.36.1` (within ±1 minor version of Kind `v1.37.0`). |
| **Host Ollama** | `GET http://127.0.0.1:11434/api/tags` | Reachable; installed model: `qwen3.5:4b-q4_K_M` (`qwen2.5-coder:7b` is **not** installed). |
| **Prometheus** | `GET http://127.0.0.1:9090/api/v1/targets` | `prometheus` target `up`; `orbit-demo-host-services` targets `down` (expected while host services are stopped). |
| **Compose config** | `docker compose config --quiet` | Exited `0`. |
| **Kubeconfig dir** | `Test-Path infrastructure/kubeconfig` | `False` (directory does not exist). |

---

## 4. Tests That Do Not Yet Prove Gate 4 Runtime Behavior

- **Unit & mock-seam tests** (recorded in `ORBIT_IMPLEMENTATION_LOG_2026-11-27.md` as 141 backend, 135 frontend, 18 AI):
  - `KubernetesClusterAdapterTest` overrides `runKubectl` with a stubbed seam; it does not prove live `kubectl` against Kind `v1.37.0` or container `kubectl v1.31.4`.
  - `ai-service/tests/test_ai_service.py` and `test_providers.py` mock HTTP calls to Ollama/OpenAI; they do not prove live inference with `qwen3.5:4b-q4_K_M` against `/ai/v1/diagnose` or `/ai/v1/chat` (including strict JSON output compliance and latency).
  - `ActionTransitionServiceIntegrationTest` and `PostgresProfileRouteTest` run against H2 in-memory DB, not live PostgreSQL 17 with Flyway V1–V5.
  - No end-to-end test exercises the running Compose/host stack (`frontend` → `backend` → `ai-service` → `postgres` → `kind-orbit-cluster`) from target creation through real Deployment failure, diagnosis, approval, rollback, and fresh verification.

---

## 5. Prioritized Gate 4 Readiness Checklist

### P0 — Blockers Preventing End-to-End Execution

1. **Provide a UI or documented operator flow to create & enable a `ClusterTarget` + mount a read-only kubeconfig**
   - **Files:** `frontend/src/pages/DashboardPage.tsx`, `frontend/src/components/service/RegisterServiceModal.tsx`, `frontend/src/services/api/httpApi.ts` (`createClusterTarget`, `updateClusterTarget`), `docker-compose.yml` (`ORBIT_KUBECONFIG_HOST_DIR`).
   - **Fix:** Add a Cluster Target management modal/controls on `DashboardPage.tsx` (for `PROJECT_ADMIN`/`ADMIN`) or explicitly scope Gate 4 target creation to the API/bootstrap runbook with a prepared read-only `<dir>/local-kind.yaml`.
2. **Fix Compose profile, DDL, Prometheus URL, and Ollama model configuration**
   - **Files:** `docker-compose.yml` (lines 42–43, 54, 73), `ai-service/app/config.py` (line 6), `backend/src/main/resources/application-postgres.yml` (line 35).
   - **Fix:**
     - Set `SPRING_PROFILES_ACTIVE: ${SPRING_PROFILES_ACTIVE:-postgres,k8s}` and remove `SPRING_JPA_HIBERNATE_DDL_AUTO: update` in `docker-compose.yml`.
     - Pass `PROMETHEUS_URL: http://prometheus:9090` to `backend` in `docker-compose.yml`.
     - Set `OLLAMA_MODEL` to an installed model (`qwen3.5:4b-q4_K_M`) or pull `qwen2.5-coder:7b` before running Gate 4.
     - Remove the hardcoded `orbit.jwt.secret` from `application-postgres.yml` (use `${JWT_SECRET:}` so startup fails closed if unset).

### P1 — Safety, Contract, and Truthfulness Gaps

3. **Remove mock/demo controls from live UI & `KubernetesClusterAdapter`**
   - **Files:** `frontend/src/components/incident/PolicyApprovalSection.tsx` (lines 10, 31–47, 101–124), `frontend/src/components/incident/VerificationSection.tsx` (lines 18–22), `backend/src/main/java/com/orbit/backend/service/KubernetesClusterAdapter.java` (`verifyAction` lines 975–987), `frontend/src/pages/ServiceDetailsPage.tsx` (line 167), `frontend/src/pages/DashboardPage.tsx` (lines 127–143).
   - **Fix:** Gate `setMockActionPolicy`, `SIMULATE_FAILED`/`SIMULATE_INCONCLUSIVE`, `FaultInjector`, and `NewIncidentModal` behind explicit `env.useMock` (or remove them from live mode), and reject `SIMULATE_*` modes in `KubernetesClusterAdapter.verifyAction()`.
4. **Surface live health provenance (`source`, `observedAt`, `stale`, `reason`) in `DashboardPage` and `ServicesPage`**
   - **Files:** `frontend/src/pages/DashboardPage.tsx`, `frontend/src/pages/ServicesPage.tsx`, `frontend/src/pages/ServiceDetailsPage.tsx`.
   - **Fix:** Render `source`, `observedAt`, `stale`, and `reason` on service rows/cards; disable `Investigate` on `ServiceDetailsPage` unless `source === 'KUBERNETES' && !stale && (status === 'DEGRADED' || status === 'UNHEALTHY')`.
5. **Fix `gatherEvidenceCore()` deployment snapshot, Prometheus metric shape, and duplicate `/ai/v1/diagnose` call**
   - **Files:** `backend/src/main/java/com/orbit/backend/service/KubernetesClusterAdapter.java` (lines 669–676, 941–945), `backend/src/main/java/com/orbit/backend/controller/IncidentController.java` (lines 372–378, 523), `ai-service/app/graph/workflow.py` (line 168).
   - **Fix:** Populate `evidence.deployment` from live `kubectl get deployment` (`image`, `revision`, `previousRevision`, `replicas`, `availableReplicas`, `updatedAt`); format `collectPrometheusMetrics` `value` as string + include `state`; store `recommendation` in `DiagnosisEntity.modelMetadata` so `generateRecommendation()` does not re-run `/ai/v1/diagnose`.
6. **Align container `kubectl` version with Kind `v1.37.0`**
   - **File:** `backend/Dockerfile` (line 23: `ARG KUBECTL_VERSION=v1.31.4`).
   - **Fix:** Bump `KUBECTL_VERSION` to `v1.36.1` (or `v1.37.0`) so containerized `kubectl` satisfies Kubernetes version-skew policy (±1 minor version).

### P2 — Usability & Multi-Label Support

7. **Support multi-key `matchLabels` in `RegisterServiceModal.tsx`** (currently limited to 1 key-value pair).

---

## 6. Safe Isolated Test Procedure for Remaining Gaps

1. **Checkpoint first:** Commit the current `agent/deepseek-phase1` working tree before any Gate 4 edits or branch work.
2. **Prepare an isolated kubeconfig:** Export a read-only kubeconfig for `kind-orbit-cluster` scoped to `orbit-demo` into a dedicated host directory (e.g. `ORBIT_KUBECONFIG_HOST_DIR`) with `local-kind.yaml` marked read-only (`attrib +R`).
3. **Run isolated PostgreSQL V5 migration check:** Against disposable `orbit-phase1-pg` (`127.0.0.1:55432`) with `SPRING_PROFILES_ACTIVE=postgres,k8s` and `JAVA_TOOL_OPTIONS=-Duser.timezone=UTC`, verify clean Flyway V1–V5 + Hibernate `validate`.
4. **Verify AI service live with installed Ollama model:** Start `ai-service` with `OLLAMA_MODEL=qwen3.5:4b-q4_K_M`, verify `GET /ai/v1/health` returns `status: UP` and `providerReachable: true`, and exercise `/ai/v1/chat` and `/ai/v1/diagnose` against a sample evidence payload.
5. **Exercise Gate 4 on a disposable Kind Deployment:** Deploy a temporary `orbit-gate4-smoke` Deployment in `orbit-demo` (revision 1 healthy, then `kubectl set image` to a non-existent tag for revision 2 → `ImagePullBackOff` / `DEGRADED`). Drive the full ORBIT loop:
   `create/enable ClusterTarget` → `register Deployment` → `verify live DEGRADED health` → `Ask Orbit` → `Investigate (POST /incidents)` → `Diagnose` → `Recommend` → `Approve` → `Execute rollback to rev 1` → `Verify fresh SUCCESS` → `Inspect Audit`.
   Then delete only the disposable `orbit-gate4-smoke` Deployment.

---

## 7. Summary: Verified vs. Unverified & Smallest Safe Next Step

- **Verified:** Git branch/HEAD/dirty state; Kind `v1.37.0` 3/3 nodes Ready; `orbit-demo` workloads and `orbit-bounded-operator` RBAC present; host `kubectl v1.36.1`; host Ollama reachable with `qwen3.5:4b-q4_K_M` only; `docker compose config --quiet` passes; `infrastructure/kubeconfig` absent; `docs/` untouched; exact code paths and contract mismatches documented above.
- **Unverified:** Full backend/frontend/AI test suites in this audit session (not re-run; prior counts cited from `ORBIT_IMPLEMENTATION_LOG_2026-11-27.md`); live `qwen3.5:4b-q4_K_M` JSON-schema compliance in `/ai/v1/diagnose` and `/ai/v1/chat`; live V5 PostgreSQL startup with `postgres,k8s`; Docker Compose image build and runtime; end-to-end Gate 4 failure → rollback → fresh verification on Kind.
- **Smallest safe next step:** Commit/checkpoint the current `agent/deepseek-phase1` changes, then fix the **P0** items (`docker-compose.yml` profile/Prometheus/Ollama model defaults, `application-postgres.yml` hardcoded JWT secret, and `ClusterTarget` creation UI or runbook) before running the isolated `orbit-gate4-smoke` Deployment test.
