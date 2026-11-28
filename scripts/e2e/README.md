# ORBIT Gate 4 End-to-End Acceptance Runner

## Purpose

This runner executes the complete ORBIT Gate 4 acceptance sequence (14 steps) on a local Kind cluster, implementing the full Intent → Evidence → Reasoning → Control → Verification loop with hard safety boundaries and truthful reporting.

## Acceptance Steps (14)

1. **Prerequisites & Authentication** — Cluster reachable, API/AI service healthy, operator authenticated (JWT from `ORBIT_USERNAME`/`ORBIT_PASSWORD`)
2. **Disposable Namespace** — Create unique `orbit-gate4-<suffix>` namespace; refuses protected namespaces (`default`, `kube-system`, `kube-public`, `kube-node-lease`, `orbit-demo`)
3. **Test Deployment** — Deploy v1 (healthy image) to the test namespace; wait for rollout
4. **ORBIT Service Registration** — `POST /api/v1/projects/{id}/services` registering the Deployment (name, namespace, image)
5. **Live Health Verification** — `GET /api/v1/services/{id}` with KUBERNETES-sourced health; BLOCKED if provenance not exposed
6. **Failure Injection** — Patch Deployment to v2 (bad image); wait for UNHEALTHY/DEGRADED
7. **Investigation / Incident** — `POST /api/v1/incidents` with fresh evidence bundle; verifies `status=OPEN`, `action.state=RECOMMENDED`
8. **Evidence Collection** — Validates bundle contains `kubernetes{namespace,deployment,podSelector,clusterReachable,runtime,prometheusUrl}`, `deployment{}`, `pods[]`, `events[]`, `logs[]`, `rolloutHistory[]`, `metrics[]`, `evidenceWarnings[]`
9. **Ask Orbit (Conversational Agent)** — `GET /api/v1/ai/providers` + `POST /api/v1/agent/chat`; currently BLOCKED (endpoints absent from backend/AI service)
10. **AI Diagnosis** — `POST /api/v1/ai/v1/diagnose` → `DiagnosisResponse{diagnosisId,incidentId,diagnosis{category,confidence,evidenceReferences,modelUsed,securityFlags}}`
11. **AI Recommendation** — `POST /api/v1/ai/v1/intent` → `RecommendationResponse{actionId,action{type,targetServiceId,riskLevel,approvalRequired,reason}}`; validated by PolicyEngine
12. **Human Approval** — `POST /api/v1/approvals/{app-<uuid>}` with body `{comment}`; response `{status,decidedBy}`; requires `APPROVED`
13. **Controlled Action Execution** — `POST /api/v1/actions/{action-<uuid>}/execute` (verifyMode `AUTO`/`MANUAL`) → `ActionResource{state}`; only allow-listed tools: `restart_service`, `rollback_deployment`, `scale_service`
14. **Fresh Post-Action Verification & Audit** — `POST /api/v1/actions/{action-<uuid>}/verify` with `{"verifyMode":"AUTO"}` → flat response (`status`,`checks`,`source`,`observedAt`,`verificationId`,`actionId`); `checks.relevantMetrics` not `STALE`/`UNAVAILABLE`; incident `status=RESOLVED`, `action.state=VERIFIED`; audit trail `GET /api/v1/incidents/{id}/audit` with `label` field

## Safety Rules

- Uses only `kind-orbit-cluster` and a unique disposable namespace (never `orbit-demo`, never uppercase)
- Refuses to run if the test namespace already exists
- Recovery goes through ORBIT's approval/action path, never direct `kubectl`
- Defaults to dry-run; requires explicit `--apply` flag for any cluster or API mutation
- Cleans up only resources the runner created (reverse creation order, namespace last)
- Never prints credentials, tokens, or kubeconfig contents (redaction layer in console and JSON)
- Verifies API contracts from source; reports `BLOCKED`/`NOT_RUN` for missing endpoints instead of inventing fields
- `--apply` refused before first mutation when contract blockers exist

## Usage

```bash
# Dry run (default) - validates setup and shows what would happen; exits 2 (INCOMPLETE) if clean, 3 (BLOCKED) if services unreachable
python scripts/e2e/gate4_acceptance.py

# Full execution with mutations (requires --apply)
python scripts/e2e/gate4_acceptance.py --apply

# With custom namespace (must not exist, must match ^orbit-gate4-[a-z0-9]([-a-z0-9]{0,40}[a-z0-9])?$)
python scripts/e2e/gate4_acceptance.py --apply --namespace orbit-gate4-test

# Verbose output
python scripts/e2e/gate4_acceptance.py --apply -v

# Custom API/AI URLs
python scripts/e2e/gate4_acceptance.py --api-url http://host:8080/api/v1 --ai-url http://host:8000
```

## Prerequisites

- Kind cluster `kind-orbit-cluster` running (or `orbit-cluster` from setup-kind.ps1)
- kubectl configured for the Kind cluster
- ORBIT backend, AI service, frontend running (via docker-compose or locally)
- PostgreSQL running and migrated (Flyway V1-V5)
- Ollama with `qwen2.5-coder:7b` model (or configured model)
- Prometheus reachable at `http://localhost:9090`

## Environment Variables

| Variable | Default | Description |
|----------|---------|-------------|
| `KIND_CLUSTER` | `kind-orbit-cluster` | Kind cluster name |
| `ORBIT_API_URL` | `http://localhost:8080/api/v1` | Backend API base URL |
| `ORBIT_AI_URL` | `http://localhost:8000` | AI service URL |
| `KUBECONFIG` | `~/.kube/config` | Kubeconfig path |
| `ORBIT_NAMESPACE` | Auto-generated | Test namespace (must not exist) |
| `ORBIT_DRY_RUN` | `true` | Set to `false` to enable mutations (same as `--apply`) |
| `ORBIT_USERNAME` | `operator` | Operator username for JWT login |
| `ORBIT_PASSWORD` | `orbit` | Operator password for JWT login |

## Output

The runner produces:
- Console logs with step-by-step progress (secrets redacted)
- JSON result file: `scripts/e2e/results/gate4-acceptance-<timestamp>.json`
- Cleanup verification

## Exit Codes

- `0` — **VERIFIED**: All 14 steps `PASS` (no `BLOCKED`, `NOT_RUN`, `FAIL`)
- `1` — **FAILED**: Any step `FAIL` (highest precedence)
- `2` — **INCOMPLETE**: Dry run completed with only `PASS`/`NOT_RUN` (no `BLOCKED`, no `FAIL`)
- `3` — **BLOCKED**: Any step `BLOCKED` (contract gap, unreachable service, etc.) — no `FAIL`
- `4` — **SAFETY_VIOLATION**: Namespace exists, protected namespace used, or safety guard triggered

## Known Contract Blockers (from source at c5272e27)

1. **Namespace policy** — `KubernetesClusterAdapter.DEFAULT_NAMESPACE = "orbit-demo"`; `registerWorkload`/`namespace()` throw `IllegalArgumentException` for any other namespace. Disposable test namespaces cannot be registered.
2. **Service health provenance** — `ProjectServiceDto.ServiceHealthDto` exposes only `readyReplicas`, `restartsLastHour`, fabricated `lastScannedAt`; `ClusterRuntime.getHealthSnapshot`/`ServiceHealthSnapshot` has no controller caller. Step 5 reports `BLOCKED`.
3. **Ask Orbit endpoints** — Frontend calls `GET /api/v1/ai/providers` and `POST /api/v1/agent/chat`; neither exists in backend or AI service (AI service exposes only `/ai/v1/health`, `/ai/v1/intent`, `/ai/v1/diagnose`). Step 9 reports `BLOCKED` in `--apply`, `NOT_RUN` in dry-run.

## Test Suite

```bash
# Run focused hermetic tests (43 tests)
python -m unittest discover -s scripts/e2e/tests
```

Tests cover: namespace safety, step accounting (14 unique steps), dry-run zero-mutation guarantee, unreachable services → BLOCKED/exit 3, apply guard before first mutation, cleanup scoping, API contract regression (ID prefixes, payload shapes, verification freshness, evidence bundle keys, shadow-state detection), full happy path (12 PASS + 2 BLOCKED = BLOCKED/exit 3), failed step halts apply, secret hygiene.