# Study Notes Suite — Implementation Plan

**Goal:** Produce a 12-book, viva-grade reference suite under `docs/study-notes/` that is grounded
100% in the actual ORBIT source tree, plus a viva question bank. No application source changes.

**Constraint:** Every factual claim must be traceable to a tracked file. Where the code contradicts
`STATUS.md` or the `docs/` specification set, the code wins and the discrepancy is recorded.

---

## Phase 0 — Inventory and reading (DONE)

- [x] `git ls-files` inventory (237 tracked files)
- [x] Backend: `application.yml`, `application-postgres.yml`, `pom.xml`, all controllers, services,
      auth, config, model, repository, DTOs, migrations `V1`/`V2`, tests
- [x] AI service: `main.py`, `config.py`, `llm.py`, `graph/state.py`, `graph/workflow.py`,
      `security/sanitizer.py`, `tests/`
- [x] Frontend: `App.tsx`, auth, api contract (`orbitApi.ts`, `httpApi.ts`, `types.ts`),
      mock API + seed data, pages, components, hooks, utils, config, tests, e2e scripts
- [x] Demo services: four `app.py` implementations and Dockerfiles
- [x] Infrastructure: Kind config, K8s manifests, RBAC, Prometheus, Grafana provisioning
- [x] Scripts: `start-orbit.ps1`, `stop-orbit.ps1`, `scripts/setup-kind.ps1`, `scripts/load_test.py`
- [x] Evaluation harness: `run_benchmark.py`, baselines A/B, system C, results JSON, report
- [x] CI: `.github/workflows/ci.yml`

## Phase 1 — Authoring

| # | Task | Output |
|---|---|---|
| 1.1 | System map: two-brain split, closed loop, ports, study order | `00_MASTER_ARCHITECTURE_AND_STUDY_MAP.md` |
| 1.2 | Every tracked file: responsibility, key symbols, edges | `01_MODULES_AND_EVERY_FILE_NOTES.md` |
| 1.3 | Tech stack table with exact versions + rejected alternatives | `02_TECH_STACK_AND_WHY_WE_CHOSE_IT.md` |
| 1.4 | Docker/Compose handbook | `03_TECH_DOCKER_AND_COMPOSE.md` |
| 1.5 | Kubernetes/Kind handbook | `04_TECH_KUBERNETES_AND_KIND.md` |
| 1.6 | Spring Boot/Security handbook | `05_TECH_SPRING_BOOT_AND_SECURITY.md` |
| 1.7 | FastAPI/LangGraph/Ollama handbook | `06_TECH_FASTAPI_LANGGRAPH_AND_OLLAMA.md` |
| 1.8 | React/TypeScript/Vite handbook | `07_TECH_REACT_TYPESCRIPT_AND_VITE.md` |
| 1.9 | PostgreSQL/Flyway handbook | `08_TECH_POSTGRESQL_AND_FLYWAY.md` |
| 1.10 | Prometheus/Grafana handbook | `09_TECH_PROMETHEUS_AND_GRAFANA.md` |
| 1.11 | ORBIT concepts + failure catalog | `10_ORBIT_CONCEPTS_AND_ERROR_CATALOG.md` |
| 1.12 | 45+ viva questions with code proofs | `11_VIVA_AND_TEACHER_QA_BANK.md` |

## Phase 2 — Verification

- [ ] All 12 files exist and are non-trivial
- [ ] Every `git ls-files` entry appears in Book 1 (cross-check script)
- [ ] No placeholder tokens (`TODO`, `TBD`, `FIXME`, bare `...`) left in the new books
- [ ] Markdown renders: balanced code fences, tables have header rows
- [ ] `git status` shows no modification under `backend/`, `frontend/src/`, `ai-service/`, `services/`

## Phase 3 — Commit

- [ ] `git add docs/study-notes docs/plans/2026-11-19-study-notes-suite.md`
- [ ] Commit message:
      `docs(study-notes): add complete codebase reference, standalone tech handbooks, error catalog, and viva Q&A bank`
- [ ] Update `STATUS.md` per `AGENTS.md` after the commit

## Findings to record honestly (code beats prose)

1. `application.yml` ships `flyway.enabled: false`, `ddl-auto: update`, and an H2 file DB by default;
   PostgreSQL + Flyway only activate under the `postgres` profile. `README.md` still describes
   `ddl-auto: validate`.
2. `application-postgres.yml` hardcodes a 58-char JWT secret even though the surrounding comment
   describes env-only injection.
3. `PolicyEngine` validates only the *lower* bound of `targetRevision` (line 88 is an explicit
   `TODO`); no upper bound exists. `STATUS.md` claims an upper bound.
4. `ActionController.executeAction` does not re-run policy and does not clamp scale parameters; it
   trusts the stored `policyStatus`.
5. `POST /actions/{id}/simulate-policy` lets any authenticated user flip a stored policy result.
6. `ApprovalController` falls back to the most recent approval when the requested ID is absent.
7. `ServiceController` and `IncidentController` fall back to `findAll()` when a project has no rows.
8. `IncidentController` stores diagnosis metadata without a `recommendation` key, so
   `extractAiRecommendation` normally performs a second AI call or falls back to category mapping.
9. `KubernetesClusterAdapter.collectEvents` filter is `relevant || Deployment || Pod`, which admits
   every Deployment/Pod event.
10. `GlobalExceptionHandler` returns `ex.getMessage()` in the 500 payload.
11. Demo services use `active > MAX_CONCURRENT_REQUESTS` (off-by-one) and `weather-service` lacks the
    `_ensure_healthy` OOM guard the other three have.
12. The LangGraph workflow is a linear 4-node chain — there are no conditional edges.
