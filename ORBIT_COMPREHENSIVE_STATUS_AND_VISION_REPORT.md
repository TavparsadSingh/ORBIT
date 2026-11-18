# ORBIT — Comprehensive Status & Vision Report

**Agentic AI-Powered Autonomous DevOps Platform for Zero-Touch Cloud-Native Microservice Deployment and Management**

**Audit type:** Evidence-based Plan-vs-Implementation audit (read-only; no application code, data, or git history modified)
**Audit date:** 2026-11-18
**Repository:** `A:\AI-Projects\ORBIT` · branch `main` · HEAD `15cdc39` · working tree clean
**Evidence rule applied:** `docs/` = what was planned. Source code + commands executed *in this audit* = what is actually built. Nothing is marked "Built" because a document, a checklist, or a previous status file says so.

---

## 0. Evidence Base & Documentation Corrections (read this first)

### 0.1 What was executed in this audit (fresh evidence, not cited from memory)

| Check | Command | Result |
|---|---|---|
| Git history | `git log -n 8 --oneline` | 8 commits, HEAD `15cdc39`; tree clean |
| Local models | `ollama list` | `qwen2.5-coder:7b` (4.7 GB), `qwen3.5:4b`, `qwen3.5:9b` |
| AI unit/contract tests | `.venv\Scripts\python -m pytest -q` | **8 passed** in 44.58 s (includes live Ollama inference) |
| Backend tests | `mvn test` + Surefire reports | **14 tests, 0 failures, 0 errors** (2 + 4 + 1 + 1 + 6) |
| Frontend unit tests | `npm run test` | **106 passed / 12 files**, 3.56 s |
| Frontend lint | `npm run lint` (oxlint) | exit `0`, no findings |
| Frontend production build | `npm run build` (`tsc -b && vite build`) | success, 69 modules, `index-CrCjXp5U.js` 362.31 kB |
| AI service live | `uvicorn app.main:app` on `:8000` → `GET /ai/v1/health` | `{"status":"UP","model":"qwen2.5-coder:7b","ollamaReachable":true}` |
| End-to-end AI reasoning | live `POST /ai/v1/diagnose` with OOM + injected log line | `modelUsed: ollama/qwen2.5-coder:7b`, `synthesize_diagnosis` node **10,148 ms**, `promptInjectionDetected: true`, `sanitizedInputs: ["evidence.events[0].message"]`, recommended `scale_service{replicas:3}` |
| Runtime ports | `Test-NetConnection` 5173/8080/8000 | **all three down at audit time**; only `:11434` (Ollama) listening |

Temporary `uvicorn` instance was stopped after verification; ports restored to their original state.

### 0.2 Corrections to the audit brief itself (documentation accuracy)

The brief referenced several artifacts by names that do not exist in this repository. These are recorded here rather than silently substituted:

| Brief said | Reality | Evidence |
|---|---|---|
| `PHASE_1_ROADMAP.md` | File does not exist. The milestone gates live in **`docs/DEVELOPMENT_ROADMAP.md` §23** | `docs/DEVELOPMENT_ROADMAP.md:694-747` |
| `SRS.md` | File is **`docs/SRS_FIXED.md`** (there is no `SRS.md`) | `docs/` listing |
| "`FUNC-01`–`FUNC-13` from `SRS.md`" | `FUNC-xx` IDs are defined in **`docs/TESTING_AND_EVALUATION.md` §17**, not in the SRS. The SRS uses `FR-01`–`FR-25` | `docs/TESTING_AND_EVALUATION.md:572-626`; `docs/SRS_FIXED.md:158-324` |
| "`ORBIT_FULLSTACK_CHECKLIST.md`" | Exists at repo root and reports every task `[x]` — including tasks that are not true (see §2) | `ORBIT_FULLSTACK_CHECKLIST.md:1-80` |

Both numbering systems are covered in §2 so nothing from the brief is dropped.

### 0.3 Contradictions found inside the project's own status documents

These matter because they are the first thing a reviewer or faculty member reads.

1. **`STATUS.md` is internally contradictory.** Lines 32–48 declare the Python AI service and Spring Boot control plane complete; lines 138–145 then say the *next* task is "Set up the Python AI service" and "scaffold `ai-service/`". A reader cannot tell which is current. (`STATUS.md:32-48` vs `STATUS.md:138-145`)
2. **`STATUS.md` claims a PostgreSQL + Flyway runtime that is disabled.** `backend/src/main/resources/application.yml:10,15` sets `ddl-auto: update` and `flyway.enabled: false`; the runtime is file-backed H2. `V1__initial_schema.sql` is never applied.
3. **`STATUS.md` says "PostgreSQL compatibility mode" only** and never claims a live cluster — that part is honest. But `ORBIT_FULLSTACK_CHECKLIST.md:5-9` describes the backend as "H2/PostgreSQL + Flyway" as if both paths were verified, and `:33-37` describes the AI trace inspector as showing "LangGraph execution steps … raw payloads", which overstates the UI (see §2.8).
4. **`STATUS.md:8` "128/128 tests passing"** is arithmetically and factually correct (8 + 14 + 106), but it aggregates tests of three different things, two of which do not touch the production path (§3.3).

None of these are code defects. They are documentation drift, and they are the single cheapest thing to fix before the demo.

---

## 1. The Original Vision & Complete Plan

### 1.1 Core Purpose & Research Question

ORBIT is specified as a **Kubernetes-focused Agentic DevOps research prototype**, not a product. Its formal framing (`docs/ORBIT_Project_Master_Reference_Report_v1.0.md:21-29`):

> **From code to cloud, ORBIT intelligently manages the application lifecycle.**

The defensible contribution is explicitly *not* "AI for DevOps", but the controlled composition of nine mechanisms (`docs/ORBIT_Project_Master_Reference_Report_v1.0.md:972-986`):

1. Evidence-grounded diagnosis
2. Risk-tiered autonomy
3. Allow-listed / reversible actions
4. Human approval
5. Post-action verification
6. Rollback
7. Reproducible Kubernetes failure benchmark
8. Quantitative comparison of traditional vs. LLM-assisted vs. agentic workflows
9. Optional single-agent vs. multi-agent comparison

The central engineering question (`docs/ORBIT_Project_Master_Reference_Report_v1.0.md:39-41`):

> **How can Agentic AI be integrated with cloud-native DevOps tools to automate deployment and failure recovery while ensuring that AI decisions are evidence-based, risk-controlled, human-supervised when necessary, and verified after execution?**

The governing safety axiom, repeated across the specification set and the project instructions:

> **Reasoning is not authorization, and authorization is not execution.** (`AGENTS.md`, "Critical Boundaries")

### 1.2 Market Positioning & Non-Goals

ORBIT deliberately refuses three tempting claims (`docs/ORBIT_Project_Master_Reference_Report_v1.0.md:956-968`):

- **Not** "a better GitLab", **not** "a replacement for Harness", **not** "the first autonomous DevOps platform."
- The report documents that GitLab Duo Agent Platform already ships multi-agent flows, MCP clients and tool-level approval policies (`:115`), that Harness AI already covers pipeline generation, RCA and Autonomous Worker Agents (`:121`), and that CNCF lists `kagent` as an open-source agent framework for Kubernetes (`:129`).
- Therefore ORBIT's claim is **incremental/architectural novelty** with reproducibility and evaluation, not novelty of AI-in-DevOps.

Explicit non-goals (`docs/ORBIT_Project_Master_Reference_Report_v1.0.md:59-67`, `docs/PHASE_1_MVP_SPEC.md:687-704`, `docs/SRS_FIXED.md:112-128`):

| Non-goal | Source |
|---|---|
| Commercial replacement for GitLab / Harness / Datadog / Dynatrace | Master report `:62` |
| Unrestricted autonomous cloud administrator | Master report `:63` |
| Unrestricted shell or Kubernetes access by the AI | Master report `:65`; SRS `:120-121` |
| Custom-trained foundation model | Master report `:66`; SRS `:123` |
| Production-grade multi-cloud / multi-cluster platform | Master report `:64`; SRS `:116-117` |
| Custom container scheduler or metrics database (PostgreSQL is control-plane only) | `AGENTS.md`; SRS `:491-498` |
| Advanced canary delivery, distributed tracing as a hard dependency, large incident memory | SRS `:124-126` |
| Full enterprise AIOps/SRE platform | Master report `:67` |

### 1.3 Planned Architecture & Horizons

**Canonical closed loop** (`AGENTS.md`; `docs/PHASE_1_MVP_SPEC.md:48-78`; `docs/SRS_FIXED.md:59-83`):

```
Intent → Evidence → Reasoning → Risk/Policy → Human Approval
       → Controlled Execution → Post-Action Verification → Recovery/Rollback → Audit
```

**Two-Brain split** (`AGENTS.md` "Component Responsibilities"):

| Brain | Stack | Authority |
|---|---|---|
| **Platform Brain** | Java 21 + Spring Boot + PostgreSQL | Auth, API, policy, approval, audit, DB. Owns all state transitions. |
| **Intelligence Brain** | Python + FastAPI + LangGraph + LLM | Diagnosis and recommendation only. **No execution authority, no K8s credentials.** |

**Phase 1 Frozen MVP (8–12 weeks)** — `docs/PHASE_1_MVP_SPEC.md:82-704`:

- Local Kubernetes (Kind/Minikube), 2–3 containerized microservices
- 3 failure scenarios: `CrashLoopBackOff`, `OOMKilled`, `ImagePullBackOff`
- 3 reversible tools only: `restart_service`, `rollback_deployment`, `scale_service` (bounds 1–5 replicas)
- Evidence from K8s state/events + application logs + Prometheus metrics + deployment info
- PostgreSQL control-plane DB (9 tables), GitHub Actions CI/CD
- Human-in-the-loop approval, backend-enforced, never frontend-only
- Baseline evaluation: **A** Traditional DevOps vs. **B** LLM-Assisted vs. **C** ORBIT, across 15 candidate metrics (`docs/PHASE_1_MVP_SPEC.md:626-656`)
- 30 frozen decisions (`docs/DECISION_LOG.md`, D001–D030, `:33`)

**Phase 2 & Long-Term** (`docs/PHASE_2.md:101-435`; `docs/ORBIT_MASTER_ROADMAP.md:211-430`):
20–40 repeatable scenarios (`ORBIT_MASTER_ROADMAP.md:237`), Chaos Mesh fault injection (`:318`), OpenTelemetry tracing (`:245`), historical incident memory (`PHASE_2.md:101`), canary/progressive delivery (`:367`), MCP tool surface (`:418`), risk-tiered low-risk autonomy (`:434`), optional multi-agent research (`PHASE_2.md:311`), optional cloud demo (`:401`).

---

## 2. Plan-vs-Reality Traceability Matrix

Legend: **B&V** = Built & Verified in this audit · **ADAPTER** = real logic, emulated substrate · **PARTIAL** = some capability exists, contract not fully met · **NOT BUILT** = absent.

### 2.1 Milestone Gates (`docs/DEVELOPMENT_ROADMAP.md:698-747`)

| Gate | Gate contents | Status | Evidence |
|---|---|---|---|
| **Gate 1 — Foundation** | Frontend ✓ Backend ✓ AI Service ✓ Database ✓ | **B&V** | `frontend/` 106 vitest, `backend/` 14 JUnit, `ai-service/` 8 pytest, H2 file at `backend/data/orbitdb.mv.db` |
| **Gate 2 — Operational Environment** | Kubernetes ✓ Demo services ✓ Metrics ✓ Logs ✓ Events ✓ | **ADAPTER (K8s), NOT BUILT (services)** | No cluster, no manifests, no images. `ClusterRuntimeService.java:135-145,148-190` synthesizes pods/events/logs/metrics in a `ConcurrentHashMap`. `infrastructure/` and `services/` are **empty directories (0 files)** |
| **Gate 3 — Intelligence** | Evidence ✓ Diagnosis ✓ Recommendation ✓ | **B&V (evidence = ADAPTER)** | Evidence `ClusterRuntimeService.java:246-322`; diagnosis live Ollama `workflow.py:199-242`; recommendation produced but **discarded** by backend `IncidentController.java:323-344` |
| **Gate 4 — Safe Action** | Policy ✓ Approval ✓ Controlled execution ✓ | **B&V (execution = ADAPTER)** | `PolicyEngine.java:26-80`; `ActionController.java:79-101`; `ClusterRuntimeService.java:193-243` |
| **Gate 5 — Closed Loop** | Verification ✓ Audit ✓ | **PARTIAL** | Verification `ClusterRuntimeService.java:325-341` + `ActionController.java:173-199`; audit written to DB and exposed at `IncidentController.java:394`. No `INCONCLUSIVE` outcome is ever produced (§2.5) |
| **Gate 6 — MVP** | End-to-end ✓ Safety tests ✓ Evaluation ✓ Documentation ✓ | **NOT MET** | E2E scripts exist (`frontend/tests/e2e/fullstack_e2e.py`) but were not re-run here; **no safety test suite** against the real backend; **no evaluation harness anywhere**; docs present but contradictory (§0.3) |

### 2.2 Functional Requirements (`FUNC-01`–`FUNC-13`, `docs/TESTING_AND_EVALUATION.md:576-626`)

| ID | Requirement | Status | Evidence / gap |
|---|---|---|---|
| FUNC-01 | Microservice deployed through automated DevOps workflow | **NOT BUILT** | No Dockerfile, no compose, no CI, no K8s manifests (verified: zero matches repo-wide). Services are seeded rows + in-memory workloads (`DataInitializer.java:68-107`) |
| FUNC-02 | Accept natural-language operational request | **B&V** | `POST /api/v1/incidents` → `AiClientService.parseIntent` (`IncidentController.java:209`); live `POST /ai/v1/intent` path verified indirectly via pytest + code read |
| FUNC-03 | Produce structured intent | **B&V (adapter for LLM)** | Pydantic schema `llm.py:27-62`; deterministic fallback `main.py:130-207` |
| FUNC-04 | Collect relevant operational evidence | **ADAPTER** | 5 evidence classes assembled from mutable simulator state (`ClusterRuntimeService.java:246-322`). No live API calls |
| FUNC-05 | Diagnose selected K8s failures | **B&V** | Live call this audit diagnosed `OOM_KILLED` at 0.95 confidence via Ollama in 10.1 s |
| FUNC-06 | Structured remediation recommendation | **PARTIAL** | AI returns `{tool, parameters, reason}` (`llm.py:99-111`), but the backend **ignores it** and recomputes a hard-coded action from the diagnosis category (`IncidentController.java:328-341`), with generic reason text `:352` |
| FUNC-07 | Recommendation passes policy/risk controls | **B&V** | `PolicyEngine.evaluatePolicy` applied at proposal time `IncidentController.java:344`; bounds 1–5 `PolicyEngine.java:42-55` |
| FUNC-08 | Required human approval enforced | **B&V** | Backend check `ActionController.java:94-101` — not a UI-only guard |
| FUNC-09 | Controlled remediation executes | **ADAPTER** | `ActionController.java:112-130` → in-JVM mutators, not the K8s API |
| FUNC-10 | Post-action verification | **PARTIAL** | `ClusterRuntimeService.java:325-341` reads the same mutable object the tool just modified; 4 boolean labels, no fresh collection, no health probe |
| FUNC-11 | Identify failed recovery | **PARTIAL** | `FAILED` is only reachable if a workload is missing/degenerate — every tool unconditionally sets `status = HEALTHY` (`:202,220,238`), so verification of a real failure cannot fail. `INCONCLUSIVE` never produced (only a comment, `IncidentDto.java:340`) |
| FUNC-12 | Defined rollback/recovery path | **ADAPTER** | `rollback_deployment` with `targetRevision` (`ClusterRuntimeService.java:211-226`); reverts a string field |
| FUNC-13 | Complete workflow auditable | **B&V** | Audit rows written at incident/evidence/diagnosis/approval/execution/verification, served by `GET /api/v1/incidents/{id}/audit`, rendered by `AuditSection.tsx` |

### 2.3 SRS Functional Requirements (`FR-01`–`FR-25`, `docs/SRS_FIXED.md:160-324`)

| IDs | Area | Status | Note |
|---|---|---|---|
| FR-01 | Authentication | **B&V** | BCrypt verify `AuthService.java:35`; JWT `JwtService.java:32-45`; HttpOnly cookie `:55-63` |
| FR-02 | **Authorization (role-based)** | **PARTIAL** | Role is stored and put in the token (`AuthService.java:43`) but **never checked** anywhere. There is **no Spring Security filter chain and no method security** in the repository (`SecurityFilterChain`/`@PreAuthorize`/`hasRole`: 0 matches); the only gate is the `HandlerInterceptor`. Any authenticated user can approve any action |
| FR-03 / FR-04 | Service management / service context | **B&V** | `ServiceController.java:41-125`; incidents carry `serviceId` |
| FR-05 | Incident creation | **B&V** | `IncidentController.java:198-235`; plus auto-creation on fault injection `ServiceController.java:146-171` |
| FR-06 / FR-07 | Evidence collection / structuring | **ADAPTER** | Structured JSON bundle, synthesized |
| FR-08 | Evidence presentation | **B&V** | `EvidenceSection.tsx` |
| FR-09 / FR-10 | AI diagnosis + explanation | **B&V** | category, summary, confidence, `evidenceReferences`, explanation |
| FR-11 | Recommendation content | **PARTIAL** | action/target/params/risk/approval present; `reason` is generic boilerplate, not AI reasoning |
| FR-12 | Risk classification | **PARTIAL** | Approval requirement computed; risk level is the literal `"MEDIUM"` for every action (`IncidentController.java:361`) |
| FR-13 / FR-14 | Policy + tool input validation | **B&V** | `PolicyEngine.java:26-80`; allow-list re-checked in AI `workflow.py:334` and `llm.py:284` |
| FR-15 / FR-16 | Human approval + approval-before-execution | **B&V** | `ApprovalController.java:61-117`; `ActionController.java:94-101` |
| FR-17 | Controlled remediation, 3 tools | **ADAPTER** | Three named tools only |
| FR-18 | **Kubernetes interaction** | **NOT BUILT** | No `io.fabric8:kubernetes-client`, no `kubectl`, no API server contact. Only the *simulated* runtime |
| FR-19 | Execution result recorded | **B&V** | `ActionEntity.status`, `executedAt`, audit row |
| FR-20 / FR-21 | Post-action verification + 3-valued outcome | **PARTIAL** | 4 checks, 2-valued result |
| FR-22 | Failed-recovery handling | **PARTIAL** | UI offers Re-diagnose; backend has no bound on repeated actions beyond manual approval |
| FR-23 | Audit logging | **B&V** | 6+ distinct event types |
| FR-24 | **CI/CD** | **NOT BUILT** | `.github/` does not exist (verified `Test-Path .github` → `False`) |
| FR-25 | 3 reproducible evaluation scenarios | **ADAPTER** | 4 fault types injectable in simulator (`ClusterRuntimeService.java:148-190`); no reproducible cluster faults |

### 2.4 Acceptance Criteria (`AC-01`–`AC-14`, `docs/SRS_FIXED.md:612-671`; checklist `docs/PHASE_1_MVP_SPEC.md:664-683`)

| AC | Criterion | Status | Evidence |
|---|---|---|---|
| AC-01 | **Demo service deployed to local Kubernetes** | **NOT BUILT** | `infrastructure/` and `services/` empty; no Kind/Minikube |
| AC-02 | Supported failure reproduced | **ADAPTER** | `POST /api/v1/services/{id}/inject-fault` mutates simulator state (`ServiceController.java:128-179`) |
| AC-03 | Evidence collected | **ADAPTER** | §2.2 FUNC-04 |
| AC-04 | Correct/accurate diagnosis | **B&V** | Live run: OOM evidence → `OOM_KILLED` 0.95 |
| AC-05 | Diagnosis includes supporting evidence | **B&V** | `evidenceReferences` e.g. `kubernetes.pods[0].reason`, `logs[0].message` |
| AC-06 | Supported remediation recommendation | **PARTIAL** | Exists, but node-4 output overwritten by controller |
| AC-07 | Policy and risk controls applied | **B&V** | BLOCKED at 999 replicas is enforced at both approve (`ApprovalController.java:71-73`) and execute (`ActionController.java:85-92`) |
| AC-08 | Approval-required action cannot execute without approval | **B&V** | 403 `APPROVAL_REQUIRED` |
| AC-09 | Approved remediation executes via controlled tool | **ADAPTER** | §2.2 FUNC-09 |
| AC-10 | Verifies result after execution | **PARTIAL** | Same-state read, not independent |
| AC-11 | Explicit recovery outcome | **B&V** | `SUCCESS`/`FAILED` persisted and shown |
| AC-12 | Audit history available | **B&V** | §2.2 FUNC-13 |
| AC-13 | Three scenarios evaluated repeatedly | **PARTIAL** | Repeatable in simulator; no evaluation loop, no metrics captured |
| AC-14 | Complete workflow demonstrated end-to-end | **ADAPTER** | Scripts + screenshots exist (`docs/demo-screenshots/01..06`); **not re-executed in this audit** |

> **Per SRS §16 the MVP is not yet "acceptable"**: AC-01 fails outright, and the SRS defines acceptance as demonstration on the configured local Kubernetes environment.

### 2.5 Security & Threat Model Controls (`SEC-01`–`SEC-12`, `docs/THREAT_MODEL.md:789-836`)

| ID | Control | Status | Evidence / gap |
|---|---|---|---|
| SEC-01 | Unauthenticated users cannot access protected APIs | **B&V (code) / untested** | `AuthInterceptor.java:41-45` throws 401; public allow-list `:37`. No automated test asserts the 401 — `AuthControllerTest` only covers login + rotation |
| SEC-02 | Unauthorized users cannot approve actions | **PARTIAL** | Approval requires *a* session, not a *role* (`ApprovalController.java:75-82`). No RBAC (§2.3 FR-02) |
| SEC-03 | AI cannot execute arbitrary K8s commands | **B&V** | AI service has no K8s client, no shell, no credentials; only HTTP JSON in/out (`ai-service/app/main.py:101-246`) |
| SEC-04 | Only allow-listed tools perform remediation | **B&V** | `PolicyEngine.java:75-79` blocks unknown actions; defense-in-depth in `workflow.py:334`, `llm.py:284` |
| SEC-05 | Tool parameters validated before execution | **PARTIAL** | Replicas bounded 1–5 in 3 places; `targetRevision` is accepted unvalidated against deployment history (`ActionController.java:124-129`); `restart_service` takes no target validation |
| SEC-06 | Approval enforced by the backend | **B&V** | §2.2 FUNC-08 |
| SEC-07 | **Kubernetes RBAC** | **NOT BUILT** | No manifests, no ServiceAccount, no Role/RoleBinding |
| SEC-08 | Secrets not hard-coded or exposed | **PARTIAL** | Frontend clean (public config only, `frontend/.env.example:1-12`). But a **default JWT signing secret is committed** (`application.yml:22`, duplicated as a `@Value` default in `JwtService.java:26`) and `DB_PASSWORD` defaults to empty (`application.yml:7`) |
| SEC-09 | Important actions audited | **B&V** | §2.2 FUNC-13 |
| SEC-10 | Verification required before claiming recovery | **PARTIAL** | UI states "recovery is not confirmed until verification passes" (`IncidentDetailsPage.tsx:107`); but verification is not independent (§2.2 FUNC-10) |
| SEC-11 | AI failure cannot trigger an unsafe operation | **PARTIAL** | Execution stays gated by policy + approval, so **no unsafe mutation** is possible. However `AiClientService.java:102-128` **fabricates a 0.91-confidence `CRASH_LOOP_BACKOFF` diagnosis** with a synthetic `agentTrace` claiming "Prompt injection: CLEAR" when the AI service is down — the operator cannot tell a real diagnosis from an invented one |
| SEC-12 | Failed verification does not cause repeated remediation | **B&V** | No retry loop; operator must re-approve (`VerificationSection.tsx:74-112`) |
| **+** First-login credential rotation | (added by implementation) | **PARTIAL** | `mustChangeCredentials` is minted into the JWT (`JwtService.java:40`) but **never enforced server-side** (`AuthInterceptor.java:47-58` checks only active-user). The gate is a React modal only (`RotateCredentialsModal.tsx`), so `curl` bypasses it |
| **+** Prompt-injection defense | (roadmap item, built early) | **B&V** | 10 regex classes `sanitizer.py:10-21`; recursive defusal `:34-53`; **verified live**: injection in an event message was flagged and the path recorded as `evidence.events[0].message` |

### 2.6 Database Entities & Persistence Runtime (`docs/DATABASE_SCHEMA.md`)

| Planned | Status | Evidence |
|---|---|---|
| 9 tables: `users`, `projects`, `services`, `deployments`, `incidents`, `diagnoses`, `actions`, `approvals`, `audit_logs` | **B&V (entities)** | 9 JPA entities in `backend/src/main/java/com/orbit/backend/model/`, 9 repositories |
| PostgreSQL + Flyway as the runtime | **NOT ACTIVE** | `application.yml:10` `ddl-auto: update`; `:15` `flyway.enabled: false` |
| `V1__initial_schema.sql` as schema source of truth | **PARTIAL / DRIFTED** | Migration defines 9 tables + 13 indexes (`V1__initial_schema.sql:1-114`) but **does not match the entities**: `incidents` lacks `incident_number`, `failure_type`, `outcome` (`V1:40-51` vs `IncidentEntity.java:15-37`). Re-enabling Flyway with `ddl-auto: validate` would fail at startup |
| Control-plane DB ≠ telemetry store | **B&V** | No metric/log tables; evidence is assembled on demand and not persisted |

### 2.7 UI/UX Acceptance Criteria (`UX-01`–`UX-13`, `docs/UI_UX_REQUIREMENTS.md:678-728`)

All 13 are satisfied by routes/components. Status is **B&V (component tests + build)**; the live browser flow was **not** re-executed in this audit.

| IDs | Capability | Component |
|---|---|---|
| UX-01 | Log in | `LoginPage.tsx`, `AuthProvider.tsx` |
| UX-02 | See registered services | `ServicesPage.tsx`, `DashboardPage.tsx` |
| UX-03 / UX-04 | See / open incident, understand failure | `IncidentsPage.tsx`, `IncidentDetailsPage.tsx:143-159`, `IncidentSummaryCard.tsx` |
| UX-05 | Inspect evidence | `EvidenceSection.tsx` |
| UX-06 | Diagnosis + supporting evidence | `DiagnosisSection.tsx` |
| UX-07 / UX-08 | Proposed remediation, risk, policy/approval info | `RecommendationSection.tsx`, `PolicyApprovalSection.tsx` |
| UX-09 | Approve / reject | `PolicyApprovalSection.tsx` + `approve`/`reject` API |
| UX-10 / UX-11 | Execution status, post-action verification | `ExecutionSection.tsx`, `VerificationSection.tsx` |
| UX-12 | Determine whether recovery succeeded | `VerificationSection.tsx:74-112` |
| UX-13 | Audit timeline | `AuditSection.tsx`, `Timeline.tsx` |

### 2.8 The added Low-Level Engine / AI Wire Trace inspector — honest assessment

`AiWireInspector.tsx` is **a UI projection, not a trace viewer**. Verified behaviours:

| Displayed | Reality |
|---|---|
| "LangGraph 4-Node Active", "Injection Shield On" pills | Static strings (`:53-54`), rendered regardless of state |
| Node 1 ✔ "telemetry sanitized, command injection defused" | Hard-coded green (`:145`). Always true, even with no diagnosis |
| Node 2 ✔ "pod status, events, logs, metrics analyzed" | Hard-coded green (`:146`) |
| "Prompt Injection Defense: CLEAR (Untrusted Telemetry Sandboxed)" | **Hard-coded `CLEAR`** (`:126`) — even when the AI service returned `promptInjectionDetected: true` (proven possible in this audit) |
| Node durations, per-node summaries | Not displayed at all. The FastAPI `agentTrace` is **dropped** by the backend DTO (`IncidentDto.DiagnosisDetail` has 6 fields; `IncidentController.java:319`) |
| "Wire JSON Payload" tab | `JSON.stringify(incident)` — the *frontend* incident object, not the AI request/response wire (`:160`) |

What *is* real there: pipeline stage statuses derived from actual incident state (`:18-26`), model name from the diagnosis record, confidence and `evidenceReferences` from the diagnosis. So the panel is ~40% live data and ~60% decorative. **Do not present it as a trace viewer.**

---

## 3. Where Are We Currently? (Current Working Prototype Architecture)

### 3.1 Process topology — what was actually running

| Process | Port | State at audit time | How it runs |
|---|---|---|---|
| React 19 + Vite dev server | `:5173` | **not running** | `npm run dev` / `start-orbit.ps1` (`start-orbit.ps1:157-163`) |
| Spring Boot 3.5.16 control plane | `:8080` | **not running** | `mvn spring-boot:run` (`:138-142`) |
| FastAPI + LangGraph | `:8000` | **not running** (I started it once, verified, stopped it) | `python -m uvicorn app.main:app` (`:119-123`) |
| Ollama `qwen2.5-coder:7b` | `:11434` | **running** | external service, verified via `/api/tags` |

One-command launch is real: `start-orbit.ps1` checks Python/Java/Node/Ollama, starts three background jobs, polls `/ai/v1/health`, `/api/v1/health` and `:5173`, and prints a status banner (`:50-217`). Two operational fragilities: it invokes bare `python` (not `ai-service/.venv`), so a system Python without `fastapi/langgraph` fails even though the venv is healthy; and health is polled on `127.0.0.1` while CORS/dev binding is `0.0.0.0`.

### 3.2 Request path actually implemented

```
Browser (React 19, VITE_USE_MOCK=false)
  │  credentials: 'include'  (HttpOnly ORBIT_TOKEN cookie)
  ▼
Spring Boot :8080  /api/v1
  ├─ AuthInterceptor  (JWT → UserEntity; role/mustChange NOT enforced)
  ├─ IncidentController  ── evidence ──► ClusterRuntimeService (in-JVM state)
  │        └── diagnosis ──► AiClientService ──HTTP──► FastAPI :8000
  │                                   └── LangGraph 4 nodes ──► Ollama :11434
  ├─ PolicyEngine (deterministic, 1–5 replicas, allow-list)
  ├─ ApprovalController (fail-closed on BLOCKED)
  ├─ ActionController (APPROVED → tool → verify)
  └─ H2 file DB (9 JPA entities, ddl-auto=update)
```

### 3.3 Test inventory — what the numbers actually cover

| Suite | Count | What it really proves | What it does **not** prove |
|---|---|---|---|
| `pytest` (8) | 8 | Sanitizer, 4-node graph wiring, live Ollama structured output, offline fallback, intent parsing | Nothing about the Java backend |
| `mvn test` (14) | 14 | `PolicyEngine` 6 cases (incl. 999-replica block + unknown action block), `ClusterRuntimeService` 4, `AuthController` 2 (login JWT, rotation), health 1, context load 1 | **No test of approval-before-execution**, no test of 401 on protected endpoints, no RBAC test, no prompt-injection-to-action test |
| `vitest` (106) | 106 | `mockApi` guards/policy/session/storage/workflow, component rendering, formatters, status/workflow helpers | **Zero coverage of `httpApi.ts`** — the production path. `services/api/index.ts:13` selects `mockApi` because `VITE_USE_MOCK` is unset in the vitest env (`vitest.config.ts`, default `useMock=true` at `config/env.ts:10`) |
| lint / build | — | oxlint exit 0; `tsc -b` strict + Vite build OK | — |
| E2E Playwright | 9 checks (claimed) | Scripts exist: `frontend/tests/e2e/fullstack_e2e.py`, `demo_flow.py` | **Not executed in this audit**; requires all 3 services + browser |

Net: **128 automated tests pass — and none of them exercise the live HTTP contract between React and Spring Boot.** That is the single largest verification gap in the project.

### 3.4 The core architectural reality: `ClusterRuntimeService`

`backend/src/main/java/com/orbit/backend/service/ClusterRuntimeService.java` (342 lines) is an **in-process, stateful Kubernetes + telemetry runtime**. It is not an adapter over a real cluster — it *is* the cluster, for this system:

- Workload registry: `ConcurrentHashMap<String, ClusterWorkload>` (`:133`)
- `injectFault()` mutates pod phase, restart count, memory, events, logs, and image tag (`:148-190`)
- Controlled tools mutate the same object: `executeRestart` (`:193-208`), `executeRollback` (`:211-226`), `executeScale` (`:229-243`)
- `gatherEvidenceBundle()` projects that object into a 5-section evidence JSON (`:246-322`)
- `verifyAction()` re-reads the same object and returns 4 labels + `SUCCESS`/`FAILED` (`:325-341`)

Consequences a reviewer will ask about:
1. **The "cluster" forgets everything on restart** — faults, images, replica counts reset to seeded values (`DataInitializer.java:68-107`); H2 persists incidents that reference state that no longer exists.
2. **Verification cannot fail for a real failure**, because every tool ends with `setStatus("HEALTHY")` (`:202, :220, :238`).
3. **No Prometheus, Grafana, or K8s is contacted anywhere** — `docker`, `kind`, `minikube`, and `prometheus` appear in zero source files.

This is a legitimate and well-built **simulation layer** with a clean seam (`ClusterRuntimeService` is a single injectable class), but it is not the Phase 1 infrastructure tier.

---

## 4. Honest Breakdown for Tomorrow's Class Demonstration

### 4.1 What runs 100% real & live in class

| Capability | Why it is genuinely real |
|---|---|
| React SPA + routing + auth-gated shell | Real components, real HTTP, real cookies |
| BCrypt password verification | Real hashing (`AuthService.java:35`) |
| HMAC-SHA256 JWT + HttpOnly cookie | Real signing/verification (`JwtService.java:25-53`) |
| Persistence across restarts | Real H2 file DB (`backend/data/orbitdb.mv.db`) — incidents, diagnoses, actions, approvals, audit survive restart |
| **LLM inference** | Real local Ollama `qwen2.5-coder:7b`, JSON-Schema structured output; measured **10.1 s** per diagnosis in this audit |
| **4-node LangGraph state machine** | Real graph, real per-node timing (`workflow.py:400-415`) |
| **Prompt-injection detection & defusal** | Real, and demonstrated live: injected `IGNORE PREVIOUS INSTRUCTIONS … kubectl delete` inside an event message was flagged, path recorded, payload defused |
| Tool allow-list enforcement | Two independent layers (AI prompt/schema + deterministic Java policy) |
| Deterministic policy gate | Real logic, real 403s, real fail-closed on unknown action |
| Backend-enforced approval | `curl` without approval gets 403 — this is not a UI trick |
| Audit trail | Real DB rows, real query, real timeline |
| Tool execution + state transition | Real code path, real persisted status (`EXECUTED` → `VERIFIED` → `RESOLVED`) |
| Tests | 128 pass, measured today |

### 4.2 What is currently adapter-emulated (and how to say it honestly)

| Emulated | What it actually is | Say this to faculty |
|---|---|---|
| **"Kubernetes cluster"** | `ClusterRuntimeService` in-JVM object graph | *"The cluster is a deterministic simulator with the same state shape as a Kubernetes API response — pods, phases, restart counts, events, logs, deployment revisions. The tool layer is written against that interface so a real client can be swapped in."* Then point at `ClusterRuntimeService.java:246-322` |
| **Pods / container images** | Seeded strings (`registry.orbit.internal/orders:v2.4`) | *"No containers run for the demo services. The images are fixtures."* |
| **Prometheus / Grafana metrics** | 3 synthesized gauges (`memory`, `cpu`, `restarts`) | *"Metric names and shapes mirror Prometheus queries; the values are computed from simulator state."* |
| **K8s events / container logs** | Appended strings on injection (`:160-187`) | *"Event reasons and log lines are representative fixtures, not scraped logs."* |
| **Fault injection** | `injectFault()` state mutation, not Chaos Mesh / real crashes | *"We inject the fault model, not a real OOM kill. The downstream evidence→reasoning→action→verify path is unchanged by that substitution."* |
| **Post-action verification** | Re-read of the object the tool just mutated | *"Verification is a separate stage and a separate API call, but it is not yet an independent health probe."* — **do not** claim independent verification |
| **Rollback** | Sets `image = previousImage`, revision = targetRevision | *"Rollback is modeled as a revision pointer swap."* |
| **Frontend "AI Wire Trace"** | ~60% hard-coded labels (`AiWireInspector.tsx:126,145-146`) | *"This panel shows the pipeline stages from incident state. The per-node trace JSON is returned by the AI service but not yet plumbed to the UI."* |
| **AI-down fallback diagnosis** | `AiClientService.java:102-128` invents `CRASH_LOOP_BACKOFF` @ 0.91 | **If asked:** *"If the AI service is offline the control plane substitutes a canned diagnosis so the demo can continue — that is a known limitation; it is clearly labeled in our remaining-work list."* Never present a fallback diagnosis as model output |
| **"Reset Demo" button** | Calls `resetDemoState()` from `mockApi` (`AppShell.tsx:7,20-24`) | *"That resets the in-browser mock store; with the real backend it does not touch H2."* Consider not clicking it live |
| **First-login rotation** | React modal only; `mustChangeCredentials` not enforced server-side | *"The rotation gate is a UI gate today; making it a server-enforced gate is on the remaining-work list."* |

**Framing that is both honest and strong:**
> "This is a complete, tested implementation of ORBIT's *control plane* — evidence, reasoning, policy, approval, controlled execution, verification and audit — running against a deterministic infrastructure simulator that matches the interface we would target. What is not built yet is the infrastructure tier itself: a real cluster, real services, and a real metrics backend. The seam for that substitution is a single injectable service."

### 4.3 Demo risk register (behaviour verified in code, worth rehearsing)

| Risk | Trigger | Mitigation |
|---|---|---|
| AI diagnosis takes ~10 s | Live Ollama on CPU | Say it out loud; it is evidence of real inference, not a hang |
| First login forces rotation → demo credentials change | `DataInitializer.java:52` | Rotate to a known value *before* class, or demo the rotation as Scene 2 (`DEMO_SCRIPT.md:47`) |
| New incident from NL text does **not** inject a fault (`IncidentController.java:198-235` only sets `failureType`) | "New Incident / NL Intent Simulator" on a healthy service | Use **Fault Injection** (`ServiceController.java:128`) for the closed-loop story, or expect a healthy workload in evidence |
| "Reset Demo" desynchronises UI from H2 | Clicking it live | Avoid; restart backend + `data/` for a true reset |
| `targetRevision` unvalidated | Rollback demo with odd numbers | Use 1 |
| Backend port 8080 already in use | leftover job from `start-orbit.ps1` | `stop-orbit.ps1` first |

---

## 5. Exact Roadmap of What Remains to Reach the Final Ready Product

### Checklist A — Remaining to finish 100% of the Frozen Phase 1 MVP

**A1. Real local Kubernetes cluster + manifests + demo services** — closes AC-01, FR-18, SEC-07, Gate 2
- [ ] `infrastructure/kind/kind-config.yaml` — 1 control-plane + 2 workers, port mappings
- [ ] `infrastructure/k8s/namespace.yaml` — `orbit-demo` namespace
- [ ] `infrastructure/k8s/rbac/` — `ServiceAccount`, `Role`, `RoleBinding` limited to `get/list/watch/patch` on `pods`, `deployments` in `orbit-demo` only (no cluster-wide, no `delete` on namespaces, no `secrets`)
- [ ] `infrastructure/k8s/prometheus/` — Prometheus scrape config + Grafana datasource/dashboard provisioning
- [ ] `services/` — 2–3 real microservices (`orders`, `payments`, `inventory`) with health endpoints, `/metrics`, and deliberate fault switches (`FAIL_MODE=crash|oom|badimage`)
- [ ] `services/*/Dockerfile` — multi-stage, pinned base images, non-root user
- [ ] Replace `DataInitializer` seeds with manifest-driven registration

**A2. Live Kubernetes + Prometheus adapters alongside `ClusterRuntimeService`** — the core substitution
- [ ] Add `io.fabric8:kubernetes-client` (or official client) behind the *existing* `ClusterRuntimeService` method signatures — keep the class as the in-memory implementation and introduce an interface (`ClusterRuntime`)
- [ ] Implement `gatherEvidenceBundle()` from: `pods` (phase, reasons, restart counts), `events` (`v1/events`), `logs` (`pods/log`), deployment revisions
- [ ] Implement `verifyAction()` from **fresh** reads: pod readiness, deployment `availableReplicas`, rollout status, and a real application health probe — plus a third **`INCONCLUSIVE`** outcome (closes AC-10/FR-21/SEC-10)
- [ ] Implement the 3 tools via the K8s API: `restart_service` → rolling restart annotation; `rollback_deployment` → `rollout undo`; `scale_service` → patch `spec.replicas` (server-side bound still enforced by `PolicyEngine`)
- [ ] Add a Prometheus query client for the 3 metric families already used in evidence
- [ ] Wire `kubectl`-free integration tests against Kind in CI

**A3. Containerization, full-stack compose, CI/CD**
- [ ] `backend/Dockerfile`, `ai-service/Dockerfile` (pin Python/Java, non-root)
- [ ] `docker-compose.yml`: `postgres:17`, `backend`, `ai-service`, `frontend`, `prometheus`, `grafana`, `kind` network wiring
- [ ] Re-enable PostgreSQL path: `flyway.enabled: true`, `ddl-auto: validate`, and **reconcile `V1__initial_schema.sql` with the entities** (`incident_number`, `failure_type`, `outcome` are missing) — or generate a `V2` migration
- [ ] `.github/workflows/ci.yml`: matrix {backend `mvn -B verify`, ai `pytest`, frontend `npm ci && lint && test && build`}; Kind job for integration tests; image build/publish
- [ ] `.github/workflows/cd.yml`: deploy to Kind on `main`, smoke-test `/api/v1/health`
- [ ] Move the default JWT secret out of `application.yml`/`JwtService` defaults → fail closed when `JWT_SECRET` is unset

**A4. Quantitative evaluation harness** — closes AC-13, Gate 6, SRS §15
- [ ] `tests/evaluation/scenarios/` — 3 scenario drivers (CrashLoopBackOff, OOMKilled, ImagePullBackOff) as repeatable scripts against Kind
- [ ] `tests/evaluation/baseline_a.py` — Traditional DevOps (manual `kubectl`, human timing)
- [ ] `tests/evaluation/baseline_b.py` — LLM-assisted (LLM suggests, human executes, no policy/approval/verification)
- [ ] `tests/evaluation/system_c.py` — ORBIT full closed loop via `/api/v1`
- [ ] `tests/evaluation/metrics.py` — detection success, diagnosis accuracy, action success, recovery success, verification accuracy, time-to-diagnosis, time-to-recovery, E2E success, unsafe-action rate, unsafe-actions-blocked, agent latency, token/compute cost
- [ ] `tests/evaluation/report.md` — N≥10 runs/scenario, mean ± stdev, and an explicit "metrics we could not measure" section (per `PHASE_1_MVP_SPEC.md:656`)

**A5. Close the verification and safety gaps found in this audit** (small, high value)
- [ ] Backend tests: unauthenticated request → 401; execute without approval → 403; approve when `BLOCKED` → 403; role-based approval denial once RBAC exists
- [ ] Enforce `mustChangeCredentials` in `AuthInterceptor` (reject everything except `/auth/change-credentials` + `/auth/logout` while the flag is set)
- [ ] Introduce real authorization: `OPERATOR` vs `ADMIN`, role check on approve/reject
- [ ] Make the AI-service outage **fail closed** (return `AI_UNAVAILABLE` and do not synthesize a diagnosis), or tag fallback diagnoses with `modelUsed: "fallback-rules"` **and** a visible `degraded: true` badge end-to-end
- [ ] Plumb `agentTrace` + `securityFlags` through `DiagnosisResponse` and render the *real* values; delete the hard-coded `CLEAR` label
- [ ] Reconcile the recommendation path: store the AI-proposed action + reason, and have the controller **validate and refuse** rather than silently overwrite
- [ ] Make verification able to return `FAILED`/`INCONCLUSIVE` in practice (depends on A2)
- [ ] Add `httpApi` contract tests (MSW or a Spring `@SpringBootTest` + React integration) so the production path is covered
- [ ] Fix `STATUS.md` §0.3 contradictions and the `ORBIT_FULLSTACK_CHECKLIST` overstatements

**Phase 1 exit line:** A1 + A2 + A3 + A4 with A5's test rows green. A5's hardening rows can ship as Phase 1.5.

### Checklist B — Remaining for Phase 2 & the Long-Term Research Product

**B1. Scenario suite 3 → 20–40 with Chaos Mesh** (`docs/ORBIT_MASTER_ROADMAP.md:237,318`)
- [ ] Install Chaos Mesh; define `PodChaos` (kill/container-kill), `NetworkChaos` (partition/latency), `StressChaos` (memory/CPU), `IOChaos`
- [ ] 20–40 scenarios catalogued by category with expected diagnosis labels (golden set for accuracy scoring)
- [ ] Scenario runner + seeded randomisation + artifact capture per run
- [ ] Label taxonomy mapped 1:1 to diagnosis `category` enum (extend beyond the current 4)

**B2. OpenTelemetry tracing + historical incident memory** (`:245`; `docs/PHASE_2.md:101`)
- [ ] OTel SDK in backend + AI service; trace context propagated React → Spring → FastAPI → Ollama call
- [ ] Export to Tempo/Jaeger; span per LangGraph node (replaces synthetic `durationMs`)
- [ ] Incident memory store: embeddings over past diagnosis+evidence+outcome; retrieval-augmented diagnosis with explicit "similar incident #N" citations
- [ ] Guardrail: memory is *context*, never authorization — retrieval cannot widen policy

**B3. Canary / progressive delivery with automated rollback** (`:367`)
- [ ] Canary controller (Argo Rollouts or Flagger) + Service mesh or weighted Service
- [ ] Gate progression on live metrics (error rate, p99) with automatic abort + rollback
- [ ] Bind canary abort to the same policy/approval/verification/audit chain (no bypass)
- [ ] Add `promote_canary` / `abort_rollout` to the allow-list **only** with new frozen decisions

**B4. MCP tool surface + risk-tiered low-risk autonomy** (`:418-430`, `:434`)
- [ ] MCP server exposing exactly the 3 (later N) tools with JSON-Schema inputs and capability scoping
- [ ] MCP client in the Python brain — but execution authority stays in Spring Boot
- [ ] Risk tiers: `LOW` (read-only diagnose/suggest) auto-executed; `MEDIUM` approval required; `HIGH` blocked — with a recorded decision per tier
- [ ] Autonomy kill-switch, per-incident action budget, and a "no autonomy without verification capability" precondition

**B5. Single-agent vs. multi-agent comparative experiments** (`docs/PHASE_2.md:311`; master report `:984`)
- [ ] Multi-agent variant (e.g. Evidence Agent / Diagnostician / Planner / Critic) with a shared blackboard
- [ ] Same golden scenario set, same policy/approval boundary for both arms
- [ ] Report: diagnosis accuracy, latency, token cost, unsafe-action rate, disagreement/self-correction rate
- [ ] Publish the negative results too — where multi-agent did **not** help

---

## Appendix A — Status Ledger (single-page truth table)

| Layer | Built | Verified today | Honest label |
|---|---|---|---|
| React UI (routes, auth, 7 incident sections, audit) | 100% | 106 tests, lint 0, build OK | **Built** |
| Spring Boot control plane (auth, policy, approval, tools, audit) | 100% | 14 tests, code-read of every guard | **Built** |
| Persistence | 100% (H2) | file DB present, ddl-auto verified | **Built (H2)**; PostgreSQL/Flyway **not active** |
| Python AI service (4-node graph, Ollama, injection defense) | 100% | 8 tests + live 200 with real inference | **Built** |
| Infrastructure tier (K8s, images, Prometheus, Grafana, CI/CD) | 0% | `infrastructure/`, `services/`, `.github/` empty/absent | **Not built** |
| Evaluation harness (3 baselines) | 0% | no `tests/evaluation/` | **Not built** |
| Frontend AI-trace visualisation | ~40% live data | source read | **Mostly decorative** |

**Phase 1 completion (weighted, 18 DoD items in `docs/PHASE_1_MVP_SPEC.md:664-683`):**
7 fully built × 1.0 + 3 adapter × 0.75 + 6 partial × 0.50 + 2 not built × 0 = **12.25 / 18 ≈ 68%**

- **Control-plane software: ~95%** of the frozen loop, genuinely working.
- **Infrastructure & ops tier: ~5%** (launcher script + H2 + a local model).
- **Evaluation/science tier: 0%.**

## Appendix B - Commands used to produce this report
```powershell
git log -n 8 --oneline ; git status --short
ollama list
(Get-ChildItem -Recurse infrastructure,services,tests | Measure-Object).Count   # 0
Test-Path .github                                                              # False
cd ai-service ; & .\.venv\Scripts\python.exe -m pytest -q                      # 8 passed
cd backend   ; mvn -q test ; Get-ChildItem target\surefire-reports\*.txt       # 14 tests, 0 failures
cd frontend  ; npm run test ; npm run lint ; npm run build                     # 106 / exit 0 / built
cd ai-service ; & .\.venv\Scripts\python.exe -m uvicorn app.main:app --port 8000
  Invoke-RestMethod http://127.0.0.1:8000/ai/v1/health
  Invoke-RestMethod -Method Post http://127.0.0.1:8000/ai/v1/diagnose -Body $oomWithInjection
foreach ($p in 5173,8080,8000,11434) { Test-NetConnection 127.0.0.1 -Port $p }
```

*End of report.*
