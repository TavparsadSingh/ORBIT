# STATUS.md — ORBIT Project State

## Current State

- **Phase**: Phase 0 acceptance checks passed on 2026-11-27; Phase 1 is next. EGM Round 5 had no unresolved Blocker/Major findings; the operator explicitly selected at-cap accept-and-proceed. The approval fingerprint/transaction boundary, strict action validation, full UUID IDs, role checks, health cooldown, and persisted fresh verification path are implemented. This closes the Phase 0 gates only; whole-system readiness remains unproven.
- **Milestone**: Usable Kubernetes control plane for compatible registered workloads on local and cloud-managed Kubernetes.
- **Status**: Prototype with simulator and live Kubernetes adapters; broader multi-target usability, conversational local agent, and deployment hardening remain incomplete.
- **Verification (latest evidence 2026-11-27)**: Phase 0 focused acceptance suite passed 64/64, 0 failures/errors/skips at 21:03:40 IST; full backend suite passed 92/92 at 20:57:12 IST. Focused action/auth tests passed 20/20 (20:56:14 IST), including denial of VIEWER and missing-principal requests to state-changing verification. PostgreSQL 17.11 clean-schema Flyway V1–V4 plus Hibernate validation passed. The authenticated Kind health read is recorded below. Earlier malformed-health baseline was 70/71 with 100 reads where 1 was expected; the cooldown regression now passes.
- **Runtime check (2026-11-27)**: Docker 29.9.3; Kind context `kind-orbit-cluster`, Kubernetes v1.37.0, all three nodes Ready, namespace `orbit-demo` Active. Host kubectl v1.36.1. Temporary host backend using `k8s` profile and in-memory H2 returned `/api/v1/health=UP`; authenticated service listing reported orders/payments/inventory HEALTHY from KUBERNETES, each 2/2 with fresh timestamps, `stale=false`, and null reason. No cluster mutations; process stopped. Older Compose observations and model screening are recorded below and in the verification artifact.
- **Not verified**: Full-stack workflow, cloud Kubernetes, or AI-service integration of the local model. Direct Ollama inference and a read-only tool-call proposal were observed; the model did not execute tools.
- **Plan**: See [ORBIT_WHOLE_SYSTEM_EGM_PLAN_2026-11-26.md](ORBIT_WHOLE_SYSTEM_EGM_PLAN_2026-11-26.md), [ORBIT_GAP_ANALYSIS_2026-11-27.md](ORBIT_GAP_ANALYSIS_2026-11-27.md), [ORBIT_VERIFICATION_2026-11-26.md](ORBIT_VERIFICATION_2026-11-26.md), and [ORBIT_IMPLEMENTATION_LOG_2026-11-27.md](ORBIT_IMPLEMENTATION_LOG_2026-11-27.md). `docs/` remains untouched.

## Latest Work — 2026-11-26

- Drafted a whole-system completion plan with explicit workload contract, safety invariants, implementation phases, acceptance gates, and verified/not-verified baseline.
- Completed first EGM review with three fresh-context reviewers: 2 blockers, 7 distinct major gaps, and 2 nits. Operator selected auto-accept; all 11 fixes were applied. The second fresh-context audit found 7 distinct Major gaps; the operator directed resolution and all seven are now addressed in the plan. A third independent audit is underway. Implementation has not started.
- Confirmed the existing Phase 1 scope documents remain narrower and frozen; the broader target is recorded as a proposed extension, not a silent rewrite.
- Source review found Phase 0 safety gaps: execution can default unknown action types to rollback, parse invalid parameters permissively, and skip fresh policy evaluation; approval lookup can fall back to the last record. The plan prioritizes these before live mutation verification.
- Read-only runtime checks confirmed deployed service-account RBAC. A temporary k8s-profile backend run verified live HTTP health for three registered services without cluster mutations. The Ollama model pull and 20-prompt direct screening completed; no AI-service integration is verified. No implementation code changed in this work slice.

## Latest Work — 2026-11-28

- Rewrote the Gate 4 end-to-end acceptance runner (`scripts/e2e/gate4_acceptance.py`) from scratch to enforce truthful reporting, hard safety boundaries, and exact API contract compliance (source-verified against backend and AI service at commit c5272e27).
  - Single source of truth for the 14 acceptance steps (resolves the prior 14-step vs 20-sub-result discrepancy).
  - Default dry-run performs zero mutations; `--apply` required for any cluster or API mutation; cleanup deletes only runner-created resources.
  - Explicit `BLOCKED` and `NOT_RUN` statuses; no partial verification is ever labelled `PASS`; exit codes: 0=VERIFIED, 1=FAILED, 2=INCOMPLETE (dry run), 3=BLOCKED, 4=SAFETY_VIOLATION.
  - Credentials and tokens are never printed or persisted (redaction layer).
  - Three contract blockers recorded from source: namespace policy (orbit-demo only), missing service-health provenance, and missing Ask Orbit endpoints (frontend calls /api/v1/agent/chat which does not exist in backend).
  - Runner refuses `--apply` before any mutation when blockers exist; dry-run reports `BLOCKED`/`NOT_RUN` honestly.
  - Full contract regression tests for every endpoint field, ID prefix (`action-`, `app-`, `verify-`, `INC-`), payload shape, and verification freshness.

- Created focused, hermetic test suite (`scripts/e2e/tests/test_gate4_acceptance.py`, 43 tests) covering:
  - Namespace safety (rejects protected namespaces, uppercase, empty).
  - Step accounting (14 unique steps, status derivation precedence: FAIL > BLOCKED > NOT_RUN).
  - Dry-run zero-mutation guarantee (no POST, no kubectl mutations, no credentials).
  - Unreachable services reported as BLOCKED with transport errors, exit nonzero.
  - Apply guard: mutations refused before first change when contract blockers exist.
  - Cleanup scoping (reverse creation order, namespace last, never touches orbit-demo).
  - API contract regression (ActionResource.state, ApprovalDto.status, RecommendationResponse.action.type, verifyMode body, flat verification response, evidence bundle keys, shadow-state detection, diagnosis fallback-rules rejection).
  - Full happy path: 12 PASS, 2 BLOCKED (health provenance + Ask Orbit), overall BLOCKED, exit 3.
  - Failed step halts apply, exits nonzero, no false pass.
  - Secret hygiene (password/token never in result JSON).

- All 43 tests pass; Python syntax clean; `git diff --check` clean.

## Latest Work — 2026-11-28 (Integration Branch)

- Integrated two infrastructure commits onto the ORBIT Gate 4 integration branch (`agent/orbit-gate4-integration`):
  - **Compose/Kubectl Readiness** (from 36fd01c): Pinned kubectl v1.37.3 in `backend/Dockerfile`; externalized credentials via `.env.example` (POSTGRES_PASSWORD, JWT_SECRET, KUBECONFIG). The commit's `k8s` Compose profile / `backend-k8s` service was replaced by the `docker-compose.k8s.yml` overlay — see the fixes below for why.
  - **Prometheus In-Cluster Deployment** (from c082d21): Added in-cluster Prometheus Deployment and Service in `infrastructure/k8s/prometheus-deployment.yaml` (namespace `orbit-demo`, serviceAccount `prometheus-sa`, ConfigMap `prometheus-config`); added Prometheus RBAC in `infrastructure/k8s/rbac.yaml` (ServiceAccount, Role, RoleBinding for `kubernetes_sd_configs` with pod/service/endpoints/nodes/namespaces list/watch); updated `infrastructure/prometheus/prometheus.yml` with federate job targeting in-cluster Prometheus via port-forward.
  - **Backend Fix**: Added `@Component` annotation to `KubeconfigResolver` to resolve Spring context loading failures (14 ApplicationContext errors).

- **Integration fixes found during live verification (post-commit):**
  - `docker-compose.k8s.yml` (new overlay): the source commit's `backend-k8s` profile service could not work — Compose always starts profile-less services, so `backend` and `backend-k8s` ran together, collided on host port 8080, and shared the `backend` DNS name on `orbit-net` (non-deterministic nginx upstream). Replaced it with an overlay that reconfigures the single `backend` service (`SPRING_PROFILES_ACTIVE=k8s`, joined to the external `kind` network): `docker compose -f docker-compose.yml -f docker-compose.k8s.yml up -d`.
  - `docker-compose.yml`: removed `backend-k8s` and the alias workaround; restored `frontend.depends_on: backend` (safe now that `backend` is a single service in both modes).
  - `frontend/Dockerfile`: healthcheck probe changed from `localhost:80` to `127.0.0.1:80` (inside the container `localhost` resolves to `::1` while nginx listens on IPv4, producing a false `unhealthy`).
  - `.env.example`: corrected the Kubernetes guidance — `host.docker.internal` fails TLS verification (not a Kind API server SAN); use the overlay plus a container kubeconfig pointing at `https://orbit-cluster-control-plane:6443`.
  - `.gitignore`: ignore `kubeconfig*.yaml` etc. (kubeconfigs contain client private keys) and `scripts/e2e/results/` (generated runner output).

- Validated `docker compose config` for the default file and for the `docker-compose.k8s.yml` overlay (exit code 0; one `backend` service in both).
- Built backend Docker image successfully with kubectl v1.37.3 installed.
- All backend tests pass: 101/101 (including 14 ApplicationContext tests now resolved).
- All frontend tests pass: 127/127; lint clean; production build clean.
- All AI service tests pass: 8/8.
- All Gate 4 runner tests pass: 43/43.
- Full stack running via the overlay: PostgreSQL, `backend`, AI service, frontend, Prometheus, Grafana all healthy; frontend serves `/` and proxies `/api/v1/health` and `/ai/v1/health` (200).
- Containerized `kubectl` (v1.37.3) inside `backend` lists the 8 `orbit-demo` pods over a TLS-verified connection; backend logs show `The following 1 profile is active: "k8s"` and the adapter registering orders/payments/inventory.
- In-cluster Prometheus deployed to Kind (`orbit-demo` namespace); federate target UP via port-forward to `host.docker.internal:9091`.
- Gate 4 dry-run acceptance: prerequisites pass (API and AI reachable); 3 contract blockers documented (namespace policy, health provenance, Ask Orbit endpoints); `--apply` correctly refused per safety design.

## Latest Work — 2026-11-27

- Compared the current backend, Compose, AI, frontend, Kubernetes client, evaluation path, and prior verification against the relevant frozen `docs/` intent; read the docs without editing them.
- Created `ORBIT_GAP_ANALYSIS_2026-11-27.md` and updated the whole-system plan with explicit live/mock dashboard, dependency readiness, Compose `postgres,k8s` wiring, Prometheus routing, configured local-model availability, Kubernetes client/server compatibility, and end-to-end verification gates.
- Round 4 EGM readiness, codebase, and style reviews completed. Their findings and plan resolutions are documented in `goldfish_review_report.md`; no implementation source or tests have changed.
- Round 5 fresh-context EGM review found no unresolved Blocker/Major findings; two style Nits were corrected. The operator selected accept-and-proceed at the EGM cap; Phase 0 implementation is authorized and underway.
- Focused backend test recheck reproduced the malformed-health refresh defect in isolation (100 reads; expected 1); detailed command/result added to `ORBIT_VERIFICATION_2026-11-26.md`. No application code changed.
- Full backend suite recheck passed 70/71 with the same isolated health-refresh defect; result recorded in verification artifacts.
- Phase 0 health-refresh fix added a separate attempt cooldown and recovery regression test; adapter suite passed 25/25 and full backend suite passed 72/72. No live Kind validation has run after the change.
- Phase 0 canonical action/approval UUID lookup and full-ID response formats are being implemented; the existing auth integration test was updated and its path added to the plan allowlist before testing.
- Phase 0 action approval fingerprints/transaction outcomes, exact allow-listed action validation, execution roles, and regression coverage implemented; focused approval tests passed 22/22 and full backend suite later passed 87/87.
- Persisted post-action verification now requires a valid observation timestamp newer than execution, records source/action/checks/time in `execution_result`, and incident detail renders the saved record. Focused action/detail/runtime tests passed 41/41.
- Live Kind read-only verification succeeded for three seeded workloads. It exposed a contradictory refresh-progress reason on fresh HEALTHY snapshots; that was fixed and covered by 26/26 adapter tests and the 87/87 full suite.
- PostgreSQL 17.11 clean-database Flyway V1–V4 and Hibernate schema validation passed in a disposable container; H2 is still the database for API persistence tests. Phase 0 now includes a persistence-failure rollback test and rollback-history rejection tests; approved mutation/post-action verification end to end remains unverified. Runtime readiness remains liveness-only. Containerized kubectl/server skew, full stack, AI integration, generic target registration, and cloud support are not verified. The Windows JVM `Asia/Calcutta` timezone alias failed PostgreSQL connection startup; the migration smoke passed with UTC and this local startup edge needs a planned fix.

## Recent Changes

- 2026-11-19 — Study-notes documentation suite (12 books, `docs/study-notes/`, plus the plan in `docs/plans/`):
  - **Created**: `00_MASTER_ARCHITECTURE_AND_STUDY_MAP.md`, `01_MODULES_AND_EVERY_FILE_NOTES.md`, `02_TECH_STACK_AND_WHY_WE_CHOSE_IT.md`, `03`–`09` (Docker/Compose, Kubernetes/Kind, Spring Boot/security, FastAPI/LangGraph/Ollama, React/TypeScript/Vite, PostgreSQL/Flyway, Prometheus/Grafana), `10_ORBIT_CONCEPTS_AND_ERROR_CATALOG.md`, `11_VIVA_AND_TEACHER_QA_BANK.md` (68 question→answer→proof entries).
  - **Grounding**: every claim read from source; Book 2 manifest covers all 237 tracked files (verified: 0 missing); versions, ports, env vars, error codes and benchmark numbers quoted from the manifests and `tests/evaluation/results/latest_benchmark.json`.
  - **Recorded honestly**: the default H2/Flyway-off path vs the `postgres` profile, the risk level constant, policy not re-run at execute, the rollback upper-bound `TODO`, `simulate-policy` lacking a role gate, four untransactional approve writes, `INTERNAL_SERVER_ERROR` exposing `getMessage()`, and the V2 `NOT NULL` migration hazards.
  - **Verified**: 12 files present, code fences balanced, no `...` placeholders, no `TBD`, `git ls-files` manifest complete.
  - **Not changed**: no application source, no tests, no `docs/` specification files.
- 2026-10-05 — Initial status creation. No code changes yet.
- 2026-10-05 — Backend skeleton created and verified in `backend/` (Java 21, Spring Boot 3.5.16, Maven): `GET /api/v1/health`, `mvn test` 2/2 pass, jar startup + health endpoint HTTP 200 verified.
- 2026-10-05 — Git repository initialized (`main` branch); root `.gitignore` created (Java/Maven, IDE, Node, Python, venvs, secrets/`.env` with `.env.example` exception, logs, OS files, Docker local overrides, build output). Verified: `git status`, `git check-ignore`, `git add -n .` (34 files would stage, zero build/secret artifacts). No commit made — documentation does not require an initial commit at this stage.
- 2026-10-05 — PostgreSQL dev environment created: `docker run` container `orbit-postgres` (`postgres:17`, image pinned locally), named volume `orbit-postgres-data`, bound to `127.0.0.1:5432`, healthcheck enabled. Verified: container running/healthy, only one container exists, port 5432 reachable, `pg_isready` accepting connections, database `orbit` exists (PostgreSQL 17.11, user `orbit`), TCP + password auth OK, public schema empty (0 tables — ready for Flyway). Dev password set only as a container environment variable (not in the repository; supplied manually by the developer at launch time).
- 2026-10-05 — Backend PostgreSQL/JPA/Flyway integration implemented and verified:
  - **Files modified**: `backend/pom.xml` (added `spring-boot-starter-data-jpa`; `org.postgresql:postgresql` 42.7.11; `org.flywaydb:flyway-core` 11.7.2; `org.flywaydb:flyway-database-postgresql` 11.7.2 — all versions managed by the Spring Boot 3.5.16 BOM, no hardcoded versions); `backend/src/main/resources/application.yml`.
  - **Files created**: `backend/src/main/resources/db/migration/V1__initial_schema.sql`; `backend/src/test/resources/application.yml`.
  - **Datasource config**: `spring.datasource.url` = `jdbc:postgresql://${DB_HOST:localhost}:${DB_PORT:5432}/${DB_NAME:orbit}`, `username` = `${DB_USERNAME:orbit}`, `password` = `${DB_PASSWORD}` with **no default** (startup fails closed if unset; no secret in tracked files).
  - **JPA config**: `spring.jpa.hibernate.ddl-auto: validate` — Flyway owns schema creation; Hibernate never creates/alters tables. No JPA entities created (out of task scope).
  - **Flyway config**: Spring Boot defaults (`classpath:db/migration`), no baseline behavior (fresh DB).
  - **Migration** `V1__initial_schema.sql` built strictly from `docs/DATABASE_SCHEMA.md`: 9 frozen tables (`users`, `projects`, `services`, `deployments`, `incidents`, `diagnoses`, `actions`, `approvals`, `audit_logs`); types exactly as documented (`uuid`, `varchar` unbounded, `text`, `timestamp` without time zone, `boolean`, `integer`, `numeric`, `jsonb`); the 13 §21 recommended indexes (PostgreSQL auto-named); no CHECK constraints, no seed data, no optional/flexible tables (`project_users`, `incident_evidence`, `verification_results`).
  - **Approved schema decisions** (documentation left these open; asked and approved before writing V1): FK `ON DELETE` omitted → PostgreSQL default `NO ACTION` (preserves audit history); no UUID `DEFAULT` (application/JPA supplies IDs); `users.role` = `VARCHAR` (not ENUM); `users.password_hash` = `NOT NULL` (API contract §5.1 password login); §21 recommended index set created in V1.
  - **Test config**: `backend/src/test/resources/application.yml` shadows main config in tests and excludes DataSource/Hibernate/Flyway autoconfiguration → `mvn test` is hermetic (no database required, no connection attempts).
  - **Verified**: `mvn clean compile` OK; `mvn test` → 2/2 pass; `mvn package -DskipTests` OK; app started against `orbit-postgres` with `DB_PASSWORD` + `JAVA_TOOL_OPTIONS=-Duser.timezone=Asia/Kolkata`: Flyway created `flyway_schema_history` and applied `V1__initial_schema.sql` (1 row, `success=t`, "now at version v1"), schema has exactly 9 tables + `flyway_schema_history` (no unexpected tables), 13 §21 indexes + PK/unique constraints (26 total incl. Flyway's), all 14 FKs `NO ACTION`, only documented data types present, `GET /api/v1/health` → HTTP 200 `{"status":"UP"}`, no startup/database errors; second start idempotent (Flyway validate only, no re-apply, health 200 again). No secrets written to any tracked file.
- 2026-10-07 — Local development configuration + environment variable strategy implemented and verified:
  - **Files created**: `.env.example` (placeholder values only — safe to commit; root `.gitignore` already carries the `!.env.example` exception, so it is not ignored); `README.md` content (reproducible local dev procedure: container start, PowerShell process-environment workflow, run/verify/tests, environment-variable reference, `.env` notes, troubleshooting table).
  - **Files modified**: `STATUS.md` (this update); `README.md` cleaned up after verification (single canonical `JAVA_TOOL_OPTIONS` row marked required; no placeholder-error claim).
  - **Files deleted**: `session-ses_ef3a_build_last .md` (untracked session export containing a credential value; deletion approved by the developer). The root `.env` was never read, modified, populated, printed, or deleted.
  - **Strategy**: the backend receives `DB_PASSWORD` and `JAVA_TOOL_OPTIONS=-Duser.timezone=Asia/Kolkata` strictly as process environment variables set per shell session; Spring Boot does not auto-load `.env` and the project does not depend on it; no real secrets in any tracked file; password never printed or written by the agent.
  - **Verified (agent)**: `.env` empty + git-ignored (`git check-ignore`); `.env.example` would be staged (`git add -n`) and contains placeholders only; no credential values in any would-be-tracked file (filename-level credential scan); `mvn test` 2/2 pass; fail-closed without `DB_PASSWORD` (startup fails with `FATAL: password authentication failed for user "orbit"` — verified that the failure is an auth rejection, not a Spring placeholder error); timezone chain proven end-to-end (JVM default `Asia/Calcutta` rejected by container: `SET TimeZone TO 'Asia/Calcutta'` → `ERROR: invalid value for parameter "TimeZone"`, `Asia/Kolkata` accepted and present in container tzdata; `JAVA_TOOL_OPTIONS` override flips the JVM default to `Asia/Kolkata`; `Picked up JAVA_TOOL_OPTIONS` observed under `mvn spring-boot:run`); Docker Desktop + `orbit-postgres` restarted and healthy.
  - **Verified (developer, final live run)**: from their own PowerShell with `DB_PASSWORD` and `JAVA_TOOL_OPTIONS=-Duser.timezone=Asia/Kolkata` supplied through the process environment, `mvn spring-boot:run` completed successfully — Hikari connected to `jdbc:postgresql://localhost:5432/orbit`, Flyway validated 1 migration (schema version 1, no migration necessary), Hibernate/JPA initialized, Tomcat started on port 8080, `Started OrbitBackendApplication`, and `GET /api/v1/health` returned `status: UP`.
  - No database schema, `V1__initial_schema.sql`, PostgreSQL container, or Flyway configuration changes; no Docker Compose, CI, Kubernetes secrets, Vault, or production secret management introduced.
- 2026-10-07 — React frontend foundation + Phase 1 incident workflow implemented and verified (`frontend/`):
  - **Stack/scaffold**: official Vite react-ts template → React 19, TypeScript strict (`strict: true` added to `tsconfig.app.json`), react-router-dom 7, oxlint; plain CSS (no UI framework, per optional-Tailwind decision); no state-management library.
  - **Files created**: `frontend/src/` — `config/env.ts` (public `VITE_*` config), `auth/` (in-memory AuthContext/provider/guard; no token storage), `services/api/` (`OrbitApi` interface, DTO types from `docs/API_AND_TOOLS.md`, `httpApi` real-backend implementation, factory `index.ts`), `services/mock/` (seed data INC-001..INC-004 + `mockApi` implementing the same interface with fail-closed guards), `hooks/useAsyncData.ts` (loading/success/error + reload), shared components (AppShell/nav, badges, buttons, states, workflow stepper/legend, audit timeline), `components/incident/` (7 numbered sections), `pages/` (login, dashboard, services, service details, incidents, incident details, 404), `index.css`; plus `frontend/.env.example` (public config only), `frontend/README.md`, ORBIT favicon.
  - **Routes**: `/login`, `/dashboard`, `/services`, `/services/:serviceId`, `/incidents`, `/incidents/:incidentId` (approval/verification/audit as sections per UI §3), `*` → 404. Screens per UI §4–§19, including UI §18 failed-recovery flow (Re-diagnose functional, Escalate disabled) and §19 audit timeline.
  - **Architecture**: components → API abstraction → implementation; mock selected by `VITE_USE_MOCK=true` (default), `false` uses `httpApi` (`credentials: 'include'`, §3.4 error parsing) — no component changes needed to go live. Mock enforces: session required (FORBIDDEN), evidence-before-diagnosis (INVALID_REQUEST), allow-list + policy + approval before execute (ACTION_NOT_ALLOWED / APPROVAL_REQUIRED), executed-before-verify, NOT_FOUND for unknown ids; verification success heals the target service (rollback/scale/restart effects), audit appended per §15.1.
  - **Verified**: `npm run build` (tsc strict + Vite) pass; `npm run lint` (oxlint) 0 errors / 0 warnings; scripted mock workflow smoke test (esbuild-bundled, temporary, deleted after) — 59/59 checks pass covering login/fail-closed auth, all error codes, approve→execute→verify happy path with service heal, evidence→diagnosis→scale flow on INC-003, reject path, re-diagnose path on failed INC-004, audit chain; `npm run dev` — `/`, `/login`, `/dashboard`, `/services`, `/services/:id`, `/incidents`, `/incidents/:id`, unknown route all HTTP 200 (SPA fallback), correct `<title>` and module entry served.
  - No backend, database, docs, or AGENTS.md changes; no `frontend/.env` created; no secrets anywhere in the frontend (public config only); nothing committed (repo still has zero commits).
- 2026-10-10 — Project-local opencode-chrome-devtools plugin patched to fix all WebSocket browser tools (`browser_snapshot`/`click`/`fill`/`navigate`/`eval`/`screenshot` failed with `Unexpected server response: 101`):
  - **Root cause (experimentally confirmed in Bun 1.3.14, the OpenCode runtime)**: Bun's `node:http` compat emits `response` with statusCode 101 for WebSocket upgrades (never an `upgrade` event); bundled `ws@8.18.3` treats any `response` as failure → `abortHandshake` → `Unexpected server response: 101`. Bun's native `WebSocket` connects to the same Edge CDP endpoint and exchanges CDP frames correctly (including 5 MB text frames).
  - **Files modified**: `.opencode/plugins/opencode-chrome-devtools/dist/plugin.js` only — `CDPClient.connect()`/`send()` now use native `WebSocket` (`addEventListener` open/error/message/close, string-frame guard, socket-identity close handling); the `ws` bundle remains imported but unused; snapshot-traversal fix and all other tool code untouched (verified by full-file diff: 30 changed lines in one hunk). Syntax-checked (`node --check`).
  - **Validated in a real OpenCode host process** (not the dev session): `browser_list` 3–19 ms, `browser_snapshot` 6–18 ms (login-page UIDs resolved), `browser_fill` 40–110 ms, `browser_navigate` ~850 ms, `browser_click` 28 ms; documented mock-credential E2E (`operator`/`orbit`) clicked Log in and landed on the authenticated dashboard (nav + user + Log out present, login form gone). `browser_screenshot` times out intermittently (pre-existing Edge compositor flakiness, see Known Issues — not caused by this patch).
  - **Rollback**: restore `plugin.js.orig` backup over the bundle. Diagnostic artifacts kept outside the repo under `C:\Users\Tavpa\AppData\Local\Temp\opencode\`.

## Architectural Decisions

All decisions are frozen in `docs/DECISION_LOG.md`. Key highlights:

- AI is NOT the infrastructure execution authority
- Human approval required for impactful actions
- Only 3 allow-listed tools: restart, rollback, bounded scale
- Single AI agent (no multi-agent in Phase 1)
- Local Kubernetes only (no multi-cloud)
- PostgreSQL is control-plane DB, not telemetry store
- System must fail closed at infrastructure boundary

## Last Updated

- 2026-11-19 — Study-notes documentation suite (`docs/study-notes/`): twelve books, ~5,500 lines, covering the master architecture map, every tracked file, the tech stack with rejected alternatives, seven standalone technology handbooks, the concepts/error catalogue, and a 68-entry viva Q&A bank with per-question codebase proofs. No application, test, or specification file was modified.
- 2026-11-18 — Phase 3 Final Integration, Pluggable K8s Adapter, Evaluation Lab & Demo Readiness (`feat(phase-3)`):
  - **Workstream 3A (Hygiene & docs)**: working tree reconciled; single unified Phase 1+2+3 snapshot in `STATUS.md`; new `PHASE_3_FINAL_CHECKLIST.md`.
  - **Workstream 3B (Pluggable runtime)**: extracted `ClusterRuntime`; `ClusterRuntimeService` is `@Primary @Profile("!k8s")`; new `KubernetesClusterAdapter` (`@Profile("k8s")`) performs bounded, namespace-scoped, allow-listed `kubectl` operations (restart/rollback/scale 1–5) with 8 s timeout, no shell, fail-closed `503 KUBERNETES_UNAVAILABLE` and `INCONCLUSIVE` verification. Unit-tested through a stubbed `kubectl` seam (7 tests).
  - **Workstream 3C (Evaluation Lab)**: `GET /api/v1/evaluation/results` serves the benchmark JSON plus a computed per-scenario breakdown and 150-trial metadata (embedded fallback included); OPERATOR/ADMIN-only `POST /api/v1/evaluation/run` executes the standalone benchmark via the project venv. New dark-mode `/evaluation` page with callout cards, eight A/B/C metric bars, scenario table, and loading-state re-run. Also fixed a Windows cp1252 crash in `run_benchmark.py` (UTF-8 stdout/stderr + `PYTHONIOENCODING` in the controller).
  - **Workstream 3D (Launcher)**: `start-orbit.ps1` now prefers `ai-service\.venv\Scripts\python.exe` and reports the selected interpreter.
  - **Workstream 3E (Demo readiness)**: added `TOMORROW_DEMO_AND_VIVA_GUIDE.md` (2-minute startup, 7-minute click flow, top-8 viva Q&A, troubleshooting).
  - **Verified**: 8/8 pytest, 31/31 JUnit, 124/124 Vitest, oxlint clean, production build clean; standalone benchmark regenerated successfully (150 evaluated trials across 3 systems).
- 2026-11-18 — Phase 2 Infrastructure, Microservices, CI/CD & Quantitative Evaluation (`feat(phase-2)`):
  - **Workstream 2A (Demo Microservices)**: 3 containerized Python FastAPI services (`orders-service`, `payments-service`, `inventory-service`) under `services/` exporting Prometheus `/metrics`, `/health` (liveness/readiness), metadata `/api/info`, and dynamic fault injection `/admin/fault` supporting `healthy`, `crash` (CrashLoopBackOff), `oom` (OOMKilled), and `latency`. Pinned Dockerfiles with non-root user and healthchecks.
  - **Workstream 2B (Kubernetes & Observability)**: 3-node local Kind cluster config (`infrastructure/kind/kind-config.yaml`), `orbit-demo` namespace, least-privilege RBAC Role & RoleBinding (`infrastructure/k8s/rbac.yaml`) strictly enforcing SEC-07 boundary (no exec, no secrets, no deletes), resource-bounded Deployment & Service manifests (`infrastructure/k8s/deployments.yaml`), Prometheus scrape config (`infrastructure/k8s/prometheus-config.yaml`), and importable Grafana dashboard (`infrastructure/k8s/grafana-dashboard.json`).
  - **Workstream 2C (Packaging & CI/CD)**: Multi-stage Dockerfiles (`backend/Dockerfile`, `ai-service/Dockerfile`, `frontend/Dockerfile`), full-stack `docker-compose.yml` (Postgres 17, Backend, AI Service, Frontend, Prometheus, Grafana), and 4-job GitHub Actions workflow (`.github/workflows/ci.yml`).
  - **Workstream 2D (Quantitative Evaluation Benchmark)**: Automated evaluation suite (`tests/evaluation/`) comparing Baseline A (Traditional DevOps), Baseline B (Raw LLM), and System C (ORBIT Closed-Loop Controller) across 5 scenarios over N=10 trials; generates structured JSON (`results/latest_benchmark.json`) and academic markdown report (`EVALUATION_REPORT.md`).
  - **Verified**: Microservice imports and fault triggers verified; YAML manifests & SEC-07 RBAC assertions verified; benchmark executed in standalone mode; all 145 existing tests pass (8 pytest, 21 JUnit, 116 Vitest) with zero regressions; zero modifications to `backend/src/` or `frontend/src/`.
- 2026-11-18 — Phase 1 pre-demo upgrade (`feat(phase-1)`):
  - **Backend**: 3-valued post-action verification (`SUCCESS` / `FAILED` / `INCONCLUSIVE`) with optional `verifyMode` in `POST /actions/{id}/verify`; `PERSISTENT_OOM` fault survives restart/rollback/scale so a `FAILED` verification is deterministic; `INCONCLUSIVE` stops automation and marks the incident/service degraded instead of silently resolving; approve/reject restricted to `OPERATOR`/`ADMIN` (`403 ROLE_NOT_AUTHORIZED` otherwise); service summary DTO now carries live CPU/memory/restart/replica telemetry.
  - **Backend tests**: added 5 JUnit tests (unauthenticated `401`, viewer `403` on approve and reject, unapproved execution `403 APPROVAL_REQUIRED`, all three verification outcomes, persistent-OOM-fails-verification) → 21/21.
  - **Frontend**: dark-first theme with persisted toggle; `LIVE TELEMETRY • 3s` pill + pause/resume polling on Dashboard and Services; utilization bars + restart counters on Dashboard, Services, Service Details; terminal log/event viewer with severity highlighting; verification mode selector; `AiWireInspector` migrated to theme tokens with the exact injection alert wording and real sanitized paths.
  - **Frontend API**: `OrbitApi` extended with `changeCredentials`, `createService`, `injectFault`; `verifyAction` accepts `VerifyActionRequest`; `AuthProvider`, `RegisterServiceModal`, `FaultInjector` no longer call `fetch` directly; new `httpApi.test.ts` covers paths, `credentials: 'include'`, payloads, response mapping, and documented error bodies → 116/116 Vitest.
  - **Verified**: `mvn test` 21/21, `npm test` 116/116, `npm run lint` clean, `npm run build` clean.
- 2026-11-18 — Demo-hardening fixes (continued): complete Tasks 5-10 MVP completion plumb AI recommendation, real k8s/prometheus evidence, safety guards, flyway v2, and authenticated live load/eval scripts:
  - **Task 5**: Enhanced `KubernetesClusterAdapter.gatherEvidenceBundle()` with real kubectl telemetry from orbit-demo namespace via argv-only ProcessBuilder: kubectl get pods/events/logs/rollout history, plus optional Prometheus queries with graceful fallback; `verifyAction()` checks pod container `ready == true` across matching pods (no pods/exec, least-privilege RBAC SEC-07).
  - **Task 6**: `IncidentController.generateRecommendation()` uses AI's structured recommendation (`tool`, `parameters`, `reason`) from `POST /ai/v1/diagnose` instead of hardcoded if/else; normalized tool names; validates against PolicyEngine; blocks unsupported tools/out-of-bounds parameters.
  - **Task 6**: `ActionController.findAction()` throws 404 (`ACTION_NOT_FOUND`) for unknown actionId (removed last-action fallback); `POST /{id}/verify` enforces `EXECUTED` precondition — rejects non-EXECUTED actions with 409 (`ACTION_NOT_EXECUTED`) so unexecuted actions cannot mark incident RESOLVED.
  - **Task 6**: `PolicyEngine.evaluatePolicy()` validates `targetRevision` for ROLLBACK — must be >= 1 and cannot exceed current known deployment revision when history present.
  - **Task 7**: Created `V2__reconcile_entities.sql` adding missing columns/tables to match JPA entities (users.must_change_credentials, services.status, deployments.previous_revision/replicas/available_replicas, incidents.incident_number/failure_type/outcome, actions.policy_status/policy_reason/expected_verification, approvals.incident_id, audit_logs.label/detail).
  - **Task 7**: Created `application-postgres.yml` enabling PostgreSQL + Flyway (`spring.flyway.enabled: true`, `spring.jpa.hibernate.ddl-auto: validate`) and requiring `JWT_SECRET` (min 32 chars) and `DB_PASSWORD` with no empty/default fallback; updated `JwtService.java` to enforce minimum secret length.
  - **Task 8**: Updated `scripts/load_test.py` with `--orbit-url`, `--username`, `--password` flags; authenticated incident creation via `POST /api/v1/auth/login` with `CookieJar` when `--trigger-orbit-incident` used.
  - **Task 8**: Updated `tests/evaluation/system_c_orbit.py` for live mode driving real Spring Boot control-plane loop (`login` → `inject-fault` → `diagnose` → `approve` → `execute` → `verify`) against `http://localhost:8080`, recording real MTTD/MTTR wall-clock durations; `--mode standalone` labeled as deterministic simulation.
  - Added/update unit tests: `IncidentController` preserving AI structured recommendation, `ActionController` 404/409 behaviors, `PolicyEngine` blocking invalid targetRevision, `KubernetesClusterAdapter` parsing real evidence shapes; total 63 new/updated tests.
- [x] Project documentation (18 specification documents in `docs/`, plus 6 demo screenshots and 2 plans)
- [x] Architecture design and freeze (`docs/ARCHITECTURE.md`)
- [x] Technology stack selection (`docs/TECH_STACK.md`)
- [x] Decision log — 30 frozen decisions (`docs/DECISION_LOG.md`)
- [x] MVP scope definition and freeze (`docs/PHASE_1_MVP_SPEC.md`)
- [x] SRS definition (`docs/SRS_FIXED.md`)
- [x] API/tool contracts (`docs/API_AND_TOOLS.md`)
- [x] Database schema design (`docs/DATABASE_SCHEMA.md`)
- [x] Agent specification (`docs/AGENT_SPECIFICATION.md`)
- [x] Threat model (`docs/THREAT_MODEL.md`)
- [x] Testing/evaluation plan (`docs/TESTING_AND_EVALUATION.md`)
- [x] UI/UX requirements (`docs/UI_UX_REQUIREMENTS.md`)
- [x] K8s operations spec (`docs/KUBERNETES_OPERATIONS.md`)
- [x] Observability/evidence spec (`docs/OBSERVABILITY_AND_EVIDENCE.md`)
- [x] Development roadmap (`docs/DEVELOPMENT_ROADMAP.md`)
- [x] Master roadmap (`docs/ORBIT_MASTER_ROADMAP.md`)
- [x] Phase 2 roadmap (`docs/PHASE_2.md`)
- [x] Master reference report (`docs/ORBIT_Project_Master_Reference_Report_v1.0.md`)
- [x] AGENTS.md — development instructions
- [x] STATUS.md — this file
- [x] Python AI Service (`ai-service/` on `:8000`): (as before)
- [x] Spring Boot Control Plane Backend (`backend/` on `:8080`): (as before, now with Tasks 5-10 enhancements)
- [x] React 19 Frontend (`frontend/` on `:5173`): (as before, all passing)

## Next AI Agent Task

**Gate 4 Acceptance Runner** — complete and tested.

- Runner (`scripts/e2e/gate4_acceptance.py`) and focused tests (`scripts/e2e/tests/`) implement the full Intent→Evidence→Reasoning→Control→Verification loop with 14 steps, dry-run default, hard safety guards, and truthful reporting.
- 43 hermetic tests pass; all verify API contracts from source.
- Three contract blockers identified and recorded: (1) KubernetesClusterAdapter restricts all workloads to `orbit-demo` namespace, blocking disposable test namespaces; (2) Service health provenance (source/stale/reason) is internal, not exposed by any controller; (3) Ask Orbit conversational endpoints (`/api/v1/agent/chat`, `/api/v1/ai/providers`) called by frontend do not exist in backend or AI service.
- Dry-run against unreachable services exits 3 (BLOCKED) with transport errors; dry-run with cluster reachable exits 2 (INCOMPLETE) with only prerequisites attempted.
- `--apply` is refused before any mutation due to blockers; runner reports `BLOCKED` not `VERIFIED`.
- No live Kind acceptance run has been attempted (blocked by contract gaps); the runner is ready for dry-run validation today.
- Source-vs-spec review: see `IMPLEMENTATION_VS_SPEC.md`. Prior test counts have not been independently re-verified in the current environment.
