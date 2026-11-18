# STATUS.md — ORBIT Project State

## Current State

- **Phase**: Phase 1 — Semester MVP
- **Milestone**: Pre-Gate 0 — Week 1 (Project Foundation — in progress)
- **Week**: 1
- **Overall**: Backend skeleton + PostgreSQL/JPA/Flyway persistence wired and verified; local development configuration and environment-variable strategy documented and verified; React + TypeScript frontend implemented (Phase 1 incident workflow on mock API) and verified; AI service not yet implemented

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
- [x] Spring Boot backend skeleton (`backend/`) — Maven build, `GET /api/v1/health`, 2 tests, startup verified
- [x] Git repository initialized (`main` default branch, strategy per `docs/TECH_STACK.md` §13) and root `.gitignore` created — no commits yet
- [x] PostgreSQL local dev environment — Docker container `orbit-postgres` (`postgres:17`), healthy, verified (see Recent Changes)
- [x] Backend PostgreSQL/JPA/Flyway integration — dependencies, env-var datasource config, `ddl-auto: validate`, first migration `V1__initial_schema.sql` (9 frozen tables + §21 indexes), startup/health/schema verified against `orbit-postgres` (see Recent Changes)
- [x] Local development configuration + environment variable strategy — `.env.example` (placeholder values only, commit-safe), `README.md` runbook (PowerShell process-environment workflow), no secrets in tracked files, verified end-to-end including a developer-performed live run (see Recent Changes)
- [x] React frontend foundation + Phase 1 incident workflow (`frontend/`) — Vite + React 19 + TypeScript (strict), six screens, mock-first API layer implementing `docs/API_AND_TOOLS.md`, verified via build, lint, scripted workflow smoke test, and dev-server route checks (see Recent Changes)
- [x] Patched project-local opencode-chrome-devtools plugin (`.opencode/plugins/opencode-chrome-devtools/dist/plugin.js`) — replaced the bundled `ws`-package WebSocket in `CDPClient` with native `WebSocket`; root cause of `Unexpected server response: 101` under Bun 1.3.14 confirmed by experiment (Bun's `node:http` emits `response` with status 101 instead of `upgrade`, tripping `ws`'s abortHandshake). Validated end-to-end in the real OpenCode host runtime: list/snapshot/fill/navigate/click + mock-credential login E2E (operator → dashboard)

## In Progress

- Week 1 Project Foundation — in progress. Backend skeleton, Git foundation, PostgreSQL environment, backend persistence, local development configuration/env strategy, and the React frontend (foundation + full incident workflow) complete; no task currently underway.

## Next Tasks (Week 1 — Project Foundation)

1. ~~Set up React frontend application~~ — done (foundation + Phase 1 incident workflow, mock-backed)
2. Set up Python AI service (FastAPI)
3. ~~Create local development configuration~~ — done (README runbook + `.env.example`)
4. ~~Establish environment variable/secret strategy~~ — done (process-environment strategy; no secrets in Git)
5. Create initial CI workflow (GitHub Actions)
6. Create basic service-to-service communication

Reference: `docs/DEVELOPMENT_ROADMAP.md` — Week 1 section

## Blockers

- None currently

## Known Issues

- Backend startup requires two process-level environment inputs, documented in `README.md`: `DB_PASSWORD` (developer-supplied per shell session; never stored in or printed from the repository) and `JAVA_TOOL_OPTIONS=-Duser.timezone=Asia/Kolkata` (mandatory in this environment: pgjdbc sends the JVM default timezone, and the Windows-default legacy alias `Asia/Calcutta` is absent from this `postgres:17` container's tzdata — without it the server rejects the connection with `invalid value for parameter "TimeZone": "Asia/Calcutta"`)
- No JPA entities/repositories yet — `ddl-auto: validate` currently validates an empty entity model; entities come with the persistence/feature tasks
- Repository has no commits yet and no remote — nothing has been committed or pushed
- The environment variable strategy covers the backend only; frontend/AI service configuration arrives with those tasks (frontend now has a commit-safe `frontend/.env.example` with public config only)
- Backend implements only `GET /api/v1/health`, so the frontend runs on the in-browser mock API (`VITE_USE_MOCK=true`, the default); switching to the real backend requires no component changes once backend endpoints exist
- Browser click-through of the frontend has not been performed by the agent — verification was build, lint, a scripted mock-workflow smoke test (59 checks), and dev-server HTTP route checks; a human demo pass in the browser remains
- Mock policy checks always evaluate `PASSED`, execution always succeeds, and each incident has a fixed verification outcome (INC-001/INC-003 → SUCCESS, INC-004 → FAILED); `Escalate` is intentionally disabled (Phase 1 manual process)
- Untracked non-project files in the repo root (`orbit-old-session.json`, `session-ses_ef3b_plan_last.md`, `PPT*.pptx`) are not deliverables — do not commit them. `session-ses_ef3a_build_last .md` was deleted on 2026-10-07 because it contained a credential value.
- `browser_screenshot` (CDP `Page.captureScreenshot`) is flaky in this environment — probe matrix showed both default and `fromSurface:false` variants randomly hang (up to 60s) or succeed on headful Edge 154; other browser tools are stable. No plugin workaround added (not evidence-backed); treat screenshot timeouts as environmental
- The patched plugin bundle is a generated artifact (no plugin `src/` present locally) — a future rebuild from the published package would overwrite the patch; re-apply the `CDPClient` native-`WebSocket` hunk if the bundle is ever regenerated. Original bundle backed up outside the repo (`C:\Users\Tavpa\AppData\Local\Temp\opencode\orbit-plugin-backup\plugin.js.orig`)
- OpenCode sessions cache plugin modules at startup — the currently open TUI session keeps the old broken `ws` path until OpenCode is restarted; new sessions get the fix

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

- 2026-11-18 — Class demo build complete. Frontend demo build fully delivered and verified end-to-end. 4 git commits on `main`. See `DEMO_BUILD_CHECKLIST.md` for full details.
  - P0: `sessionStorage` state+auth persistence (F5 survival), Reset Demo button, AuditSection flash fix.
  - P1: NL Intent / Incident Simulator Modal, Policy BLOCKED guardrail demo, `DEMO_SCRIPT.md`.
  - E2E: Python Playwright 9/9 checks passed; 6 screenshots in `docs/demo-screenshots/`; 106/106 unit tests; 0 lint errors; build clean.
- 2026-10-10 — opencode-chrome-devtools plugin patched (native WebSocket in `CDPClient`); browser tools validated end-to-end in real OpenCode host incl. mock-credential login E2E.

## Next AI Agent Task

**Option A (Class Demo Tomorrow):** No code changes needed. The frontend demo build is complete. Run the app with:
```powershell
npm --prefix frontend run dev
# Open http://localhost:5173 in browser
# Follow DEMO_SCRIPT.md scene-by-scene
```

**Option B (Post-Demo, Week 1 Continuation):** Set up the Python AI service.

**Scope:** scaffold `ai-service/` (Python + FastAPI + LangGraph) per `docs/TECH_STACK.md` and `docs/AGENT_SPECIFICATION.md`; implements diagnosis/recommendation contract (§16–§18 of `docs/API_AND_TOOLS.md`); no execution authority (AGENTS.md).

**Read first:**
1. `docs/DEVELOPMENT_ROADMAP.md` (Week 1 section)
2. `docs/AGENT_SPECIFICATION.md`
3. `docs/TECH_STACK.md`
