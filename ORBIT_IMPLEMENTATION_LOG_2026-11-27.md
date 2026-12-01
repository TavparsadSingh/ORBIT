# ORBIT Implementation Change Log

**Plan:** [Whole-System EGM Plan](ORBIT_WHOLE_SYSTEM_EGM_PLAN_2026-11-26.md)  
**Policy:** Append-only; one entry per logical implementation change. Each entry lists the phase/step, changed files, rationale, verification, and known limits. `docs/` is read-only.

### 2026-11-27 21:05 IST — Phase 0, verification artifacts reconciled

- **Changed files:** `STATUS.md`; `ORBIT_VERIFICATION_2026-11-26.md`; `ORBIT_IMPLEMENTATION_LOG_2026-11-27.md`.
- **Change:** Advanced the latest backend suite in STATUS and the verification snapshot from 90/90 to 92/92; recorded the latest 20/20 focused action/auth result and the new role check on state-changing post-action verification. Clarified that Phase 0 remains open pending the authenticated live Kind approval → execute → verify → audit flow.
- **Rationale:** Keep the project state aligned with actual current test output and distinguish local tests/health reads from a live mutation workflow.
- **Verification:** Cross-checked against the 2026-11-27 journal entries at 20:56 and 20:57 IST. This was a report-only update; no tests rerun. `docs/` was not modified.
- **Known limits:** Git status/worktree operations are unavailable through this process. Live Kind mutation/recovery remains unverified; no mutation was issued.

### 2026-11-27 21:04 IST — Phase 0 focused acceptance gate passed

- **Changed files:** `STATUS.md`; `ORBIT_VERIFICATION_2026-11-26.md`; `ORBIT_IMPLEMENTATION_LOG_2026-11-27.md`.
- **Change:** Marked Phase 0 acceptance complete after the exact plan-listed focused suite passed; retained end-to-end live action verification as an explicit unverified broader workflow.
- **Rationale:** Close the phase on its documented gates while preserving a precise statement of what the Kind read check did and did not prove.
- **Verification:** `mvn -B -f backend/pom.xml "-Dtest=ActionControllerTest,ApprovalControllerTest,ActionTransitionServiceIntegrationTest,PolicyEngineTest,KubernetesClusterAdapterTest" test` — 64 passed, 0 failures/errors/skips, BUILD SUCCESS, finished 2026-11-27 21:03:40 IST. Full suite 92/92 at 20:57:12 IST; Kind authenticated health/read and PostgreSQL migration smoke were previously recorded.
- **Known limits:** No live mutation or end-to-end authenticated approval → execution → verify → audit was performed. `docs/` was not modified.

## 2026-11-27 — Phase 0 baseline and journal initialization

- **Plan step:** Phase 0 first execution slice; journal requirement added to the plan and reviewed in a focused fresh-context EGM check.
- **Plan change:** Added this file to the Phase 0 create allowlist and authorized modification as the shared journal in Phases 1–6. Specified required fields and append-only behavior. Recorded the operator’s explicit at-cap accept-and-proceed decision; no claim of two-round EGM convergence.
- **Other changed artifacts:** `STATUS.md`, `ORBIT_VERIFICATION_2026-11-26.md`, `goldfish_review_report.md`, and `implementation_readiness_report.md` record the EGM decision and current test evidence.
- **Verification:** `mvn -B -f backend/pom.xml test` — 71 tests; 70 passed, 1 failed. `KubernetesClusterAdapterTest.healthSnapshotFailsClosedForMalformedResponse` observed 100 Kubernetes health reads where 1 was expected. Focused rerun reproduced the same defect. Focused EGM audit of this journal plan amendment found no unresolved findings.
- **Known limits:** No application source fix has been applied yet. Full Kind/Compose, model integration, cloud target, and end-to-end workflow remain unverified.

## 2026-11-27 19:54 IST — Phase 0, health refresh cooldown

- **Changed files:** `backend/src/main/java/com/orbit/backend/service/KubernetesClusterAdapter.java`; `backend/src/test/java/com/orbit/backend/KubernetesClusterAdapterTest.java`.
- **Change:** Added a monotonic, per-service refresh-attempt timestamp independent of a successful observation timestamp. Failed or malformed health responses remain `UNKNOWN` without `observedAt`, while repeat polls are held to the existing 3-second cooldown. Added recovery-after-cooldown coverage; the existing malformed-response test continues to assert one read.
- **Rationale:** The verified source defect allowed immediate repeated kubectl reads whenever an invalid observation had no timestamp.
- **Verification:** Focused regression run pending.
- **Known limits:** No live Kubernetes validation yet; full backend suite remains red until this change passes and all other safety work is complete.

### 2026-11-27 19:55 IST — saturation bookkeeping correction

- **Changed file:** `backend/src/main/java/com/orbit/backend/service/KubernetesClusterAdapter.java`.
- **Change:** Remove the per-service attempt timestamp if the bounded executor rejects the refresh before any kubectl command can run. This preserves the explicit `health refresh capacity reached` outcome and ensures only submitted attempts start the cooldown.
- **Rationale:** The first adapter-suite run found the existing saturation contract expected the capacity reason; an executor rejection is not a kubectl refresh attempt.
- **Verification:** Adapter suite rerun pending. The initial 25-test run had 24 passing and one failure in `healthRefreshCoalescesSameServiceAndCapsWorkersWithoutQueueing`; the new malformed-response recovery test passed in that run.
- **Known limits:** Live Kubernetes validation remains pending.

### 2026-11-27 19:56 IST — adapter regression verification

- **Changed artifacts:** No additional source changes; this entry records verification of the preceding adapter changes.
- **Command:** `mvn -B -f backend/pom.xml "-Dtest=KubernetesClusterAdapterTest" test`.
- **Result:** 25 tests passed, 0 failures/errors. Includes the malformed-response retry-after-cooldown test and existing executor-capacity behavior.
- **Known limits:** Full backend suite and live Kind checks are still pending.

### 2026-11-27 19:57 IST — full backend verification after health fix

- **Changed artifacts:** No additional source changes; this entry records verification of the Phase 0 health cooldown change.
- **Command:** `mvn -B -f backend/pom.xml test`.
- **Result:** 72 tests passed, 0 failures/errors; build succeeded at 2026-11-27 19:57:49 Asia/Kolkata. This includes the new malformed-response retry/recovery test and all existing backend tests.
- **Known limits:** Unit tests do not verify live Kind, Compose, cloud targets, or the remaining Phase 0 mutation-safety work.

### 2026-11-27 20:03 IST — Phase 0, canonical action and approval IDs

- **Changed files:** `backend/src/main/java/com/orbit/backend/controller/ActionController.java`; `backend/src/main/java/com/orbit/backend/controller/ApprovalController.java`; `backend/src/main/java/com/orbit/backend/controller/IncidentController.java`; `backend/src/test/java/com/orbit/backend/controller/ActionControllerTest.java`; `backend/src/test/java/com/orbit/backend/AuthControllerTest.java`.
- **Change:** Action/approval responses now use full UUIDs; route lookup requires canonical lowercase `action-<UUID>` / `app-<UUID>` and queries by exact UUID; malformed/short identifiers return 400 and canonical missing IDs return 404. Approval decisions require PENDING state and role validation is performed before lookup.
- **Rationale:** Eliminate ambiguous prefix lookup and “last approval” fallback; keep the public API identifiers stable and exact.
- **Verification:** Tests have not yet been rerun. Adding `AuthControllerTest.java` to the Phase 0 allowlist and a focused fresh-context EGM check are pending because that integration test also used shortened identifiers.
- **Known limits:** Transactional rejection persistence, full execution role checks, strict action parameter validation, and persisted verification are not yet implemented.

### 2026-11-27 20:04 IST — Phase 0 allowlist recheck

- **Changed artifact:** `ORBIT_WHOLE_SYSTEM_EGM_PLAN_2026-11-26.md` now lists `backend/src/test/java/com/orbit/backend/AuthControllerTest.java` as a Phase 0 modification.
- **Rationale:** Its role-authorization integration tests exercise action and approval paths and needed their fixtures updated to canonical full UUIDs.
- **Verification:** A fresh-context EGM implementation-readiness check found no unresolved findings; the allowlisted paths and UUID fixtures match the plan contract.
- **Known limits:** Controller tests have not yet been rerun after the identifier changes.

### 2026-11-27 20:09 IST — Phase 0, execution role and exact action schemas

- **Changed files:** `backend/src/main/java/com/orbit/backend/controller/ActionController.java`; `backend/src/main/java/com/orbit/backend/service/ClusterRuntime.java`; `backend/src/main/java/com/orbit/backend/service/ClusterRuntimeService.java`; `backend/src/main/java/com/orbit/backend/service/KubernetesClusterAdapter.java`; `backend/src/test/java/com/orbit/backend/controller/ActionControllerTest.java`.
- **Change:** Execution now requires an authenticated OPERATOR/ADMIN/ADMINISTRATOR principal and a matching APPROVED approval. Action parameters are parsed as strict JSON objects with duplicate/trailing-token rejection and exact schemas: empty object for RESTART, replicas integer 1–5 for SCALE, and a currently available older rollout revision for ROLLBACK. Kubernetes rollout history is read fresh; simulator history is deterministic. Unknown action types no longer default to rollback. Runtime exceptions persist an INCONCLUSIVE action/incident and nonsecret uncertainty audit before returning 503.
- **Rationale:** Prevent malformed or unauthorized persisted actions from reaching runtime tools, and fail closed when rollout history is unavailable.
- **Verification:** Focused action/auth tests pending.
- **Known limits:** The transaction boundary is not yet consolidated into `ActionTransitionService`; fingerprint binding, current target drift checks, complete persistence rollback coverage, and live Kubernetes validation remain pending.

### 2026-11-27 20:10 IST — Phase 0, remove policy simulation mutation route

- **Changed file:** `backend/src/main/java/com/orbit/backend/controller/ActionController.java`.
- **Change:** Removed `POST /actions/{actionId}/simulate-policy`, which directly rewrote stored policy status outside the approval/execution flow and was not used by the frontend.
- **Rationale:** A policy-test helper must not mutate production action state outside an authorized flow.
- **Verification:** `mvn -B -f backend/pom.xml "-Dtest=ActionControllerTest,AuthControllerTest" test` passed 15/15 before this deletion; recheck pending.
- **Known limits:** Approval/execution transactionality and fresh policy/identity binding remain in progress.

### 2026-11-27 20:11 IST — action and authentication test verification

- **Changed artifacts:** No additional code; records verification of the canonical-ID, role/schema validation, and policy-route removal changes.
- **Command:** `mvn -B -f backend/pom.xml "-Dtest=ActionControllerTest,AuthControllerTest" test`.
- **Result:** 15 tests passed, 0 failures/errors; build succeeded at 2026-11-27 20:11:01 Asia/Kolkata.
- **Known limits:** Full backend suite and transactional approval/fingerprint tests remain pending.

### 2026-11-27 20:19 IST — Phase 0, approval fingerprint and atomic decisions

- **Changed files:** `backend/src/main/java/com/orbit/backend/model/ApprovalEntity.java`; `backend/src/main/resources/db/migration/V4__approval_action_fingerprint.sql`; `backend/src/main/java/com/orbit/backend/service/ActionTransitionService.java`; `backend/src/main/java/com/orbit/backend/controller/ApprovalController.java`; `backend/src/main/java/com/orbit/backend/controller/ActionController.java`; `backend/src/test/java/com/orbit/backend/controller/ActionControllerTest.java`.
- **Change:** Added nullable V4 fingerprint columns and transactional service for approve/reject, policy-block, stale-approval, execution-uncertain, and executed transitions. Human approvals persist canonical version-1 action/service fingerprints; controllers verify them before execution. Controllers emit API errors after transaction outcomes return. Successful execution audit/state writes are now grouped transactionally.
- **Rationale:** Bind approval to the exact action and stable workload identity, make repeat decisions fail closed, and ensure blocked/stale/audit states commit before HTTP error responses.
- **Verification:** Focused backend tests pending.
- **Known limits:** Migration has not yet been exercised against PostgreSQL/Flyway; transactional integration coverage is pending; target/selector fields are explicit null placeholders until Phase 1; live Kubernetes behavior is unverified.

### 2026-11-27 20:23 IST — Phase 0, approval transition regression coverage

- **Changed files:** `backend/src/test/java/com/orbit/backend/service/ActionTransitionServiceIntegrationTest.java`; `backend/src/test/java/com/orbit/backend/controller/ApprovalControllerTest.java`.
- **Change:** Added integration coverage for persisted approval fingerprints, committed blocked outcomes, repeat approval conflicts, fingerprint invalidation after workload identity changes, approval role checks, malformed IDs, and canonical UUID responses.
- **Rationale:** Verify the transactional approval boundary and API contract before extending execution and Kubernetes behavior.
- **Verification:** `mvn -B -f backend/pom.xml "-Dtest=ActionControllerTest,AuthControllerTest,ApprovalControllerTest,ActionTransitionServiceIntegrationTest" test` — 22 tests passed, 0 failures/errors/skips; BUILD SUCCESS; finished 2026-11-27 20:23:52 Asia/Kolkata. Tests ran against the H2 in-memory test database.
- **Known limits:** This does not exercise the PostgreSQL/Flyway migration or live Kubernetes/Kind behavior. The Maven run emitted an HTTP 401 warning for optional Flyway community metadata, but cached dependencies allowed the test build to complete.

### 2026-11-27 20:30 IST — Phase 0, persist fresh post-action verification

- **Changed files:** `backend/src/main/java/com/orbit/backend/service/ClusterRuntimeService.java`; `backend/src/main/java/com/orbit/backend/service/KubernetesClusterAdapter.java`; `backend/src/main/java/com/orbit/backend/controller/ActionController.java`; `backend/src/main/java/com/orbit/backend/controller/IncidentController.java`; `backend/src/main/java/com/orbit/backend/dto/IncidentDto.java`; `backend/src/test/java/com/orbit/backend/controller/ActionControllerTest.java`; `backend/src/test/java/com/orbit/backend/controller/IncidentControllerTest.java`.
- **Change:** Runtime verification results now carry source and observation time. The API downgrades malformed, missing, unsupported-source, or pre-execution observations to INCONCLUSIVE; returns the action ID; persists the actual verification record into `actions.execution_result`; and updates action/incident/service/audit state within the request transaction. Incident detail now renders only persisted verification data and does not query runtime to invent historical IDs/timestamps. Added regression tests for fresh evidence, stale/missing timestamp fail-closed behavior, actual persisted detail, and omission when absent.
- **Rationale:** A resolved incident must be supported by traceable post-execution evidence and remain auditable after runtime state changes.
- **Verification:** `mvn -B -f backend/pom.xml "-Dtest=ActionControllerTest,IncidentControllerTest,KubernetesClusterAdapterTest" test` — 41 tests passed, 0 failures/errors/skips; BUILD SUCCESS; finished 2026-11-27 20:30:38 Asia/Kolkata. This includes 10 action-controller tests, 6 incident-controller tests, and 25 Kubernetes-adapter tests.
- **Failed attempts retained as evidence:** Initial compile exposed a missing JsonNode import; a later run caught LocalDateTime being interpreted as UTC and a test expecting only one repository save. Each was corrected before the passing run.
- **Known limits:** These are focused tests, not the full backend suite. Kubernetes adapter tests use a stubbed kubectl seam; no live Kind verification was performed. The timestamp represents completion of the bounded runtime verification reads; server-side/API timestamp integrity and real cluster behavior remain to be verified end-to-end.

### 2026-11-27 20:31 IST — Phase 0, full backend regression suite

- **Changed artifacts:** No additional code; records full-suite verification of the current Phase 0 implementation.
- **Command:** `mvn -B -f backend/pom.xml test`.
- **Result:** 86 tests passed, 0 failures/errors/skips; BUILD SUCCESS; finished 2026-11-27 20:31:51 Asia/Kolkata. Test profile uses H2 for Spring persistence tests.
- **Known limits:** This proves the current backend unit/integration suite only; PostgreSQL/Flyway and live Kind behavior are separate acceptance gates. Maven again printed an HTTP 401 warning for optional Flyway community metadata while completing successfully.

### 2026-11-27 20:38 IST — Phase 0, health reason accuracy and live Kind check

- **Changed files:** `backend/src/main/java/com/orbit/backend/service/KubernetesClusterAdapter.java`; `backend/src/test/java/com/orbit/backend/KubernetesClusterAdapterTest.java`.
- **Change:** Cached fresh Kubernetes health now preserves its own unavailable reason instead of replacing it with transient refresh progress text. A fresh HEALTHY snapshot therefore has `reason=null`; stale/unknown snapshots retain their meaningful reason.
- **Rationale:** During live verification, the service response paired a fresh HEALTHY/2-of-2 observation with `health observation pending`, which contradicted the actual observation and could confuse dashboard users.
- **Verification:** `mvn -B -f backend/pom.xml "-Dtest=KubernetesClusterAdapterTest" test` — 26/26 passed at 2026-11-27 20:36:44 Asia/Kolkata. Full `mvn -B -f backend/pom.xml test` — 87/87 passed at 2026-11-27 20:38:21 Asia/Kolkata. Temporary host backend used `SPRING_PROFILES_ACTIVE=k8s`, port 18080, in-memory H2, and a temporary JWT secret; authenticated `GET /api/v1/projects/00000000-0000-0000-0000-000000000001/services` returned orders/payments/inventory all `HEALTHY`, source `KUBERNETES`, fresh `observedAt`, `stale=false`, `reason=null`, desired/ready 2/2. `GET /api/v1/health` returned UP. Docker 29.9.3; Kind context `kind-orbit-cluster`; server v1.37.0 (all three nodes Ready); host kubectl v1.36.1. Temporary process was stopped after the check.
- **Known limits:** No cluster mutation was invoked. Prometheus metrics were null and are not verified here. The runnable Docker backend image pins kubectl v1.31.4, six minor versions behind this Kind server; host verification used kubectl v1.36.1, one minor behind. Containerized client/server compatibility and PostgreSQL/Flyway were not tested. Health endpoint remains liveness-only (`{"status":"UP"}`), not dependency readiness.

### 2026-11-27 20:40 IST — Phase 0, refresh verification and project status artifacts

- **Changed files:** `ORBIT_VERIFICATION_2026-11-26.md`; `STATUS.md`; `ORBIT_IMPLEMENTATION_LOG_2026-11-27.md`.
- **Change:** Added exact full-suite and focused test evidence, live Kind identity/profile/client versions and measured service fields, and remaining verification limits. Updated current project status from “implementation not started” to the accurate Phase 0 in-progress state. Corrected focused-test UTC conversions to subtract the Asia/Kolkata offset. Recorded this status/evidence update in this append-only log.
- **Rationale:** Keep the project plan, status, and evidence aligned with the changed code and observed runtime.
- **Verification:** Re-read the added journal and verification sections; full test result is 87/87, exit 0 at 20:38:21 IST. `docs/` was not changed.
- **Known limits:** The repository worktree revision is `8984562ccb6031139366840c0d3b8bb9be1bdb70`; Git status itself could not be queried because the Git subprocess was denied workspace-root access. Evidence limits from the live check are detailed in the verification artifact.

### 2026-11-27 20:46 IST — Phase 0, clean PostgreSQL migration validation

- **Changed files:** `ORBIT_VERIFICATION_2026-11-26.md`; `STATUS.md`; `ORBIT_IMPLEMENTATION_LOG_2026-11-27.md`.
- **Change:** Added the disposable PostgreSQL 17.11 clean-database migration and schema-validation evidence. Updated status to distinguish successful V1–V4 startup/schema validation from the still-unverified Postgres-backed API persistence/restart workflows. Recorded this evidence update here.
- **Rationale:** Close the migration verification gap with real PostgreSQL while isolating the test from existing project data.
- **Verification:** A temporary PostgreSQL `17.11` database on `127.0.0.1:55432` was used with `SPRING_PROFILES_ACTIVE=postgres,k8s`, `SPRING_MAIN_WEB_APPLICATION_TYPE=none`, and UTC JVM timezone. Flyway validated and applied V1–V4; Hibernate `ddl-auto=validate` initialized successfully; `mvn -B -f backend/pom.xml spring-boot:run` exited 0 at `2026-11-27T15:16:23Z`. Docker container was stopped and auto-removed. No existing database or Kubernetes object was modified.
- **Failed first attempt:** Windows host JVM timezone `Asia/Calcutta` was sent as PostgreSQL's startup `TimeZone` parameter; PostgreSQL 17 rejected it before migrations ran. The successful retry set `JAVA_TOOL_OPTIONS=-Duser.timezone=UTC`.
- **Known limits:** This proves empty-schema migration and JPA validation only; does not verify an existing populated-schema upgrade, Postgres-backed API workflows, backup/restore, app Compose startup, or a fix for the local timezone alias. `application-postgres.yml` still contains a hardcoded JWT secret and has a Phase 4 removal requirement; no secret was emitted into evidence.

### 2026-11-27 20:50 IST — Phase 0, approval transaction rollback regression

- **Changed file:** `backend/src/test/java/com/orbit/backend/service/ActionTransitionServiceIntegrationTest.java`.
- **Change:** Added an H2-backed integration test that injects an action persistence failure during approval and checks that approval state/fingerprint, action state, incident state, and audit rows all roll back together.
- **Rationale:** Confirm unchecked repository failures cannot leave a partially approved mutation or orphan audit event.
- **Verification:** `mvn -B -f backend/pom.xml "-Dtest=ActionTransitionServiceIntegrationTest" test` — 5 tests passed, 0 failures/errors/skips; BUILD SUCCESS; finished 2026-11-27 20:50:13 Asia/Kolkata. The first test attempt expected the raw `IllegalStateException`; Spring correctly translated it to `InvalidDataAccessApiUsageException`, so the assertion was corrected to the `RuntimeException` contract and the rollback-state assertions then passed.
- **Known limits:** H2 proves transaction behavior at the application/JPA layer; PostgreSQL transaction rollback and full HTTP request integration remain unverified.

### 2026-11-27 20:51 IST — Phase 0, rollback history rejection coverage

- **Changed file:** `backend/src/test/java/com/orbit/backend/controller/ActionControllerTest.java`.
- **Change:** Added execution regressions for unavailable rollout history (persist stale outcome and stop) and a requested revision absent from fresh available history (block and return validation error). Both assert zero calls to every mutation runtime method.
- **Rationale:** Ensure rollback never proceeds using a guessed or unavailable revision.
- **Verification:** `mvn -B -f backend/pom.xml "-Dtest=ActionControllerTest" test` — 12 tests passed, 0 failures/errors/skips; BUILD SUCCESS; finished 2026-11-27 20:51:58 Asia/Kolkata. The injected transaction-persistence regression separately passed in `ActionTransitionServiceIntegrationTest`: 5/5 at 20:50:13.
- **Known limits:** Tests use Mockito for action execution; a fresh Kubernetes rollout read is covered by the adapter seam, but no live rollback mutation was invoked. Full backend suite has not yet been rerun after these additional tests.

### 2026-11-27 20:53 IST — Phase 0, integrated regression suite after rollback tests

- **Changed artifacts:** No additional application code; records full-suite verification after transaction rollback and rollback-history rejection tests were added.
- **Command:** `mvn -B -f backend/pom.xml test`.
- **Result:** 90 tests passed, 0 failures/errors/skips; BUILD SUCCESS; finished 2026-11-27 20:53:00 Asia/Kolkata. Spring persistence tests use H2. The Flyway community metadata HTTP 401 warning remained nonfatal.
- **Known limits:** This is still the backend suite. It does not prove Postgres-backed API persistence/restart, full Compose workflow, or end-to-end approved Kind mutation and post-action verification.

### 2026-11-27 20:54 IST — Phase 0, refresh verification and status summary

- **Changed files:** `ORBIT_VERIFICATION_2026-11-26.md`; `STATUS.md`; `ORBIT_IMPLEMENTATION_LOG_2026-11-27.md`.
- **Change:** Updated the latest full-suite count to 90/90, recorded the H2 persistence-failure rollback and rollback-history focused test counts, and revised remaining Phase 0/whole-system limits after clean PostgreSQL migration validation. Recorded this evidence/status refresh in the journal.
- **Rationale:** Make the current test result and still-open end-to-end gates visible without overstating project completeness.
- **Verification:** Checked the test summaries against Maven output: 90/90 full suite at 20:53:00 IST; focused transition test 5/5 at 20:50:13; action controller 12/12 at 20:51:58. `docs/` remains untouched.
- **Known limits:** Git status remains unavailable through this process; the current code is uncommitted relative to base revision `8984562ccb6031139366840c0d3b8bb9be1bdb70`.

### 2026-11-27 20:56 IST — Phase 0, authorization for state-changing verification

- **Changed files:** `backend/src/main/java/com/orbit/backend/controller/ActionController.java`; `backend/src/test/java/com/orbit/backend/controller/ActionControllerTest.java`.
- **Change:** The `/actions/{id}/verify` route now requires the authenticated OPERATOR/ADMIN/ADMINISTRATOR role before loading action data or calling runtime. Reused the operational-role guard for execute and verify. Added missing-principal and VIEWER rejection tests; updated existing verification tests to use an operator principal.
- **Rationale:** Verification writes action, incident, service and audit state. Allowing VIEWER to trigger those state changes could corrupt control-plane status despite no cluster mutation.
- **Verification:** `mvn -B -f backend/pom.xml "-Dtest=ActionControllerTest,AuthControllerTest" test` — 20 passed, 0 failures/errors/skips; BUILD SUCCESS; finished 2026-11-27 20:56:14 Asia/Kolkata. This included 14 action-controller tests and 6 auth-controller integration tests.
- **Known limits:** Endpoint authorization was tested through controller-level requests and the existing Spring application test, but there is no full HTTP authenticated execute→verify→audit test against Kind yet. The live cluster was not mutated.

### 2026-11-27 20:57 IST — Phase 0, full backend suite after verification authorization

- **Changed artifacts:** No additional code; records full-suite verification after the role check was added to `/verify`.
- **Command:** `mvn -B -f backend/pom.xml test`.
- **Result:** 92 tests passed, 0 failures/errors/skips; BUILD SUCCESS; finished 2026-11-27 20:57:12 Asia/Kolkata. Spring persistence integration uses H2. The optional Flyway metadata HTTP 401 warning did not fail the build.
- **Known limits:** End-to-end authenticated HTTP execute→verify→audit against a live target, Postgres API persistence and full-stack Compose remain open.

### 2026-11-27 21:16 IST — Checkpoint and journal ordering correction

- **Changed files:** `ORBIT_IMPLEMENTATION_LOG_2026-11-27.md`.
- **Change:** This entry preserves the append-only journal while clarifying that the 21:04 focused acceptance record chronologically precedes the 21:05 artifact reconciliation record, although those two entries appear near the file header in reverse order. No prior entry was removed or rewritten.
- **Rationale:** Preserve the recorded history and make its chronological interpretation explicit after an attempted reorder was blocked by review.
- **Verification:** Confirmed the focused acceptance result was 64/64 at 21:03:40 IST and the full backend suite was 92/92 at 20:57:12 IST. The staged checkpoint list contains only plan/Phase 0 allowlisted files; no `docs/` or temporary cookie files are staged.
- **Known limits:** Other unrelated changes remain unstaged in the checkpoint branch working tree.

### 2026-11-27 23:32 IST — Fast-track Gate 2, truthful Kubernetes health and incident intake

- **Changed files:** `backend/src/main/java/com/orbit/backend/service/KubernetesClusterAdapter.java`; `backend/src/main/java/com/orbit/backend/controller/ServiceController.java`; `backend/src/main/java/com/orbit/backend/controller/IncidentController.java`; `backend/src/test/java/com/orbit/backend/KubernetesClusterAdapterTest.java`; `backend/src/test/java/com/orbit/backend/controller/ServiceControllerTest.java`; `backend/src/test/java/com/orbit/backend/controller/IncidentControllerTest.java`; `frontend/src/config/env.ts`; `frontend/src/config/env.test.ts`; `ORBIT_FAST_TRACK_PLAN_2026-11-27.md`; `STATUS.md`; `ORBIT_VERIFICATION_2026-11-26.md`; `ORBIT_IMPLEMENTATION_LOG_2026-11-27.md`.
- **Change:** Live Deployment health now reports an incomplete rollout as `DEGRADED` when old replicas remain ready but `updatedReplicas` is below desired. The live `inject-fault` endpoint now fails closed with `LIVE_FAULT_INJECTION_DISABLED`; it can no longer create a fake incident from shadow-only state. Incident intake now requires a fresh, non-stale Kubernetes observation confirming `DEGRADED` or `UNHEALTHY`, derives its description from that observation, and rejects healthy, stale, unknown, and unavailable states without persistence. Removed diagnosis-category defaults that invented SCALE/ROLLBACK recommendations (including revision 1); missing/invalid AI output now returns `AI_NO_SAFE_RECOMMENDATION` without creating an action or approval.
- **Frontend live default:** `VITE_USE_MOCK` now defaults false; mock mode is an explicit opt-in. Added config tests for default live mode and explicit mock selection.
- **EGM rationale:** Implements Fast-track Gate 2 and the brainstorm finding that shadow fault state, arbitrary user descriptions, and default AI actions could be shown as observed reality. Real cluster state remains the source of truth; action approval/execution remains the control-plane responsibility.
- **Focused verification:** `mvn -B -f backend/pom.xml '-Dtest=KubernetesClusterAdapterTest,IncidentControllerTest,ServiceControllerTest' test` — 45 tests passed, 0 failures/errors/skips; BUILD SUCCESS.
- **Full backend verification:** `mvn -B -f backend/pom.xml test` — 136 tests, 0 failures/errors, 2 skipped (existing Windows-specific permission cases), BUILD SUCCESS at 2026-11-27 23:31:44 IST. The optional Flyway community metadata HTTP 401 warning remained nonfatal.
- **Frontend verification:** `npm test` — 129/129 passed; `npm run build` — passed; `npm run lint` — exit 0 with one existing `react(set-state-in-effect)` warning in `src/components/service/RegisterServiceModal.tsx:30`.
- **Live environment read check:** `kubectl --context kind-orbit-cluster get nodes -o wide` showed all three Kind nodes Ready; `kubectl --context kind-orbit-cluster -n orbit-demo get deployments,pods` showed orders/payments/inventory at 2/2, weather at 1/1, and all Pods Running. These were read-only checks; no workload mutation has yet been performed in this turn.
- **Known limits:** This does not yet prove a real failure → incident → agent recommendation → human approval → live recovery workflow. Frontend live-mode default/provenance and selectable local/API agent remain open for the parallel workstreams. `docs/` remains untouched.

### 2026-11-28 00:13 IST — Provider-aware agent readiness and frontend chat test closure

- **Changed files:** `ai-service/app/main.py`; `ai-service/app/providers.py`; `ai-service/tests/test_ai_service.py`; `frontend/src/components/AskOrbitDrawer.test.tsx`; `STATUS.md`; `ORBIT_FAST_TRACK_PLAN_2026-11-27.md`; this log.
- **Change:** Removed the unreachable rule-based intent parser that could fabricate service IDs, replica counts, and rollback revisions after the fail-closed return. The AI health endpoint now reports its configured default provider/model, probes provider/model availability, and returns `DEGRADED` when readiness cannot be proven. Added readiness coverage for available and unavailable providers. Fixed Ask Orbit UI tests by adding per-test DOM cleanup and using assertions supported by the current test dependencies; no new package was introduced.
- **EGM check:** Implementation follows the evidence-first and fail-closed contract. Health is now provider-specific instead of claiming `UP` while the selected model is unavailable. Chat remains read-only; typed proposals do not grant action authority. `docs/` was not modified.
- **Verification:** `mvn -B -f backend/pom.xml test` — 141 tests, 0 failures/errors, 2 existing Windows-specific skips; BUILD SUCCESS. `npm test` — 135 passed; `npm run build` — passed; `npm run lint` — exit 0 with one existing warning in `RegisterServiceModal.tsx:30`. `python -m pytest -q` — 18 passed. `docker compose config --quiet` — passed. Read-only Kind check: context `kind-orbit-cluster`, 3/3 nodes Ready, namespace `orbit-demo` active; orders/payments/inventory 2/2, weather 1/1 and Pods Running.
- **Runtime limits:** `docker compose ps` shows no Compose application containers; only PostgreSQL/observability containers and Kind nodes are running. The AI/provider checks are unit tests, not live inference. No shared Kind workload was mutated; no real failure, incident, approval, recovery, or post-action verification has been exercised. External API provider and cloud targets remain unverified.
- **Packaging attempt:** `docker compose build backend ai-service frontend` started and fetched cold base layers/dependencies, but was stopped before completion after the backend `mvn dependency:go-offline` step spent several minutes resolving Spring-managed BOMs across remote repositories. No image build success is claimed; rerun with the warmed cache or a scoped Maven repository setup.
- **Scope check:** `git status --short -- docs` returned no paths; `git diff --check` passed (Git emitted only line-ending normalization warnings for existing modified files).

### 2026-11-28 — Local model context-window tuning (verification pending)

- **Changed files:** `.env.example`; `docker-compose.yml`; `ai-service/Dockerfile`; `ai-service/app/config.py`; `ai-service/app/providers.py`; `ai-service/app/llm.py`; `ai-service/app/main.py`; `ai-service/tests/test_providers.py`; `ai-service/tests/test_ai_service.py`; `frontend/src/services/api/types.ts`; `frontend/src/components/AskOrbitDrawer.tsx`; `backend/src/main/java/com/orbit/backend/service/AiClientService.java`; `ORBIT_FAST_TRACK_PLAN_2026-11-27.md`; `STATUS.md`; this log.
- **Change:** Added configurable `OLLAMA_NUM_CTX` with a 16,384-token default and 4,096–32,768 validation range; aligned the default local model to the installed `qwen3.5:4b-q4_K_M`; set bounded 768-token generation; exposed the local context size in provider metadata/UI; raised Ollama timeout to 90 seconds and backend AI read timeout to 120 seconds after a real 25-second Ollama `ReadTimeout`; constrained combined system prompt, evidence, and history to 32 KiB.
- **Observed evidence:** Before the context increase, the real local model returned a grounded answer from a read-only Kind `orders-service` Deployment observation in 37 seconds at 8,192 context. The next 16,384-context call did not complete successfully; the AI endpoint returned an empty provider response while the test process was being stopped. This does not establish whether the larger context caused the failure.
- **Verification state:** The earlier AI 18-test suite and frontend 135-test/build checks predate these context changes. No tests have been rerun for this change, per the operator’s request to save the final test pass. `OLLAMA_NUM_CTX=16384` remains unverified against a completed live response. No Kind workload or `docs/` file was changed.
