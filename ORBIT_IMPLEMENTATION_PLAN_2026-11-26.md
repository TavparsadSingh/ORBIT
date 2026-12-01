# ORBIT Phase 1 Completion Implementation Plan

> **Execution:** Proceed task-by-task after the plan is approved. Keep all edits out of `docs/`. Do not claim a check passed unless its command output is observed.

**Goal:** Close the highest-impact Phase 1 gaps so ORBIT can demonstrate a safe end-to-end workflow with truthful workload health and accurately labeled evaluation results.

**Architecture:** Keep React behind the Spring API and use the existing `ClusterRuntime` boundary. Kubernetes health is derived from bounded, fresh, validated reads for explicitly registered workloads; unavailable or ambiguous state is UNKNOWN. The simulator remains a separately labeled development/demo runtime. AI diagnosis continues to recommend only; backend policy, human approval, controlled tools, audit, and post-action verification remain mandatory.

**Tech Stack:** Existing React + TypeScript, Java 21 + Spring Boot, Python + FastAPI/LangGraph, PostgreSQL/H2 profiles, Docker Compose, Kubernetes/Kind, Prometheus, and current test frameworks. No new technology.

**Plan date:** 2026-11-26  
**Presentation target:** 2026-11-27  
**Source of truth:** Current source/configuration. Requirements are cross-checked against the read-only `docs/` set.  
**Working tree:** Existing unrelated and user changes are present; preserve them.

---

## Current State and Verified Gaps

- `ClusterRuntimeService` is the default runtime; `KubernetesClusterAdapter` is selected by the `k8s` profile.
- The Kubernetes adapter has a bounded `runKubectl` seam and unit tests, but its service inventory is a registration cache. It is not cluster-wide discovery.
- `ServiceController` can fall back to persisted status and synthesizes healthy-looking detail/replica values when no cached workload exists.
- Simulator state and missing metrics can look like live observations in service responses/dashboard rendering.
- Kubernetes evidence collection runs multiple subprocess calls per workload; dashboard polling is frequent. Reads must be bounded and calls should not multiply without a concurrency/timeout policy.
- The Kubernetes parser currently defaults missing Deployment counters to zero. The health calculation needs explicit treatment for malformed data, no pods, terminating pods, desired replicas zero, and disagreement between Deployment and Pod state. Missing fields must not default to healthy/zero.
- `tests/evaluation/system_c_orbit.py` falls through from failed live calls to standalone evaluation. The checked-in latest benchmark is standalone.
- The default backend profile is H2 with Flyway disabled; PostgreSQL/Flyway are opt-in. The actual Compose profile/launch path and migrations need a targeted verification before deciding whether to change defaults.
- JwtService rejects an absent or short key, but application.yml, application-postgres.yml, and Compose currently provide committed development signing secrets. Deployment must use configured secrets and fail closed. Existing local test tool availability is mixed and must be checked again at execution time.

## Target Contract

For every registered service, API/UI health must state:

- `status`: `HEALTHY | DEGRADED | UNHEALTHY | UNKNOWN`; stale cached observations are represented as `UNKNOWN` with `stale=true`, not a new status.
- `source`: exactly `KUBERNETES` or `SIMULATOR`.
- `observedAt`: time of the last successful observation; null when no observation has succeeded.
- `stale`: true when the last successful observation is older than 10 seconds.
- Desired and ready replicas only when the runtime supplied valid values; otherwise null.
- CPU/memory only when a real source supplied them; otherwise `null`/unavailable.
- A bounded, sanitized reason (maximum 256 characters) for UNKNOWN, stale, or degraded status.

Kubernetes health is UNKNOWN when reads fail, JSON/schema validation fails, Deployment generation is not observed, or the number of non-terminating Ready Pods does not equal Deployment availableReplicas. HEALTHY requires generation == observedGeneration, availableReplicas == desiredReplicas > 0, and readyPodCount == desiredReplicas. When those counts agree and are between zero and desiredReplicas, status is DEGRADED; when they agree at zero while desiredReplicas > 0, status is UNHEALTHY. Desired replicas zero is DEGRADED with reason “stopped: desired replicas are zero,” never HEALTHY. A Ready Pod must have Pod Ready condition True and every regular container status ready == true. Use exactly the existing target namespace orbit-demo as the Kubernetes allow-list: reject any registration or read with another namespace before launching kubectl; do not introduce a broader configurable namespace in this phase. Capture observedAt after the reads complete; when an otherwise valid cached observation is older than 10 seconds, preserve its timestamp and values for context but return status UNKNOWN, stale=true, and reason “observation expired.”

Bound health observation to exactly one command per service refresh: kubectl get deployment,pods -l app=<registered-deployment> -n orbit-demo -o json. The checked-in manifests use that app label on both Deployment and Pod templates. Validate the combined List contains exactly one matching Deployment and only same-namespace pods with the expected app label. Use a fixed ThreadPoolExecutor with four worker threads and a SynchronousQueue (no queued work); use a ConcurrentHashMap of in-flight futures to coalesce duplicate reads for the same service. The API never waits for kubectl: on a three-second cache miss it starts a refresh if capacity is available, then immediately returns a last successful snapshot no older than 10 seconds or UNKNOWN. Each worker runs one command with the existing 8-second process timeout; a timeout/interruption forcefully destroys the kubectl process. Cache only complete validated snapshots. If capacity is full or the refresh is already running, return the same eligible cache/UNKNOWN response without starting or queueing another command.

## Detailed Implementation Plan

## Track A Execution Checklist — 2026-11-26

- [x] Task 1 preflight: source/configuration inspected; default simulator + H2 and opt-in Kubernetes + PostgreSQL/Flyway confirmed. Docker and Kind are not operational in this session.
- [x] Task 2 test cases added for backend health, dashboard health, and fail-closed live benchmark behavior. Seven evaluation Python tests pass; backend tests remain unexecuted because Java/Maven are unavailable.
- [x] Task 3 implementation: bounded Kubernetes health snapshots, `orbit-demo` enforcement, explicit source/freshness/nullable telemetry, and removal of persisted/fabricated health evidence.
- [x] Task 4 implementation and verification: dashboard stale/error/unknown rendering, nullable utilization, 126 frontend tests, TypeScript, oxlint, and production build pass.
- [x] Task 5 implementation and verification: live evaluation is read-only and does not fall back to standalone; recommendation parsing matches the backend `action.type` contract. Seven evaluation tests and Python syntax compilation pass.
- [ ] Task 6 complete runtime verification: pending backend suite and live Kind health check in an environment with Java/Maven, Docker, and reachable Kind. Root `STATUS.md` records these limits.

### Track A — Presentation-critical verified slice (2026-11-26 to 2026-11-27)

#### Task 1: Lock runtime mode and execution preflight

**Files:** Read-only preflight of `docker-compose.yml`, `scripts/setup-kind.ps1`, `infrastructure/k8s/deployments.yaml`, `infrastructure/k8s/rbac.yaml`, `backend/src/main/resources/application.yml`, `backend/src/main/resources/application-postgres.yml`, `backend/src/main/java/com/orbit/backend/service/DataInitializer.java`, `backend/Dockerfile`, and `frontend/Dockerfile`. This task has no write boundary; any required launch/config change must be listed in a revised, reviewed plan first.

1. Record the intended presentation mode (live Kind/minikube if already operational; otherwise an honestly labeled simulator).
2. Verify required images, namespace-scoped RBAC, Kubernetes context, profile activation, PostgreSQL/Flyway profile, and health endpoints without applying destructive changes.
3. Do not switch defaults or edit migrations until the current Compose-to-Kubernetes path and schema have been inspected.
4. Acceptance: a one-page command sequence can start the chosen mode, and the mode is visible in backend/API output.

#### Task 2: Add regression tests for health decisions first

**Files:** Modify `backend/src/test/java/com/orbit/backend/KubernetesClusterAdapterTest.java`, `backend/src/test/java/com/orbit/backend/ClusterRuntimeServiceTest.java`, and `frontend/src/services/api/httpApi.test.ts`; create `backend/src/test/java/com/orbit/backend/controller/ServiceControllerTest.java`, `frontend/src/pages/DashboardPage.test.tsx`, and `tests/evaluation/test_system_c_orbit.py`.

1. Add failing cases for: healthy fresh deployment; partial readiness; zero ready pods while desired replicas are positive; desired replicas zero; terminating pods; malformed/missing Deployment fields; failed combined read; stale/contradictory Deployment and Pod state; namespace outside orbit-demo; refresh coalescing, four-worker cap, and no-queue behavior; unknown runtime/read failure. Also cover evaluation errors at login, project/service lookup, incident creation, diagnosis, recommendation, malformed JSON, and missing incident identifier.
2. Assert failed or ambiguous observation never returns HEALTHY, missing metrics remain absent, and simulator source is explicitly identified.
3. Run the narrow tests to confirm they fail for the current behavior before implementation.

#### Task 3: Implement bounded runtime health snapshots

**Files:** Modify `backend/src/main/java/com/orbit/backend/service/ClusterRuntime.java`, `backend/src/main/java/com/orbit/backend/service/ClusterRuntimeService.java`, `backend/src/main/java/com/orbit/backend/service/KubernetesClusterAdapter.java`, `backend/src/main/java/com/orbit/backend/controller/ServiceController.java`, and `backend/src/main/java/com/orbit/backend/dto/ProjectServiceDto.java`; create `backend/src/main/java/com/orbit/backend/service/ServiceHealthSnapshot.java`; modify `backend/src/test/java/com/orbit/backend/KubernetesClusterAdapterTest.java` and `backend/src/test/java/com/orbit/backend/controller/ServiceControllerTest.java`.

1. Add a read-only health method to `ClusterRuntime`; simulator snapshots must return `SIMULATOR` and current observation time.
2. Kubernetes snapshot runs exactly one command: kubectl get deployment,pods -l app=<registered-deployment> -n orbit-demo -o json. Validate the combined List, exactly one Deployment, Deployment kind/name/namespace, required JSON object shapes, integral nonnegative replica fields, generation/observedGeneration, Pod list shape, Pod namespace, and registered deployment label before deriving status.
3. Reject non-orbit-demo namespace at ServiceController.registerService and KubernetesClusterAdapter.registerWorkload. Also enforce it inside KubernetesClusterAdapter.namespace(workload), the common namespace resolver used by evidence collection, verification, restart, rollback, and scale, before any kubectl process starts. Reuse the bounded argv subprocess seam and existing 8-second timeout; cap detail/output to the existing 4000-character limit.
4. Exclude deleting/terminating pods from ready counts and require Pod Ready condition True plus every regular container ready == true. Apply the fixed status map in Target Contract. If valid Deployment and Pod counts disagree, return UNKNOWN with a bounded reason.
5. Implement the exact bounded mechanism in Target Contract: a fixed four-thread ThreadPoolExecutor with SynchronousQueue, one combined kubectl command per service refresh, a per-service in-flight FutureTask map, and the existing 8-second process timeout. On process timeout/interruption destroy the child process; never enqueue excess refreshes. Cache only fully parsed snapshots. Return at most 10-second-old cached snapshots when saturated or refreshing, otherwise UNKNOWN. The API response must not wait for a kubectl process. Do not add a dependency.
6. Remove persisted HEALTHY and synthetic image/replica/timestamp fallback as evidence. Persisted registration metadata may identify a target but is not live health. Change primitive telemetry fields in ProjectServiceDto.ServiceSummaryDto to nullable wrappers so unavailable metrics serialize as null.
7. Keep mutations behind existing validation → policy → approval → controlled action path. Fresh post-action verification must use new reads, not a cached dashboard snapshot.

#### Task 4: Expose honest health in the existing dashboard

**Files:** Modify `frontend/src/services/api/types.ts`, `frontend/src/pages/DashboardPage.tsx`, `frontend/src/components/UtilizationBar.tsx`, `frontend/src/services/api/httpApi.test.ts`, and `frontend/src/pages/DashboardPage.test.tsx`; create `frontend/src/utils/serviceHealth.ts`.

1. Add `UNKNOWN` and explicit source/observation fields to service API types.
2. Display live versus simulated source, last successful observation, and a clear unknown/stale/read-error state. Mark a response stale when observedAt is missing or older than 10 seconds; clear a previously healthy badge immediately when current polling fails.
3. Do not map null CPU/memory to zero or a fabricated limit. Show unavailable instead.
4. Keep the visual changes limited to interpreting the new API contract; defer broader frontend redesign.
5. Acceptance: dashboard updates when backend health changes; API errors and stale data are visible and never retain a falsely healthy indication.

#### Task 5: Make live evaluation mode fail closed

**Files:** Modify `tests/evaluation/system_c_orbit.py`, `tests/evaluation/run_benchmark.py`, and `tests/evaluation/test_system_c_orbit.py`.

1. Live evaluation must be read-only with respect to infrastructure: remove every call to action lookup, approval, execute, and verify endpoints. A scripted benchmark has no human authorization and must not cause a real Kubernetes mutation. It may measure login, registered service lookup, incident creation, diagnosis, and recommendation/policy outcome; mark action execution and verification as NOT_REQUESTED and do not infer recovery success. Human-approved recovery remains an operator-driven demonstration and a separate isolated Kind end-to-end test.
2. Add tests asserting live mode never calls any execute endpoint, while standalone mode remains separately labeled as a deterministic simulation.
3. Any failed/non-2xx request, invalid JSON, missing incident identifier, or unsuccessful diagnosis/recommendation result in live mode is a trial error and propagates to a nonzero process exit. Test failures at login, incident creation, diagnosis, and recommendation. Do not query for an action ID, invent an action ID, call verification, or treat a missing verification as recovery.
4. In live mode, benchmark only System C, exclude standalone baselines, write a distinct latest_benchmark_live.json, and skip the comparative academic Markdown report. In standalone mode, preserve the existing result path. Include runtime mode and dependency outcome in metadata; do not mix trial populations or overwrite standalone evidence. Acceptance: live mode with backend unavailable exits clearly and has no infrastructure side effects; standalone mode still produces a marked simulation result.

#### Task 6: Verify the presentation path and update operational snapshot

**Files:** update root `STATUS.md` only after actual results. Do not modify anything under `docs/`.

1. Run focused backend/frontend/evaluation regression checks, then available full suites, lint, and production build.
2. If Kind/minikube is operational, run the live health read path. Run a recovery demonstration only through the application with authenticated human operator approval and fresh post-action verification; never run recovery from the benchmark script. If no cluster is operational, record exactly what prevented it and demonstrate simulator mode as simulated.
3. Confirm PostgreSQL/Flyway status and secrets from observed runtime configuration; do not imply PostgreSQL if H2 is active.
4. Update `STATUS.md` with current mode, commands run, pass/fail counts observed, environment blockers, and next task.
5. Acceptance: presentation claims are reproducible and match logs/API response, including runtime source and timestamp.

### Track B — Post-presentation planning checkpoint (after 2026-11-27)

Track B is not an implementation authorization or a file write list. Runtime, database, migrations, and cluster conditions remain unverified, and presentation results may change what remains. At this checkpoint, re-read current STATUS.md, source/configuration, read-only Phase 1 testing/database specifications, and measured Track A output. Then create a separate EGM-reviewed plan with exact Create/Modify paths before changing code.

Candidate topics for that plan: make PostgreSQL/Flyway the repeatable full-stack launch path; remove committed fallback JWT secrets from application.yml, application-postgres.yml, and docker-compose.yml and test startup failure; validate V1–V3 against clean PostgreSQL; run the complete human-approved end-to-end workflow on Kind for each of the three allow-listed tools; close denied approval, invalid parameters, unavailable AI/Kubernetes, injection, and inconclusive verification tests; record reproducible evaluation by explicit mode. None of these candidate items should start under this plan.

## Verification Commands

Run from repository root unless noted:

- Backend: `Set-Location backend; mvn test`
- Frontend tests: `Set-Location frontend; npm test`
- Frontend lint/build: `Set-Location frontend; npm run lint; npm run build`
- AI service: `Set-Location ai-service; python -m pytest -v`
- Evaluation: `python tests/evaluation/system_c_orbit.py --help`, then run the chosen explicit mode with its required flags.
- Evaluation regression: `python -m pytest tests/evaluation/test_system_c_orbit.py -q`.
- Infrastructure: run existing manifest validation/CI checks and inspect `kubectl config current-context`, namespace, and pod/deployment status before any live demo.

Commands are planned validation, not evidence. Record missing executables, credentials, image availability, or cluster access as blockers rather than marking tasks complete.

## Risks and Rollback

- **Time:** one day is insufficient for all Phase 1 closure. Only Track A is presentation-critical; Track B remains planned.
- **Kubernetes latency:** repeated subprocess observations can delay the dashboard. Bound and coalesce reads; surface stale/unknown state rather than increasing refresh pressure.
- **Status/API compatibility:** adding UNKNOWN and nullable fields requires coordinated backend/frontend mapping and regression tests.
- **Namespace escape:** registration currently accepts a namespace, while the adapter only defines orbit-demo as its default. Both registration and observation must reject any other namespace before spawning a process; preserve the existing namespace-scoped RBAC.
- **Migration/configuration:** the PostgreSQL profile and migration chain may expose schema drift. Validate on a disposable local database before changing startup defaults.
- **Rollback:** health/API changes are additive; preserve simulator profile. Revert only the isolated behavior/config change if the selected demo path fails, then re-run tests and clearly label simulator mode.

## EGM Review Checklist

- Fresh implementation-readiness and codebase-details reviewers verify file paths, scope, tests, security, and alignment with existing code/spec.
- Resolve major findings before implementation. The second EGM pass identified one recommendation-error test omission, repeated Create/Modify labels, incomplete namespace enforcement coverage, inappropriate verification expectations in read-only evaluation, and unspecified cancellation mechanics; these have been corrected in the plan.
- The user's explicit Track A scope confirmation authorizes implementation of this plan. Track B remains outside the current implementation scope.
