# EGM Stage 9 Plan Review

**Date:** 2026-11-26  
**Target:** ORBIT_IMPLEMENTATION_PLAN_2026-11-26.md  
**Review mode:** Fresh-context implementation-readiness and design/safety critique  
**Read-only baseline:** AGENTS.md, Phase 1 MVP, architecture, API/tool, testing, Kubernetes, observability, threat, and decision specifications under docs/. No files under docs/ were edited.

## Reviewers

- EGM implementation-readiness Goldfish: completed; inputs accessible.
- EGM codebase-details Goldfish: completed; inputs accessible.
- EGM design-critic Goldfish: completed; inputs accessible.

## Findings and Resolution

### Blocker — Benchmark could request action execution without human approval

The current live evaluation path in tests/evaluation/system_c_orbit.py sends an action execution request. Its approval section comments that approval is simulated; there is no real operator approval step in that script.

**Resolution in the plan:** Task 5 makes live evaluation read-only and forbids calls to the execute endpoint. It requires no inferred recovery success and stage-specific failure tests. Operator-approved recovery is reserved for the application workflow and isolated Kind end-to-end checks.

### Major — Namespace restriction was assumed but not implemented

The adapter's orbit-demo value is only a default. Service registration accepts caller-provided namespaces, and adapter operations use the registered namespace.

**Resolution in the plan:** The existing orbit-demo namespace is made the explicit sole allowed namespace for this Phase 1 slice. Registration, workload setup, and health reads reject any other namespace before invoking kubectl. Tests must assert no subprocess was started.

### Major — Health states and timing bounds were underspecified

The first plan draft left zero-replica status, readiness conditions, freshness, coalescing, concurrency, and request budgets to implementer choice.

**Resolution in the plan and implementation:** Fixed status rules are written: zero desired replicas is DEGRADED; zero-ready with positive desired count is UNHEALTHY; partial matching counts are DEGRADED; contradictory signals or invalid observations are UNKNOWN. The implementation uses a 3-second refresh/coalescing window, 10-second maximum observation age, four concurrent service refreshes, a SynchronousQueue (no queue), an 8-second per-command timeout, and a non-blocking API response. There is no 9-second total refresh budget because the API returns without waiting for the child process.

### Major — Plan write boundaries were not exact

The first draft used directories, conditional file lists, and unresolved DTO locations in the detailed plan.

**Resolution in the plan:** Track A now names every planned source/test file and marks create versus modify. Task 1 is read-only. Post-presentation Track B is explicitly a planning checkpoint, not an implementation scope or implicit file allow-list.

### Major — Live evaluation errors could be reported as partial success

The evaluator catches some request failures and converts them into result fields, and it may invent an action ID when lookup fails.

**Resolution in the plan:** Each required live stage must fail the trial on HTTP, JSON, identifier, or operation errors. Invented action identifiers and swallowed verification failures are prohibited and covered by named tests.

### Additional source correction — JWT defaults are committed in configuration

JwtService itself rejects missing/short secrets, but application.yml, application-postgres.yml, and Compose supply committed fallback values. The operational plan now records this precisely and reserves removal/verification for a separate post-presentation plan with an exact file boundary.

## Stage 9 Re-review

The fresh reviewers confirmed exact paths, fixed health rules/timings, docs exclusion, and the later planning checkpoint. They then identified:

- **Nit:** Recommendation failures were required to fail live evaluation but omitted from the failure matrix. The matrix now includes diagnosis/recommendation failures, invalid JSON, non-2xx responses, and missing incident identifiers.
- **Major:** Namespace validation covered registration and health reads but not all existing adapter operations. The revised plan enforces the invariant in the common namespace resolver used by evidence collection, verification, restart, rollback, and scale, and calls for no-process tests.
- **Major:** Verification was incorrectly required from the read-only live evaluator. The revised plan removes action lookup and verification from live benchmark flow and requires both action execution and verification to be marked NOT_REQUESTED.
- **Major:** The health concurrency and cancellation mechanism was unspecified. The revised plan names a four-worker fixed ThreadPoolExecutor, SynchronousQueue, in-flight per-service FutureTask coalescing, one combined Deployment/Pod query, 8-second child timeout, forced child-process termination on interruption, and snapshot caching only after full validation. The implementation returns immediately rather than imposing an API wait deadline.
- **Major:** New test paths were inconsistently marked create/modify. The revised plan creates each test once in Task 2 and modifies it in later tasks.

These corrections were applied after the single permitted re-audit for Stage 9; they were checked against reviewer comments and source paths, but were not sent through a third EGM review. The user confirmed Track A and requested implementation. Implementation subsequently added bounded health snapshots, namespace enforcement, truthful dashboard health, and read-only live evaluation. Frontend verification passed; backend and Python test suites remain unverified because their runtimes are unavailable in this environment. See root `STATUS.md` for the current operational snapshot.
