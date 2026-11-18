# Feature MVP Completion Implementation Plan

## Execution
Follow this plan task-by-task within the user-authorized scope. This plan covers Tasks 5-10 to close the remaining evidence, recommendation, safety, database, and live-benchmark items from the frozen Phase 1 specification.

## Goal
Close the ORBIT Live MVP by implementing real Kubernetes evidence collection, AI recommendation plumbing, safety guard enforcement, database migration reconciliation, and authenticated live load/evaluation scripts.

## Architecture
This plan implements the final evidence, recommendation, safety, and verification boundaries for the ORBIT closed-loop controller. Each task preserves the existing 5-layer model (Intent → Evidence → Reasoning → Control → Verification) while adding the missing real-world integration points.

## Tech Stack
- Java 21 + Spring Boot 3.5.16 (backend)
- Python FastAPI + LangGraph (AI service)
- kubectl ProcessBuilder (Kubernetes evidence)
- Prometheus HTTP queries (metrics)
- PostgreSQL + Flyway (database migration)
- httpx/CookieJar (load test auth)

---

## Task 1: KubernetesClusterAdapter - Real Evidence Gathering (AC-03, FR-06)

### Files to Modify
- `backend/src/main/java/com/orbit/backend/service/KubernetesClusterAdapter.java`

### Step 1: Write the failing test
Create/modify `KubernetesClusterAdapterTest.java` to test the new evidence bundle commands (pod phase, container statuses, restart counts, termination reasons, events, logs with --previous, rollout history, Prometheus queries).

Run: `./mvnw test -Dtest=KubernetesClusterAdapterTest -v`
Expected: FAIL - tests reference methods not yet implemented

### Step 2: Run test to verify it fails
(See Step 1)

### Step 3: Implement minimal implementation
Enhance `gatherEvidenceBundle()` with:
- `kubectl get pods -n orbit-demo -l app=<workload> -o json` → pod phase, container statuses, restart counts, termination reasons (OOMKilled / CrashLoopBackOff / ImagePullBackOff)
- `kubectl get events -n orbit-demo --sort-by=.lastTimestamp -o json` → filtered to target workload/pods
- `kubectl logs -n orbit-demo -l app=<workload> --tail=40` → and `--previous` when restartCount > 0, truncated to max 4000 chars
- `kubectl rollout history deployment/<workload> -n orbit-demo`
- Optional Prometheus HTTP query (`PROMETHEUS_URL`, default `http://localhost:9090`) querying `process_resident_memory_bytes`, `http_request_errors_total`, and `service_health_status` for `service=<workload>` (degrade gracefully with `evidenceWarnings` note if unreachable)

### Step 4: Run test to verify it passes
Run: `./mvnw test -Dtest=KubernetesClusterAdapterTest -v`
Expected: PASS

### Step 5: Commit
```bash
git add backend/src/main/java/com/orbit/backend/service/KubernetesClusterAdapter.java
git commit -m "feat: enhance gatherEvidenceBundle with real kubectl telemetry (pods, events, logs, rollout, Prometheus)"
```

### Step 6: Verify Action enhancement
Modify `verifyAction()` to check pod container `ready == true` across matching pods (using `kubectl get pods -o json` and parsing ready status), without using `pods/exec` (preserving least-privilege RBAC SEC-07).

### Step 7: Test verification
Run existing tests to verify no regressions.

---

## Task 2: IncidentController - AI Recommendation Plumbing (AC-06)

### Files to Modify
- `backend/src/main/java/com/orbit/backend/controller/IncidentController.java`

### Step 1: Write the failing test
Modify/add test for `generateRecommendation()` that verifies the AI's structured recommendation (`tool`, `parameters`, `reason`) is preserved and used instead of hardcoded if/else defaults.

Run: `./mvnw test -Dtest=IncidentControllerTest -v`
Expected: FAIL - test references new behavior not yet implemented

### Step 2: Run test to verify it fails
(See Step 1)

### Step 3: Implement the fix
In `generateRecommendation()`:
- Extract the structured `recommendation` object (`tool`, `parameters`, `reason`) returned by `POST /ai/v1/diagnose` instead of discarding it and overwriting with hardcoded defaults
- Normalize tool names (`restart_service` → `RESTART`, `scale_service` → `SCALE`, `rollback_deployment` → `ROLLBACK`)
- Preserve the AI's `reason` and bounded `parameters`
- Validate against `PolicyEngine` (if AI proposes unsupported tool or out-of-bounds parameter, mark policy `BLOCKED` rather than silently rewriting)
- Use the AI's recommendation as the basis for the action, falling back to deterministic only when AI recommendation is absent/invalid

### Step 4: Run test to verify it passes
Run: `./mvnw test -Dtest=IncidentControllerTest -v`
Expected: PASS

### Step 5: Commit
```bash
git add backend/src/main/java/com/orbit/backend/controller/IncidentController.java
git commit -m "feat: plumb AI structured recommendation in generateRecommendation (tool/parameters/reason preserved and validated)"
```

### Step 6: Verify no regressions in other tests

---

## Task 3: ActionController Safety Guards (SEC-05, SEC-10)

### Files to Modify
- `backend/src/main/java/com/orbit/backend/controller/ActionController.java`

### Step 1: Write failing test
Add tests for:
- `findAction()` returning 404 for unknown actionId (not returning last action in DB)
- `POST /api/v1/actions/{id}/verify` returning 409 when action status is not EXECUTED

Run: `./mvnw test -Dtest=ActionControllerTest -v`
Expected: FAIL - tests reference new safety behavior

### Step 2: Run test to verify it fails
(See Step 1)

### Step 3: Implement fixes
1. **Remove fallback in `findAction()`**: Delete the `if (!all.isEmpty()) return all.get(all.size() - 1);` fallback; throw 404 `ACTION_NOT_FOUND` instead when actionId not found.

2. **Enforce EXECUTED precondition on verification**: In `POST /api/v1/actions/{id}/verify`, reject actions whose status is not `EXECUTED` with 409 `ACTION_NOT_EXECUTED` so unapproved or unexecuted actions cannot mark an incident RESOLVED.

### Step 4: Run test to verify it passes
Run: `./mvnw test -Dtest=ActionControllerTest -v`
Expected: PASS

### Step 5: Commit
```bash
git add backend/src/main/java/com/orbit/backend/controller/ActionController.java
git commit -m "feat: enforce 404 for unknown actionId and 409 for unverified action verification"
```

### Step 6: Verify no regressions

---

## Task 4: PolicyEngine targetRevision Validation (SEC-05, SEC-10)

### Files to Modify
- `backend/src/main/java/com/orbit/backend/service/PolicyEngine.java`

### Step 1: Write failing test
Add test for `evaluatePolicy()` with ROLLBACK that validates `targetRevision` must be >= 1 and cannot exceed current known deployment revision when deployment history is present.

Run: `./mvnw test -Dtest=PolicyEngineTest -v`
Expected: FAIL - test references new policy validation

### Step 2: Run test to verify it fails
(See Step 1)

### Step 3: Implement the fix
Update `evaluatePolicy()` for `ROLLBACK` so `targetRevision` must be an integer `>= 1` and cannot exceed the service's current known deployment revision when deployment history is present (otherwise `BLOCKED` with a clear policy reason).

### Step 4: Run test to verify it passes
Run: `./mvnw test -Dtest=PolicyEngineTest -v`
Expected: PASS

### Step 5: Commit
```bash
git add backend/src/main/java/com/orbit/backend/service/PolicyEngine.java
git commit -m "feat: validate targetRevision bounds in PolicyEngine for ROLLBACK actions"
```

### Step 6: Verify no regressions

---

## Task 5: Flyway Migration Reconciliation (D013)

### Files to Modify/Create
- `backend/src/main/resources/db/migration/V2__reconcile_entities.sql` (NEW)
- Ensure JPA entities match every column/table in the SQL migration

### Step 1: Analyze missing columns/tables
From the JPA entities, identify all missing columns:
- `users.must_change_credentials` ✓ (already in UserEntity)
- `services.status` ✓ (already in ServiceEntity)
- `deployments.previous_revision/replicas/available_replicas` ✓ (already in DeploymentEntity)
- `incidents.incident_number/failure_type/outcome` ✓ (already in IncidentEntity, but check columns)
- `actions.policy_status/policy_reason/expected_verification` ✓ (already in ActionEntity)
- `approvals.incident_id` ✓ (already in ApprovalEntity)
- `audit_logs.label/detail` ✓ (already in AuditLogEntity)

Create `V2__reconcile_entities.sql` adding any missing columns/tables to match all JPA entities.

### Step 2: Create migration file
Write `V2__reconcile_entities.sql` with ALTER TABLE statements to add missing columns.

### Step 3: Verify migration applies cleanly
Run Flyway against test and dev profiles.

### Step 4: Commit migration file

---

## Task 6: Fail-Closed JWT_SECRET in Non-Dev Postgres Profile (SEC-08)

### Files to Modify
- Create `backend/src/main/resources/application-postgres.yml` (NEW)
- Modify `JwtService.java` if needed for validation

### Step 1: Create application-postgres.yml
```yaml
spring:
  flyway:
    enabled: true
    baseline-on-migrate: true
  jpa:
    hibernate:
      ddl-auto: validate
  
orbit:
  jwt:
    secret: 
      # No insecure empty/default fallback - must be explicitly set
    expiration-ms: 86400000
```

Actually, need to ensure `JWT_SECRET` minimum 32 chars and `DB_PASSWORD` explicitly set with no insecure empty/default fallback.

### Step 2: Configure no empty defaults
Ensure `orbit.jwt.secret` has no `${JWT_SECRET:orbit-agentic-devops-jwt-secret-key-32-chars-min-secure-2026}` fallback that's < 32 chars, and `spring.datasource.password` has no empty default.

### Step 3: Verify with postgres profile

### Step 4: Commit

---

## Task 7: Authenticated Load Test & Live Benchmark (AC-13, AC-14)

### Files to Modify
- `scripts/load_test.py`

### Step 1: Add auth flags
Add `--orbit-url` (default `http://localhost:8080`), `--username` (default `operator`), and `--password` (default `orbit`).

### Step 2: Implement authenticated incident creation
When `--trigger-orbit-incident` is used:
- Authenticate via `POST /api/v1/auth/login` using `http.cookiejar.CookieJar` (`HTTPCookieProcessor`) to capture the `ORBIT_TOKEN` cookie
- Call `POST /api/v1/incidents` with real observed error rate, p95 latency, and sample error status codes

### Step 3: Update evaluation for live mode
Update `tests/evaluation/system_c_orbit.py` so `--mode live` drives the real Spring Boot control-plane loop (`login` → `inject-fault` → `diagnose` → `approve` → `execute` → `verify`) against `http://localhost:8080`, recording real measured MTTD and MTTR wall-clock durations.

### Step 4: Test the scripts

### Step 5: Commit

---

## Task 8: Unit Tests for New Functionality

### Files to Modify/Create
- `backend/src/test/java/com/orbit/backend/controller/IncidentControllerTest.java`
- `backend/src/test/java/com/orbit/backend/controller/ActionControllerTest.java`
- `backend/src/test/java/com/orbit/backend/service/PolicyEngineTest.java`
- `backend/src/test/java/com/orbit/backend/service/KubernetesClusterAdapterTest.java` (add new tests)

### Step 1: Write tests covering:
- `IncidentController` preserving the AI's structured recommendation (`tool`, `parameters`, `reason`)
- `ActionController` returning 404 for unknown actionId and 409 when verifying an unexecuted action
- `PolicyEngine` blocking invalid `targetRevision` values
- `KubernetesClusterAdapter` parsing real pod/event/log/rollout/Prometheus evidence shapes

### Step 2: Run tests
`./mvnw test -q`

### Step 3: Commit test files

---

## Verification & Git Commit

### Final Verification Steps
1. Run `ai-service/.venv\Scripts\python.exe -m pytest -q` in `ai-service/`
2. Run `mvn test` in `backend/`
3. Run `npm test`, `npm run lint`, and `npm run build` in `frontend/`
4. Commit all changes cleanly to `main` with message:
   `feat(mvp-complete): plumb AI recommendation, real k8s/prometheus evidence, safety guards, flyway v2, and authenticated live load/eval scripts`

### Expected Outcomes
- 8/8 pytest passing in ai-service
- 31/31 JUnit tests passing in backend (plus new tests)
- 124/124 Vitest tests passing in frontend
- 0 lint errors across all modules
- Production build clean

---