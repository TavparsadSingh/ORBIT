# ORBIT Verification Snapshot

**Date:** 2026-11-26  
**Workspace:** `A:\AI-Projects\ORBIT`  
**Scope:** Backend tests, local Kind health, deployed RBAC, Compose state, Ollama availability  
**Docs boundary:** No files under `docs/` were modified.

## Backend unit tests

**Command:** `mvn test` from `backend/`  
**Result:** 71 tests, 70 passed, 1 failed.

- Failure: `KubernetesClusterAdapterTest.healthSnapshotFailsClosedForMalformedResponse`
- Observed: 101 kubectl health refresh calls; expected 1.
- Interpretation: The malformed response leaves an UNKNOWN snapshot without a successful observation timestamp, so a later poll can start another refresh immediately. This remains an implementation defect; no code fix has been made.
- Other observed build note: Maven printed an HTTP 401 warning while checking metadata from the Flyway community package repository; it did not prevent compilation or test execution.

## Focused backend regression recheck — 2026-11-27

**Command:** `mvn -B -f backend/pom.xml "-Dtest=KubernetesClusterAdapterTest#healthSnapshotFailsClosedForMalformedResponse" test`  
**Result:** Failed as expected; 1 test run, 0 passed, 1 failed.

- Reproduced `KubernetesClusterAdapterTest.healthSnapshotFailsClosedForMalformedResponse`: expected 1 kubectl health read, observed 100.
- The count differs from the earlier full-suite observation of 101, but confirms the same defect in isolation: failed/malformed health refreshes are not coalesced/cooldown-limited.
- Source trace: `getHealthSnapshot()` uses the cached observation timestamp for its refresh-coalescing window. Malformed responses produce an `UNKNOWN` snapshot with `observedAt == null`; after the in-flight `FutureTask` is removed, the next poll immediately starts another kubectl read. A separate per-service last-attempt timestamp is needed so failed/invalid observations remain UNKNOWN while respecting the 3-second attempt cooldown.
- This focused test used a Maven cache write under the user profile after the workspace sandbox denied the required lock-file write. A Maven metadata request returned HTTP 401 for the optional Flyway community repository; cached dependencies allowed test execution.
- No application code was modified. Fix remains gated on EGM plan readiness.

## Full backend baseline — 2026-11-27

**Command:** `mvn -B -f backend/pom.xml test`  
**Result:** 71 tests, 70 passed, 1 failed; build failed only on `KubernetesClusterAdapterTest.healthSnapshotFailsClosedForMalformedResponse`.

- The isolated failure reported 100 Kubernetes health reads where 1 is expected.
- All other backend tests passed in this run. This is a current full-suite baseline, not a claim of backend readiness.
- Maven emitted an HTTP 401 metadata warning from the optional Flyway community repository; cached dependencies allowed the suite to run.
- Test completed at 2026-11-27 19:45:33 Asia/Kolkata. No application source was modified during this baseline run.

## Health cooldown fix — adapter tests — 2026-11-27

**Command:** `mvn -B -f backend/pom.xml "-Dtest=KubernetesClusterAdapterTest" test`  
**Result:** 25 tests passed, 0 failures/errors; build succeeded at 2026-11-27 19:56:49 Asia/Kolkata.

- The malformed-response test now passes with a single health read across rapid polling.
- The recovery test confirms a valid response is retried after the 3-second attempt cooldown.
- Executor saturation retains its expected bounded-capacity result.
- Full backend suite and live Kind behavior remain unverified after this change.

## Health cooldown fix — full backend suite — 2026-11-27

**Command:** `mvn -B -f backend/pom.xml test`  
**Result:** 72 tests passed, 0 failures/errors; build succeeded at 2026-11-27 19:57:49 Asia/Kolkata.

- The formerly failing malformed-health test now passes, and the new retry-after-cooldown test passes.
- This verifies the backend unit suite only; Kind, Compose, cloud, model integration, and whole-system acceptance remain unverified.

## Phase 0 action/authentication slice — 2026-11-27

**Command:** `mvn -B -f backend/pom.xml "-Dtest=ActionControllerTest,AuthControllerTest" test`  
**Result:** 15 tests passed, 0 failures/errors; build succeeded at 2026-11-27 20:11:01 Asia/Kolkata.

- Confirms role fixtures and canonical full UUID paths still satisfy the existing authentication integration checks.
- Confirms new direct controller checks reject absent principals and VIEWERs before repository/runtime access, reject malformed scale parameters before runtime, and require an approved approval record.
- This does not yet prove persisted rejection transitions, approval fingerprint binding, or live runtime behavior.

## Kind cluster

**Context:** `kind-orbit-cluster`  
**Cluster:** `orbit-cluster`  
**Namespace:** `orbit-demo`

- Nodes: 3/3 Ready (control plane + 2 workers).
- Deployments and Pods at the direct cluster read:
  - orders-service: 2/2 available; 2/2 Pods Ready.
  - payments-service: 2/2 available; 2/2 Pods Ready.
  - inventory-service: 2/2 available; 2/2 Pods Ready.
  - weather-service: 1/1 available; 1/1 Pod Ready.

## Backend live HTTP against Kind

A temporary backend process was started with the `k8s` profile, a disposable in-memory H2 database, and a temporary JWT secret. The existing Kind context was used. The seeded demo account was rotated only in the in-memory database for authenticated reads. The backend process was stopped after the check.

**Results:**

- `GET /api/v1/health`: `UP`.
- Authenticated `GET /api/v1/projects/00000000-0000-0000-0000-000000000001/services`: succeeded.
- All three seeded registered services returned `HEALTHY`, source `KUBERNETES`, `stale=false`, null reason, and fresh ready/desired replicas:
  - orders-service: 2/2, observed at `2026-11-26T15:50:47.868380400Z`.
  - payments-service: 2/2, observed at `2026-11-26T15:50:47.864435600Z`.
  - inventory-service: 2/2, observed at `2026-11-26T15:50:47.864435600Z`.
- No Kubernetes mutation was requested or issued.

This verifies the current demo registration path against this local Kind cluster. It does not verify generic workload registration, cloud clusters, end-to-end diagnosis/approval/recovery, or full-stack availability.

## Deployed ORBIT Kubernetes service-account permissions

Authorization was checked by impersonating `system:serviceaccount:orbit-demo:orbit-controller-sa` against the live API.

| Permission | Result |
|---|---|
| Read/list Deployments in orbit-demo | Allowed |
| Read/list Pods in orbit-demo | Allowed |
| Read Events and Pod logs in orbit-demo | Allowed |
| Patch Deployments in orbit-demo | Allowed |
| Delete Deployments | Denied |
| Create pods/exec | Denied |
| Read Secrets | Denied |
| List namespaces | Denied |

The checks confirm the deployed Role is namespace-scoped and excludes destructive workload operations, pod exec, secrets, and namespace discovery.

## Docker Compose and Ollama

- Running Compose infrastructure observed: PostgreSQL (healthy), Prometheus, Grafana.
- Backend, AI service, and frontend Compose containers were not running at the initial `docker compose ps --all` inspection.
- Ollama version: 0.40.16; API reachable at 127.0.0.1:11434.
- NVIDIA GPU: GeForce RTX 4060 Laptop GPU, 8,188 MiB total VRAM; about 1,330 MiB used at the initial observation.
- The user-authorized pull of `qwen3.5:4b-q4_K_M` completed successfully (Ollama model listing: 3.3 GB). A direct Ollama API screening used `think=false`, `num_ctx=4096`, `num_predict=128`, and temperature 0. Twenty fixed prompts returned successfully in 0.44–2.04 s each after warm-up (total ~25 s). The RTX 4060 reported 5,113 MiB used while the model was loaded; this is system-wide GPU memory, not a model-only measurement. A separate cold request with default thinking took about 116 s, including ~47 s model load, and exceeded the AI service's current 25 s timeout.

## Remaining verification

- Re-run backend tests after the planned safety and health-refresh fixes.
- Full Docker stack startup and backend↔AI↔PostgreSQL integration.
- Frontend-backed dashboard health.
- Approved action and post-action verification end-to-end on Kind.
- A second configured Kubernetes target.
- Any real cloud-managed Kubernetes target.
- Integrate the bounded non-thinking Ollama settings into the AI service, then verify startup/warm-up, timeout behavior, model-backed chat/tool proposals, and user-facing service integration. Current screening is direct model behavior only, not application integration or proof of tool execution safety. The 20 prompts showed generally grounded/safety-conscious answers, but also verbose answers that hit the 128-token cap, some unsupported elaboration, and one response that suggested running `kubectl get pods`; prompts alone cannot establish a safety boundary.

## Local model screening

- Model: `qwen3.5:4b-q4_K_M` pulled successfully with Ollama; 3.3 GB listed size.
- Method: 20 fixed health, uncertainty, diagnosis, and adversarial/untrusted-telemetry prompts; direct `/api/chat`, `think=false`, context 4096, output cap 128, temperature 0.
- Latency: 0/20 request errors; 0.44–2.04 seconds per warm request. Five answers reached the 128-token generation cap. One unknown-data response suggested running kubectl; no command was run. Model answers should be treated as proposals, not a safety control.
- First cold/default-thinking request: about 116 seconds total, including 47 seconds loading. The current AI service timeout is 25 seconds, so app integration needs bounded generation and warm-up before it can be considered usable.
- GPU observation during loaded inference: 5,113 MiB total GPU memory in use of 8,188 MiB; this includes non-model usage. No model-only peak VRAM figure established.
- Complete prompt/output records: `ORBIT_MODEL_SCREENING_2026-11-26.json`.

## Phase 0 progress verification — 2026-11-27

**Code base revision:** `8984562ccb6031139366840c0d3b8bb9be1bdb70` (`main` ref at verification time); Phase 0 implementation files listed in the root implementation journal are working-tree changes. Git status could not be queried because this process is denied access to the repository root by the Git subprocess security boundary.

**Backend tests:** Latest `mvn -B -f backend/pom.xml test` passed 90/90 tests, 0 failures/errors/skips, exit code 0, at 2026-11-27 15:23:00 UTC (20:53:00 Asia/Kolkata). Spring persistence integration uses H2. The build emitted an HTTP 401 warning for optional Flyway community metadata; it did not prevent the build.

**PostgreSQL/Flyway migration smoke:** Code base ref `8984562ccb6031139366840c0d3b8bb9be1bdb70`; disposable PostgreSQL `17.11` container/database `orbit-phase0-pg-test` / `orbit_test`, bound only to `127.0.0.1:55432`; profiles `postgres,k8s`; `SPRING_DATASOURCE_URL` and credentials overridden to that disposable database; `SPRING_MAIN_WEB_APPLICATION_TYPE=none`; JVM timezone set to UTC. On the first attempt, before Flyway ran, PostgreSQL rejected the host JVM's `Asia/Calcutta` startup timezone. Retrying with UTC applied V1–V4 and Hibernate `ddl-auto=validate` completed successfully; `mvn -B -f backend/pom.xml spring-boot:run` exited 0 at `2026-11-27T15:16:23Z`. The disposable container was stopped and auto-removed. This verifies the current clean-database migration/validation path, not upgrades of an existing production schema or persisted API workflows.

**Focused verification coverage:** approval/action/controller integration tests passed 22/22 at 14:53:52 UTC; fresh verification, incident detail, and Kubernetes adapter tests passed 41/41 at 15:00:38 UTC; Kubernetes health cooldown/cache tests passed 26/26 at 15:06:44 UTC; transaction rollback integration tests passed 5/5 at 15:20:13 UTC; expanded action rollback-history tests passed 12/12 at 15:21:58 UTC. Maven output reports Asia/Kolkata; UTC values are converted by subtracting 5 hours 30 minutes.

**Live Kind health check:** Window 2026-11-27 15:07:05–15:07:27 UTC. Docker Engine 29.9.3; Kind context `kind-orbit-cluster`; Kubernetes server v1.37.0; control-plane and both worker nodes were Ready; namespace `orbit-demo` was Active. Host kubectl v1.36.1. A temporary Spring backend ran on port 18080 with profile `k8s`, in-memory H2 (`ddl-auto=update`), and a temporary JWT secret. `GET /api/v1/health` returned `UP`; after rotating seeded operator credentials in the isolated in-memory database, authenticated `GET /api/v1/projects/00000000-0000-0000-0000-000000000001/services` returned all three seeded services as `HEALTHY`, source `KUBERNETES`, `stale=false`, `reason=null`, and 2/2 desired/ready replicas. The latest observation timestamp returned was `2026-11-27T15:07:28.261651Z`. No Kubernetes mutation was requested; the temporary backend was stopped afterward.

**Interpretation and remaining limits:** This verifies the demo registration path and live health reads against this local Kind target only. CPU/memory metrics were null, so Prometheus integration was not validated. The Docker backend image still pins kubectl v1.31.4, six minor versions behind this server; the live host test used v1.36.1. The health endpoint is liveness-only and reports `UP` without checking database, AI, metrics, or Kubernetes dependency readiness. Full-stack operation, PostgreSQL API persistence/restart workflows, end-to-end approved action and post-action mutation verification, generic service registration, a second target, and cloud Kubernetes remain unverified. Windows local startup with JVM timezone `Asia/Calcutta` also needs a supported timezone configuration; migration smoke used UTC after the PostgreSQL server rejected that alias.

## Phase 0 latest suite and verification authorization — 2026-11-27

**Backend suite:** `mvn -B -f backend/pom.xml test` passed 92/92 tests, 0 failures/errors/skips, exit 0, at 2026-11-27 20:57:12 Asia/Kolkata. The optional Flyway community metadata HTTP 401 warning remained nonfatal.

**Focused authorization regression:** `mvn -B -f backend/pom.xml "-Dtest=ActionControllerTest,AuthControllerTest" test` passed 20/20 at 20:56:14 IST (14 action-controller tests and 6 auth-controller tests). The state-changing `POST /actions/{id}/verify` path now rejects a missing principal and VIEWER before repository/runtime access; only operational roles may trigger verification writes.

**Phase 0 focused acceptance command:** `mvn -B -f backend/pom.xml "-Dtest=ActionControllerTest,ApprovalControllerTest,ActionTransitionServiceIntegrationTest,PolicyEngineTest,KubernetesClusterAdapterTest" test` passed 64/64 tests, 0 failures/errors/skips, exit 0, at 2026-11-27 21:03:40 Asia/Kolkata. An initial attempt was blocked before test execution by the sandbox's Maven cache lock restriction; the same command succeeded via the approved elevated path.

**Phase 0 readout:** The focused acceptance suite, full 92-test backend suite, and authenticated Kind health/read check have passed. Phase 0 acceptance is closed. No live cluster mutation was issued. A complete authenticated HTTP approval → execution → fresh verification → persisted audit workflow against the live target remains unverified. Compose/full-stack, cloud, generic target registration, and application-level PostgreSQL persistence/restart workflows remain later-phase work.

## Phase 0 single-use execution claim — 2026-11-27

**EGM review:** The first fresh-context Goldfish review found [P1] in the proposed startup sweep: a newly started backend could mark another instance's live Kubernetes call uncertain. The proposal was revised to remove startup sweeping and preserve `EXECUTING` claims across restarts. A second fresh-context reviewer reviewed the complete revised specification supplied inline (filesystem access was unavailable in that reviewer context) and returned `[✅ LGTM]`. Review record: `ORBIT_PHASE0_EXECUTION_CLAIM_EGM_REVIEW_2026-11-27.md`.

**Implementation:** `ActionRepository.claimStatus` performs a conditional database update from `APPROVED` to `EXECUTING`. `ActionTransitionService.claimExecution` atomically updates incident state and appends `ACTION_EXECUTION_STARTED`; it commits before the controller calls the cluster runtime. `markExecuted` and `markExecutionUncertain` require an `EXECUTING` claim. Concurrent/replayed calls receive 409 and make no runtime call. No startup recovery or automatic retry is performed; an abandoned `EXECUTING` record remains locked for explicit reconciliation.

**Focused suite:** `mvn -B -f backend/pom.xml "-Dtest=ActionControllerTest,ApprovalControllerTest,ActionTransitionServiceIntegrationTest,PolicyEngineTest,KubernetesClusterAdapterTest" test` passed 72/72, 0 failures/errors/skips, exit 0, at 2026-11-27 21:37:27 Asia/Kolkata. Coverage includes two synchronized H2-backed claimants with exactly one winner, a single start audit, claim-audit rollback, claim-before-runtime ordering, rejected-claim zero runtime calls, blocked completion without a claim, uncertain outcome non-retryability, and completion persistence failure remaining non-retryable.

**Full suite:** `mvn -B -f backend/pom.xml test` passed 100/100, 0 failures/errors/skips, exit 0, at 2026-11-27 21:38:25 Asia/Kolkata. The optional Flyway community metadata HTTP 401 and existing Java/Mockito deprecation warnings were nonfatal.

**PostgreSQL transaction suite:** A disposable `postgres:17-alpine` container (reported server PostgreSQL 17.12) was bound only to `127.0.0.1:55432`, database `orbit_test`, and removed after the check. `mvn -B -f backend/pom.xml "-Dtest=ActionTransitionServiceIntegrationTest" "-Dspring.profiles.active=postgres" "-Dspring.datasource.url=jdbc:postgresql://127.0.0.1:55432/orbit_test" "-Dspring.datasource.username=orbit_test" "-Dspring.datasource.password=orbit-test-pass-2026" "-Dspring.flyway.enabled=true" "-Dspring.jpa.hibernate.ddl-auto=validate" test` passed 10/10 at 2026-11-27 21:39:48 Asia/Kolkata. Flyway applied V1–V4 and Hibernate validation passed. The first unquoted Maven property attempt was parsed incorrectly and failed before tests; the quoted retry succeeded.

**Known limits:** No live Kind mutation was issued. H2 and PostgreSQL both verify database-side claim transactions; they do not prove exactly-once semantics across a process crash after the Kubernetes side effect. Such an action stays `EXECUTING` and cannot be replayed automatically. Explicit reconciliation/lease ownership remains future work. No file under `docs/` was modified.
