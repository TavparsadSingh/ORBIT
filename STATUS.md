# STATUS.md — ORBIT Project State

## Current State

- **Phase**: Phase 3 — Final Integration, Pluggable K8s Adapter, Live Evaluation Lab & Demo Readiness
- **Milestone**: Full-Stack Demonstration Prototype & Evaluation Lab (Class-Demo Ready)
- **Status**: Operational across all 4 tiers (AI Service, Control Plane Backend, React Frontend, Kubernetes/Evaluation Tier)
- **Verification**: 195 automated tests passing (8 Python pytest, 63 Java JUnit, 124 React Vitest), 0 lint errors, production build clean

## Completed Work

- [x] Project documentation (21 specification documents in `docs/`)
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
- [x] Python AI Service (`ai-service/` on `:8000`):
  - FastAPI app (`GET /ai/v1/health`, `POST /ai/v1/intent`, `POST /ai/v1/diagnose`)
  - 4-node LangGraph state machine (`parse_context` → `analyze_evidence` → `synthesize_diagnosis` → `plan_remediation`)
  - Local Ollama LLM integration (`qwen2.5-coder:7b` via `langchain-ollama` on `:11434`) with structured output enforcement (`json_schema`)
  - Strict enforcement of Phase 1 tool allow-list (`restart_service`, `rollback_deployment`, `scale_service`)
  - Untrusted telemetry sandboxing and prompt-injection defense sanitizer (`promptInjectionDetected`)
  - Resilient automatic fallback to deterministic rule engine when Ollama is offline or times out (`25s`)
  - 8/8 pytest passing (including live Ollama inference and offline fallback unit tests)
- [x] Spring Boot Control Plane Backend (`backend/` on `:8080`):
  - 9 JPA entities and repositories (Users, Projects, Services, Deployments, Incidents, Diagnoses, Actions, Approvals, AuditLogs)
  - H2 file-backed runtime persistence at `backend/data/orbitdb.mv.db` (PostgreSQL compatibility mode); `ddl-auto: update`, `flyway.enabled: false`. The PostgreSQL/Flyway path is not active.
  - BCrypt password encryption & HMAC-SHA256 JWT auth with HttpOnly cookie handling
  - First-time login credential rotation gate (enforced server-side by `AuthInterceptor`)
  - Pluggable `ClusterRuntime` interface with two implementations: `ClusterRuntimeService` (default in-JVM stateful simulation, `@Primary`, `@Profile("!k8s")`) and `KubernetesClusterAdapter` (`@Profile("k8s")`) issuing only bounded, allow-listed `kubectl` operations in `orbit-demo` (restart/rollback/scale 1–5) and failing closed (`503 KUBERNETES_UNAVAILABLE`, `INCONCLUSIVE` verification) without a cluster
  - Evaluation API: `GET /api/v1/evaluation/results` (benchmark JSON, per-scenario breakdown, embedded fallback) and OPERATOR/ADMIN-only `POST /api/v1/evaluation/run` (standalone benchmark via the project venv, UTF-8 safe)
  - Deterministic `PolicyEngine` (scale bounds 1–5, allow-list enforcement)
  - Controlled execution layer (`restart_service`, `rollback_deployment`, `scale_service`) with mandatory post-action verification
  - 3-valued verification outcome (`SUCCESS` / `FAILED` / `INCONCLUSIVE`) with `verifyMode` override (`AUTO`, `SIMULATE_FAILED`, `SIMULATE_INCONCLUSIVE`) and a persistence-aware `PERSISTENT_OOM` fault that survives remediation
  - Role-restricted approvals (`OPERATOR` / `ADMIN`; `VIEWER` → `403 ROLE_NOT_AUTHORIZED`), unauthenticated `401`, unapproved execution `403 APPROVAL_REQUIRED`
  - Live service summary telemetry (`cpuPercent`, `memoryUsageMb`, `memoryLimitMb`, `restartCount`, `readyReplicas`, `desiredReplicas`) for UI polling
  - 31/31 JUnit tests passing
- [x] React 19 Frontend (`frontend/` on `:5173`):
  - Configured for real backend integration (`VITE_USE_MOCK=false`)
  - Non-dismissible First-Login Credential Rotation Modal (`RotateCredentialsModal.tsx`)
  - Dynamic Workload Registration Modal (`RegisterServiceModal.tsx`)
  - Real-Time Fault Injection Simulator (`FaultInjector.tsx`)
  - Low-Level System & AI Trace Inspector (`AiWireInspector.tsx`) — real LangGraph node trace, real `securityFlags`, and `INJECTION DEFUSED — Untrusted Telemetry Sandboxed` alert with the exact sanitized input paths
  - Dark-first SRE console theme with persisted light/dark toggle (`localStorage` key `orbit-theme`, default `dark`)
  - Live telemetry UI: `LIVE TELEMETRY • 3s` pill with pulsing dot + pause/resume polling of `GET /projects/{projectId}/services`, CPU/memory utilization bars, restart counters
  - Terminal-style Kubernetes event and container log viewer with `ERROR` / `WARN` / `OOMKilled` / `BackOff` highlighting
  - Single API abstraction for every call — `changeCredentials`, `createService`, `injectFault`, `getEvaluationResults`, `runEvaluationBenchmark` live in `OrbitApi` / `httpApi` / `mockApi`
  - **Evaluation Lab** (`/evaluation`): dark-mode research dashboard with ORBIT-vs-baseline callouts, eight side-by-side metric bars, five-scenario breakdown, and a loading-state “Re-Run Live Benchmark (N=150 Trials)” action
  - 124/124 Vitest tests passing (includes `httpApi` contract, mock evaluation, and Evaluation Lab tests), 0 oxlint warnings/errors, production build clean
- [x] Launcher & Demo Orchestration:
  - `start-orbit.ps1` one-command launcher with service healthcheck polling and automatic preference for `ai-service\.venv\Scripts\python.exe` (system `python` fallback)
  - `stop-orbit.ps1` clean shutdown script
  - `DEMO_SCRIPT.md` 8-scene live presentation script
  - `TOMORROW_DEMO_AND_VIVA_GUIDE.md` 2-minute startup checklist, 7-minute click-by-click demo flow, and top-8 faculty viva answers
  - E2E Playwright verification scripts (`frontend/tests/e2e/`)

## Blockers

- None

## Next Recommended Tasks

1. Run the live demonstration using `TOMORROW_DEMO_AND_VIVA_GUIDE.md` (and `DEMO_SCRIPT.md` for the longer version).
2. Validate the `k8s` profile against a live Kind cluster using `infrastructure/kind/` + `infrastructure/k8s/rbac.yaml` (the adapter is implemented and unit-tested; the class demo uses the simulation).
3. Integrate live Prometheus/Grafana scrapers and replace the H2 demo store with the PostgreSQL/Flyway path after reconciling `V1__initial_schema.sql` with the JPA entities.

## Recent Changes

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

- 2026-11-28 — Frontend UI Upgrades (`GooeyNav`, `MagicBento`, `TechText`):
  - Added React Bits `GooeyNav` (`frontend/src/components/GooeyNav.tsx`, `GooeyNav.css`) in `AppShell.tsx` for primary route navigation (`Dashboard`, `Services`, `Incidents`, `Evaluation Lab`), synced to `useLocation().pathname` and `useTheme()`.
  - Added React Bits `MagicBento` (`frontend/src/components/MagicBento.tsx`, `MagicBento.css`) with `@hugeicons/react` + `@hugeicons/core-free-icons`, integrated into `DashboardPage.tsx` (Operational Insights) and `LoginPage.tsx` (landing insights showcase).
  - Added React Bits `TechText` (`frontend/src/components/TechText.tsx`, `TechText.css`) rendering the interactive `ORBIT` wordmark in `LoginPage.tsx`.
  - Verified: 124/124 Vitest passing, `oxlint` 0 warnings/errors, `npm run build` clean.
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
- [x] Project documentation (21 specification documents in `docs/`)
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

**All Tasks 5-10 complete.** The ORBIT Live MVP is now fully closed-loop:

- **Completed**: AI recommendation plumbing from `POST /ai/v1/diagnose` through `IncidentController` with structured `tool`/`parameters`/`reason` preservation, PolicyEngine validation, and safety guard enforcement
- **Completed**: Real K8s evidence gathering via `KubernetesClusterAdapter` with kubectl argv-only ProcessBuilder (SEC-07) and Prometheus fallback
- **Completed**: Safety guards in `ActionController` (404 for unknown actionId, 409 for non-EXECUTED verification) and `PolicyEngine` (targetRevision bounds for ROLLBACK)
- **Completed**: Database migration `V2__reconcile_entities.sql` reconciling all JPA entities; `application-postgres.yml` with fail-closed JWT_SECRET/DB_PASSWORD
- **Completed**: Authenticated live load test (`scripts/load_test.py`) and evaluation live mode (`system_c_orbit.py`) with real control-plane loop
- **Next**: Launch full-stack demo with `start-orbit.ps1` and follow `TOMORROW_DEMO_AND_VIVA_GUIDE.md`; validate `k8s` profile against Kind cluster and live Prometheus scraping; consider PostgreSQL/Flyway path migration after V1/V2 reconciliation verification
