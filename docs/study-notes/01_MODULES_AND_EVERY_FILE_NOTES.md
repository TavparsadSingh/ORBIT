# Book 1 — Modules and Every-File Notes

> **Purpose.** A file-by-file reference of the entire tracked repository. Use it when a marker says
> "open the file that does X", or when you need to know which module owns a behaviour before you
> blame another one.
>
> **Coverage.** Every path returned by `git ls-files` at the time of writing appears in §12
> (Complete manifest). Sections 2–11 give the depth: responsibility, key symbols, upstream and
> downstream edges, and the guards or edge cases that matter.

---

## 1. How to read a file entry

Each non-trivial file gets:

```
PATH
  Role        — one sentence
  Symbols     — classes / functions / endpoints you may be asked to name
  Upstream    — who calls or loads it
  Downstream  — what it calls or loads
  Guard / gotcha — the thing that bites people
```

---

## 2. Repository shape

```
A:\AI-Projects\ORBIT
├── .github/workflows/          1 file   CI pipeline
├── ai-service/                10 files  Brain 2 (FastAPI + LangGraph + Ollama)
├── backend/                   54 files  Brain 1 (Spring Boot control plane)
├── docs/                      27 files  frozen specification set + screenshots + plans
├── frontend/                  90 files  operator console
├── infrastructure/             9 files  Kind, K8s, Prometheus, Grafana
├── scripts/                    2 files  Kind bring-up, load generator
├── services/                  13 files  4 demo microservices + README
├── tests/evaluation/           6 files  A/B/C benchmark harness
├── docker-compose.yml                   full-stack orchestration
├── start-orbit.ps1 / stop-orbit.ps1     local launcher
└── *.md                                 STATUS, README, demo/viva guides
```

---

## 3. Root-level files

| File | Role |
|---|---|
| `README.md` | Prerequisites, PowerShell local procedure, env-var table, troubleshooting table. **Note:** it documents `ddl-auto: validate` + Flyway, which is only true under the `postgres` profile (see Book 8 §6). |
| `AGENTS.md` | Development contract for AI agents and contributors: 5-layer model, component table, safety prohibitions, documentation routing table, STATUS update requirement. |
| `STATUS.md` | Operational snapshot. Contains several claims that the code does not implement (catalogued in Book 10 §8). |
| `CLASS_DEMO_AND_VIVA_PLAYBOOK.md` | Presentation script: what to click, what to say, likely questions. |
| `DEMO_SCRIPT.md` | Step-by-step demo walkthrough with expected on-screen results. |
| `DEMO_BUILD_CHECKLIST.md` | Pre-demo build/verification checklist. |
| `TOMORROW_DEMO_AND_VIVA_GUIDE.md` | Condensed run-book for the day of the viva. |
| `ORBIT_FULLSTACK_CHECKLIST.md` | Feature-by-feature completion checklist across the three runtimes. |
| `PHASE_2_INFRA_EVAL_CHECKLIST.md` | Phase 2 infrastructure + evaluation checklist. |
| `PHASE_3_FINAL_CHECKLIST.md` | Final hardening checklist. |
| `ORBIT_COMPREHENSIVE_STATUS_AND_VISION_REPORT.md` | Long-form narrative report (status + vision). |
| `ORBIT_PROJECT_AND_DEVOPS_REPORT.md` | DevOps-oriented report: pipeline, deployment, operations. |
| `.env.example` | Placeholder DB/port/timezone variables. Explicitly states Spring Boot does **not** load `.env`. |
| `.gitignore` | Root ignore rules. |
| `docker-compose.yml` | Six services + one bridge network + two volumes (§ Book 3). |
| `start-orbit.ps1` | Launches AI, backend, frontend as PowerShell background jobs, health-polls each, prints the ready URL. |
| `stop-orbit.ps1` | Stops `orbit-ai`, `orbit-backend`, `orbit-frontend` jobs by name. |

### `start-orbit.ps1` details

- `param([switch]$NoOpen)` — pass `-NoOpen` to suppress the browser launch.
- Helper functions: `Write-Step`, `Write-Ok`, `Write-Fail`, `Wait-ForHealth($url,$name,$TimeoutSec=60)`.
- Starts three `Start-Job`s named `orbit-ai`, `orbit-backend`, `orbit-frontend`.
- Health endpoints polled: AI `/ai/v1/health` on 8000, backend `/api/v1/health` on 8080, frontend root on 5173.
- **Gotcha:** it starts the backend with the *default* profile, i.e. H2 + `ddl-auto: update`. If you
  expect PostgreSQL, this script is not the path.

### `stop-orbit.ps1` details

- Iterates `@("orbit-ai","orbit-backend","orbit-frontend")`, `Stop-Job` + `Remove-Job`.
- Prints "Not running" for absent jobs; never fails.
- **Gotcha:** does not stop Docker Compose containers, Kind nodes, Ollama, or any process started
  outside a PowerShell job.

---

## 4. `.github/workflows/ci.yml`

Three jobs, all on `ubuntu-latest`, triggered on `push`/`pull_request` to `main`.

| Job | Steps that matter |
|---|---|
| `ai-service-test` — "AI Service (Pytest & Injection Defense)" | Python 3.12, `pip install -r ai-service/requirements.txt`, `cd ai-service && pytest -v` |
| `backend-test` — Spring Boot control plane | Java 21 (Temurin), `mvn -B test` in `backend/` |
| `frontend-test` | Node 22, `npm ci`, `npm run lint` (oxlint), `npm test` (vitest run), `npm run build` (`tsc -b && vite build`) |

**Why it matters in the viva:** the pipeline proves the three runtimes are independently testable;
no job needs a cluster, a database, or a model. That is the practical payoff of hermetic tests
(H2 for the backend, `TestClient` for FastAPI, jsdom/node for Vitest).

---

## 5. `ai-service/` — Brain 2

```
ai-service/
├── Dockerfile
├── pytest.ini
├── requirements.txt
├── app/
│   ├── __init__.py
│   ├── config.py
│   ├── main.py
│   ├── llm.py
│   ├── graph/
│   │   ├── state.py
│   │   └── workflow.py
│   └── security/
│       └── sanitizer.py
└── tests/test_ai_service.py
```

### `ai-service/Dockerfile`

```
FROM python:3.12-slim AS builder
  COPY requirements.txt
  pip install --no-cache-dir --prefix=/install -r requirements.txt
FROM python:3.12-slim AS runner
  useradd -u 10001 -r -s /bin/false appuser
  COPY --from=builder /install /usr/local
  COPY app ./app
  USER appuser
  EXPOSE 8000
  ENV PYTHONUNBUFFERED=1 OLLAMA_BASE_URL=http://host.docker.internal:11434
      OLLAMA_MODEL=qwen2.5-coder:7b OLLAMA_TIMEOUT_SECONDS=25.0
  HEALTHCHECK CMD python -c "urllib.request.urlopen('http://localhost:8000/ai/v1/health')"
  ENTRYPOINT ["uvicorn","app.main:app","--host","0.0.0.0","--port","8000"]
```

- **Guard:** runs as UID 10001, non-root, no shell.
- **Gotcha:** the healthcheck uses `urllib` from the slim image — no `curl` needed, which is why the
  image stays small.

### `ai-service/requirements.txt`

```
fastapi>=0.115.0   uvicorn>=0.30.0   pydantic>=2.7.0
langgraph>=0.2.0   langchain-core>=0.3.0   langchain-ollama>=1.1.0
httpx>=0.27.0      pytest>=8.0.0     pytest-asyncio>=0.23.0
```

Pinned by floor, not by exact version — reproducible enough for a prototype, and deliberately not
frozen so the LangGraph API can move.

### `ai-service/pytest.ini`

```
[pytest]
pythonpath = .
asyncio_default_fixture_loop_scope = function
```

`pythonpath = .` is what lets `from app.main import app` work when CI runs `cd ai-service && pytest`.

### `ai-service/app/config.py`

- Frozen-dataclass style settings read from environment with defaults:
  `OLLAMA_BASE_URL` (`http://localhost:11434`), `OLLAMA_MODEL` (`qwen2.5-coder:7b`),
  `OLLAMA_TIMEOUT_SECONDS` (`25.0`), `OLLAMA_ENABLED` (default true), plus app/CORS settings.
- CORS is `allow_origins=["*"]` — acceptable for a localhost research prototype, worth naming as a
  limitation in the viva (Book 10 §8).

### `ai-service/app/main.py`

Three endpoint handlers plus Pydantic contracts:

| Route | Request model | Response model |
|---|---|---|
| `GET /ai/v1/health` | — | `HealthResponse {status, service, model, ollamaReachable}` |
| `POST /ai/v1/intent` | `IntentRequest {query}` | `IntentResponse` (action type + parsed parameters) |
| `POST /ai/v1/diagnose` | `DiagnoseRequest` (incident + evidence) | `DiagnoseResponse {diagnosis, recommendation, agentTrace, securityFlags}` |

Supporting models: `DiagnosisDetailModel`, `RecommendationModel`, `AgentTraceStepModel`,
`SecurityFlagsModel`.

- **Upstream:** `AiClientService` (backend) only.
- **Downstream:** `graph/workflow.py` for diagnose, `llm.py` for Ollama access, `security/sanitizer.py`
  for the injection shield.
- **Guard:** `/health` never fails because Ollama is down — it reports `ollamaReachable: false` and
  still returns `status: "UP"`. That is intentional: the service is healthy, its dependency is not.

### `ai-service/app/llm.py`

- Pydantic output schemas: `LLMDiagnosticOutput`, `LLMDiagnosisDetail`, `LLMRecommendation`,
  `LLMIntentExtraction`.
- Structured-output call into Ollama through `langchain-ollama` (`ChatOllama`), with the model name
  and timeout from `config.py`.
- Deterministic fallbacks when the model is unreachable or returns non-conforming JSON: keyword
  scoring over the evidence text, and category→action mapping.
- **Why schemas:** the backend can validate a typed object instead of regex-scraping prose. This is
  the practical form of "the model's output is a proposal, not a command".

### `ai-service/app/graph/state.py`

- The LangGraph state object: incident id, service, failure type, raw evidence, sanitized evidence,
  detected flags, diagnosis fields, recommendation fields, trace steps, timings.
- **Gotcha:** state is a plain typed dict/dataclass — nothing here persists. Persistence is the
  backend's job.

### `ai-service/app/graph/workflow.py`

Four nodes, linear edges, no conditionals:

```
parse_context → analyze_evidence → synthesize_diagnosis → plan_remediation
```

| Node | Work |
|---|---|
| `parse_context` | Normalise incident + service + failure type; run the sanitizer over telemetry text |
| `analyze_evidence` | Extract signals (restarts, OOM, image pull, probe failures, latency) and score candidate causes |
| `synthesize_diagnosis` | Produce category, summary, confidence, `evidenceReferences`, explanation |
| `plan_remediation` | Map category → one allow-listed action + parameters + reason |

- Each node appends an `AgentTraceStep {node, durationMs, summary}` so the UI can render the pipeline.
- **Correction to a common claim:** there are **no conditional edges**. The graph always runs all
  four nodes; degradation happens inside the nodes via fallbacks.

### `ai-service/app/security/sanitizer.py`

- `scan_for_prompt_injection(text) -> flags` — regex family matching instruction-like phrases
  ("ignore previous instructions", "you are now", "system:", "disregard", role-play markers,
  shell/kubectl commands embedded in log lines).
- `sanitize_telemetry_value(value)` — neutralises matched spans (e.g. quoting/bracketing) while
  **preserving** the surrounding telemetry so the model still sees the real failure.
- **Design point for the viva:** the sanitizer does not delete the malicious line. Deleting it would
  hide evidence. It defangs the imperative and raises `promptInjectionDetected` so the UI and the
  audit trail record that an attack was attempted.

### `ai-service/tests/test_ai_service.py`

- `TestClient(app)` over the real FastAPI app; Ollama is mocked/patched.
- Asserts `/ai/v1/health` returns `status == "UP"`, `service == "orbit-ai-service"`,
  `model == "qwen2.5-coder:7b"`, and that `ollamaReachable` exists.
- Asserts natural-language intent parsing for a scale request.
- Asserts sanitizer behaviour on injection strings and Pydantic model construction.

---

## 6. `backend/` — Brain 1

```
backend/
├── Dockerfile, pom.xml, .gitignore
├── src/main/java/com/orbit/backend/
│   ├── OrbitBackendApplication.java
│   ├── auth/        AuthInterceptor, AuthService, JwtService
│   ├── config/      CorsConfig, GlobalExceptionHandler, WebConfig
│   ├── controller/  Action, Approval, Auth, Evaluation, Health, Incident, Project, Service
│   ├── dto/         ApiException, AuthDto, ErrorResponse, IncidentDto, ProjectServiceDto
│   ├── model/       9 JPA entities
│   ├── repository/  9 Spring Data interfaces
│   └── service/     AiClientService, ClusterRuntime, ClusterRuntimeService,
│                    DataInitializer, KubernetesClusterAdapter, PolicyEngine
├── src/main/resources/
│   ├── application.yml, application-postgres.yml
│   └── db/migration/V1__initial_schema.sql, V2__reconcile_entities.sql, V3__align_json_columns_with_entities.sql
└── src/test/java/** 11 test classes + src/test/resources/application.yml
```

### 6.1 `pom.xml`

- Parent `spring-boot-starter-parent:3.5.16`; `java.version 21`; artifact `com.orbit:backend:0.1.0-SNAPSHOT`.
- Dependencies, exactly: `spring-boot-starter-web`, `spring-boot-starter-data-jpa`,
  `org.postgresql:postgresql` (runtime), `com.h2database:h2` (runtime),
  `org.springframework.security:spring-security-crypto`, `io.jsonwebtoken:jjwt-api|jjwt-impl|jjwt-jackson:0.12.6`,
  `org.flywaydb:flyway-core` (runtime), `org.flywaydb:flyway-database-postgresql` (runtime),
  `spring-boot-starter-test` (test). Build plugin: `spring-boot-maven-plugin`.
- **Not present (do not claim them):** `spring-boot-starter-validation`, `spring-boot-starter-actuator`,
  `spring-boot-starter-security`. There are therefore **no** `@Valid`/`@NotNull` annotations and no
  `/actuator/*` endpoints; input checking is manual inside controllers and `PolicyEngine`.
- **Why `security-crypto` and not `spring-boot-starter-security`:** ORBIT implements its own
  `HandlerInterceptor` auth so the behaviour is explicit and auditable; pulling in the full filter
  chain would add an invisible layer that a viva examiner cannot see in the repo.

### 6.2 `OrbitBackendApplication.java`

- `@SpringBootApplication` entry point. Nothing else. Keep it that way.

### 6.3 `auth/`

| File | Symbols | Behaviour |
|---|---|---|
| `JwtService.java` | `COOKIE_NAME`, `generateToken`, `parseToken`, `addTokenCookie`, `clearTokenCookie`, `extractToken` | HS256 via jjwt 0.12.6; cookie **`ORBIT_TOKEN`** (`HttpOnly`, `Path=/`, `SameSite=Lax`); claims `sub`=user UUID, `username`, `role`, `mustChangeCredentials`; expiry from `orbit.jwt.expiration-ms` (default **86 400 000 ms = 24 h**) |
| `AuthInterceptor.java` | `preHandle` | Skips `/api/v1/auth/login`, `/api/v1/health`, OPTIONS; requires the cookie otherwise; puts the `UserEntity` on request attribute `CURRENT_USER_ATTR` |
| `AuthService.java` | `login`, `changeCredentials`, `logout` | BCrypt verify, first-login rotation flag, username/password policy |

**Guards worth naming:**

- `JwtService` constructor throws `IllegalStateException` when the secret is blank **or shorter than
  32 characters** — no insecure fallback key. (The default `application.yml` does supply a 58-char
  default, so the fail-closed path only triggers when that property is overridden with a bad value.)
- `extractToken` prefers an `Authorization: Bearer` header, then the HttpOnly cookie.
- Missing/expired/invalid token ⇒ `401 UNAUTHENTICATED` (fail closed).
- `change-credentials` requires the *current* password, then sets `mustChangeCredentials = false`.
- Minor oddity: `addTokenCookie` builds a `Cookie` object but then writes the header by hand with
  `response.addHeader("Set-Cookie", "<name>=<token>; Path=/; Max-Age=86400; HttpOnly; SameSite=Lax")`; the `Cookie` instance is unused. Only one header is sent.

### 6.4 `config/`

| File | Behaviour |
|---|---|
| `CorsConfig.java` | Allows the Vite dev origin with `allowCredentials(true)`; explicit origin list, not `*` (credentials + wildcard is illegal anyway) |
| `WebConfig.java` | Registers `AuthInterceptor` and the `/api/v1/**` path pattern |
| `GlobalExceptionHandler.java` | `@RestControllerAdvice`; maps `ApiException` → its status + `ErrorResponse{error:{code,message,details}}`; generic `Exception` → 500 with `getMessage()` |

**Gotcha:** the generic 500 handler echoes `e.getMessage()`. That is convenient locally and is a
real information-leak finding in a threat review (Book 10 §8).

### 6.5 `controller/` — the complete endpoint table

| Method | Path | Class | Auth | Notes |
|---|---|---|---|---|
| GET | `/api/v1/health` | `HealthController` | public | `{"status":"UP"}` |
| POST | `/api/v1/auth/login` | `AuthController` | public | Sets `ORBIT_TOKEN` cookie |
| POST | `/api/v1/auth/change-credentials` | `AuthController` | required | Rotation gate |
| GET | `/api/v1/auth/me` | `AuthController` | required | Session probe |
| POST | `/api/v1/auth/logout` | `AuthController` | required | Clears cookie |
| GET | `/api/v1/projects` | `ProjectController` | required | List |
| GET | `/api/v1/projects/{projectId}` | `ProjectController` | required | 404 if absent |
| GET | `/api/v1/projects/{projectId}/services` | `ServiceController` | required | Falls back to `findAll()` if empty |
| GET | `/api/v1/services/{serviceId}` | `ServiceController` | required | 404 if absent |
| POST | `/api/v1/projects/{projectId}/services` | `ServiceController` | required | Register + create runtime |
| POST | `/api/v1/services/{serviceId}/inject-fault` | `ServiceController` | required | `crash`/`oom`/`latency`/`imagepull`/`healthy` |
| GET | `/api/v1/projects/{projectId}/incidents` | `IncidentController` | required | Falls back to `findAll()` |
| GET | `/api/v1/incidents/{incidentId}` | `IncidentController` | required | Full aggregate |
| POST | `/api/v1/incidents` | `IncidentController` | required | Accepts `projectId`, `serviceId`, `source`, `description`, optional `failureType` |
| POST | `/api/v1/incidents/{incidentId}/evidence` | `IncidentController` | required | Collects bundle |
| POST | `/api/v1/incidents/{incidentId}/diagnosis` | `IncidentController` | required | Calls AI |
| POST | `/api/v1/incidents/{incidentId}/recommendation` | `IncidentController` | required | Creates action + approval |
| GET | `/api/v1/incidents/{incidentId}/audit` | `IncidentController` | required | Ordered events |
| GET | `/api/v1/actions/{actionId}` | `ActionController` | required | |
| POST | `/api/v1/actions/{actionId}/execute` | `ActionController` | required | Policy + approval + not-already-executed |
| POST | `/api/v1/actions/{actionId}/verify` | `ActionController` | required | 3-valued result |
| POST | `/api/v1/actions/{actionId}/simulate-policy` | `ActionController` | required | Demo helper — rewrites stored policy |
| GET | `/api/v1/approvals/pending` | `ApprovalController` | required | |
| POST | `/api/v1/approvals/{approvalId}/approve` | `ApprovalController` | required | Stores comment + `decidedBy` |
| POST | `/api/v1/approvals/{approvalId}/reject` | `ApprovalController` | required | |
| GET | `/api/v1/evaluation/results` | `EvaluationController` | required | Reads benchmark JSON or embedded snapshot |
| POST | `/api/v1/evaluation/run` | `EvaluationController` | OPERATOR/ADMIN | Spawns Python, 180 s timeout |

Per-controller notes:

- **`ActionController`** — the safety chokepoint. `executeAction` refuses with
  `ACTION_NOT_ALLOWED` (403) when `policyStatus == BLOCKED`, and with `APPROVAL_REQUIRED` (403) when
  `action.status != APPROVED`. `verify` refuses with `ACTION_NOT_EXECUTED` (409) unless the action is
  `EXECUTED`, and accepts `mode = AUTO | SIMULATE_FAILED | SIMULATE_INCONCLUSIVE`. `findAction`
  matches either `action-<8 hex>` or the full UUID by scanning `findAll()`; a miss is
  `ACTION_NOT_FOUND` (404). **Known gap:** it trusts the stored `policyStatus` and does not re-run
  `PolicyEngine` or clamp parameters at execute time.
- **`ApprovalController`** — writes `decision`, `decidedAt`, `decidedBy`, `comment`, then
  **propagates the decision into `action.status`** (`APPROVED`/`REJECTED`) and the incident status,
  and appends an audit event. `requireDecisionRole` allows only `OPERATOR`/`ADMIN`/`ADMINISTRATOR`,
  so a `VIEWER` cannot authorize anything. Approving a policy-`BLOCKED` action is refused with 403.
  **Known gap:** when the requested approval id is absent, `findApproval` returns the *last* approval
  row instead of 404.
- **`IncidentController`** — the orchestrator. `requestDiagnosis` builds the AI request, stores the
  response into `DiagnosisEntity` + `modelMetadata`, sets status `DIAGNOSED`.
  `requestRecommendation` derives an `ActionEntity` + `ApprovalEntity`, sets `RECOMMENDED`.
  **Known gap:** `modelMetadata` stores the diagnosis envelope but not a `recommendation` key, so
  `extractAiRecommendation` normally triggers a second AI call or falls back to category mapping.
- **`ServiceController`** — maps `ServiceEntity` → DTO with live runtime telemetry
  (cpuPercent, memoryUsageMb/Limit, restartCount, ready/desired replicas). `inject-fault` is a
  **demo** endpoint: it mutates the simulated runtime only, never the real cluster.
- **`EvaluationController`** — reads `tests/evaluation/results/latest_benchmark.json` from a list of
  candidate relative paths, decorates it with `scenario_breakdown` and `total_evaluated_trials`, and
  falls back to an embedded 50-trial snapshot when the file is unreachable. `POST /run` resolves a
  Python executable (`.venv/Scripts/python.exe` first, then `python`), runs
  `run_benchmark.py --trials 10 --mode standalone`, 180-second timeout, returns parsed results.

### 6.6 `dto/`

| File | Contents |
|---|---|
| `ApiException.java` | `RuntimeException` carrying `code`, `message`, `HttpStatus` |
| `ErrorResponse.java` | `{error:{code,message,details}}` envelope |
| `AuthDto.java` | `LoginRequest`, `UserDto`, `SessionDto`, `LoginResponse`, `ChangeCredentialsRequest` |
| `IncidentDto.java` | `CreateIncidentRequest/Response`, `IncidentSummary`, `IncidentListResponse`, `EvidenceResponse`, `AgentTraceStep`, `SecurityFlags`, `DiagnosisDetail`, `DiagnosisResponse`, `PolicyEvaluation`, `ActionProposal`, `ActionResource`, `RecommendationResponse`, `ApprovalDto`, `PendingApprovalsResponse`, `VerificationDto`, `AuditEventDto`, `AuditResponse`, `FullIncidentDto` |
| `ProjectServiceDto.java` | `ProjectDto`, `ProjectListResponse`, `ServiceSummaryDto`, `ServiceListResponse`, `DeploymentInfoDto`, `ServiceHealthDto`, `ServiceDetailsDto`, `RegisterServiceRequest`, `InjectFaultRequest` |

`ActionResource extends ActionProposal` and `FullIncidentDto extends IncidentSummary` — the wire
contract is inheritance-flattened JSON, which is why the TypeScript types mirror it structurally.

### 6.7 `model/` — entities and columns

| Entity | Table | Columns that matter |
|---|---|---|
| `UserEntity` | `users` | `id`, `username` (unique), `password_hash`, `role`, `must_change_credentials`, `active`, timestamps |
| `ProjectEntity` | `projects` | `id`, `name` (unique), `description`, timestamps |
| `ServiceEntity` | `services` | `project_id`, `name`, `namespace`, `workload_name`, `workload_kind`, `status` (default `HEALTHY`) |
| `DeploymentEntity` | `deployments` | `service_id`, `revision`, `previous_revision`, `image`, `replicas`, `available_replicas`, `status` (default `AVAILABLE`), `metadata` |
| `IncidentEntity` | `incidents` | `incident_number` (unique), `project_id`, `service_id`, `source`, `failure_type`, `description`, `status`, `outcome`, `detected_at`, `resolved_at`, `evidence` (TEXT JSON), `metadata` (TEXT JSON) |
| `DiagnosisEntity` | `diagnoses` | `incident_id`, `category`, `summary`, `confidence` (4,2), `evidence_references` (TEXT), `explanation`, `model_metadata` (TEXT) |
| `ActionEntity` | `actions` | `incident_id`, `diagnosis_id`, `action_type`, `target_service_id`, `parameters`, `reason`, `risk_level`, `approval_required`, `status`, `policy_status`, `policy_reason`, `expected_verification`, `execution_result`, `executed_at` |
| `ApprovalEntity` | `approvals` | `action_id`, `incident_id`, `decision` (default `PENDING`), `requested_at`, `decided_at`, `decided_by`, `comment` |
| `AuditLogEntity` | `audit_logs` | `incident_id`, `action_id`, `user_id`, `event_type`, `label`, `detail`, `event_data`, `created_at` |

`DiagnosisEntity.incidentId` is declared `nullable = false` but the repository method is
`findByIncidentId`, so one diagnosis per incident in practice.

### 6.8 `repository/`

Nine `JpaRepository<Entity, UUID>` interfaces. The only methods that matter:

```
ActionRepository      findByIncidentId(UUID)          findByStatus(String)
ApprovalRepository    findByActionId(UUID)            findByDecision(String)
AuditLogRepository    findByIncidentIdOrderByCreatedAtAsc(UUID)
DeploymentRepository  findByServiceIdOrderByRevisionDesc(UUID)
                      findTopByServiceIdOrderByRevisionDesc(UUID)
DiagnosisRepository   findByIncidentId(UUID)
IncidentRepository    findByProjectIdOrderByCreatedAtDesc(UUID)
                      findByIncidentNumber(String)
ProjectRepository     findByName(String)
ServiceRepository     findByProjectId(UUID)           findByName(String)
UserRepository        findByUsername(String)          existsByUsername(String)
```

Derived-query names are the whole implementation — there is no custom JPQL, which is why the
persistence layer has almost no test surface of its own.

### 6.9 `service/`

| File | Role |
|---|---|
| `PolicyEngine.java` | Pure function: `evaluatePolicy(actionType, parameters) → PolicyResult {result, approvalRequired, reason}`. Normalises `restart_service`/`rollback_deployment`/`scale_service` by stripping `_SERVICE`/`_DEPLOYMENT`; SCALE blocked outside **1..5** (default 3 when unspecified); ROLLBACK blocked when `targetRevision < 1`; RESTART always `PASSED`; anything else `BLOCKED`. Every passing result still sets `approvalRequired = true` |
| `ClusterRuntime.java` | Interface the controllers depend on: collect evidence, execute action, verify, inject fault, register service |
| `ClusterRuntimeService.java` | In-memory simulation: pod phases, restart counts, memory pressure, revisions, 3-valued verification, `SUCCESS`/`FAILED`/`INCONCLUSIVE` |
| `KubernetesClusterAdapter.java` | Live implementation: `kubectl` via `ProcessBuilder` with argv arrays, JSON parsing of pods/deployments/events, Prometheus HTTP queries, post-action verification |
| `AiClientService.java` | HTTP client to `/ai/v1/diagnose` and `/ai/v1/intent`; connect 3 s / read 30 s; `/intent` falls back to a local rule parser, `/diagnose` **fails closed** with `AI_SERVICE_UNAVAILABLE` (503, SEC-11) |
| `DataInitializer.java` | `CommandLineRunner`: seeds operator user, project, four services, deployment revisions, demo incidents |

**`PolicyEngine` gotcha:** SCALE is bounded on **both** sides (`> 5` and `< 1` are both `BLOCKED`),
but ROLLBACK checks only `targetRevision >= 1`. The upper bound — `targetRevision` must not exceed
the deployment's latest revision — is an explicit `TODO` at line 88, because `PolicyEngine` has no
repository or runtime access by design. Separately, `executeAction` does not re-run the engine and
does not clamp parameters, so an action row whose stored `policyStatus` was flipped to `PASSED` (see
`simulate-policy`) is executed as-is. Say both things plainly if asked; this is the most important
honest limitation in the system.

**`KubernetesClusterAdapter` gotchas:**

- `collectEvents` filter is `relevant || kind==Deployment || kind==Pod`, so it admits every
  Deployment/Pod event; the "relevant" test is effectively redundant.
- Every `kubectl` invocation pins `-n <namespace>` and a resource kind; there is no path where a
  caller-supplied string becomes an extra argv element other than validated identifiers.
- Failures throw/report rather than guessing — that is the fail-closed property.

### 6.10 `src/main/resources/`

| File | Contents |
|---|---|
| `application.yml` | `server.port: ${SERVER_PORT:8080}`; default datasource is **H2 file** (`jdbc:h2:file:./data/orbitdb` in PostgreSQL compatibility mode, user `sa`, empty password); `jpa.hibernate.ddl-auto: update`; `flyway.enabled: false`; `orbit.jwt.secret` default 58-char literal; `orbit.jwt.expiration-ms: 86400000`; `orbit.ai-service.base-url` default `http://localhost:8000` |
| `application-postgres.yml` | PostgreSQL `orbit`/`orbit_user` (password from `DB_PASSWORD`), `ddl-auto: validate`, Flyway `enabled`/`baseline-on-migrate`/`baseline-validation: true`, a hardcoded 58-char JWT secret, and an explicit comment explaining why there is **no** `server.servlet.context-path` |
| `db/migration/V1__initial_schema.sql` | 8 tables + 13 indexes (no `must_change_credentials`, no `incident_number`) |
| `db/migration/V2__reconcile_entities.sql` | Adds the columns V1 missed, plus `actions.policy_status`/`policy_reason`, `approvals.incident_id`, `audit_logs.label`/`detail` |
| `db/migration/V3__align_json_columns_with_entities.sql` | Converts six `JSONB` payload columns to `TEXT` so `ddl-auto: validate` matches the entities (untracked at the time of writing) |

### 6.11 `src/test/`

| File | Focus |
|---|---|
| `AiClientServiceTest.java` | Fails closed with `AI_SERVICE_UNAVAILABLE` / 503 when the AI service is unreachable (1 test) |
| `AuthControllerTest.java` | Login success/failure, rotation, `/me`, logout cookie handling (6 tests) |
| `ClusterRuntimeServiceTest.java` | Runtime transitions, fault injection, verification outcomes (6) |
| `KubernetesClusterAdapterTest.java` | Argv construction, JSON parsing, `StubAdapter` overrides, fail-closed paths (20) |
| `OrbitBackendApplicationTests.java` | Context load |
| `PolicyEngineTest.java` | Allow-list, scale bounds, rollback precondition (6) |
| `controller/ActionControllerTest.java` | Policy/approval/state guards, verify modes (5) |
| `controller/EvaluationControllerTest.java` | File-vs-fallback results, role gate (3) |
| `controller/HealthControllerTest.java` | `/health` shape (1) |
| `controller/IncidentControllerTest.java` | Create → evidence → diagnosis → recommendation (4) |
| `service/PolicyEngineTest.java` | Second, duplicated policy test class (6) |
| `resources/application.yml` | Test profile: H2 in-memory, `ddl-auto: create-drop`, Flyway off |

**Honest note:** `PolicyEngineTest` exists twice (`com.orbit.backend.PolicyEngineTest` and
`com.orbit.backend.service.PolicyEngineTest`). That is duplication, not coverage.

---

## 7. `docs/` — the frozen specification set

| File | Owns |
|---|---|
| `ARCHITECTURE.md` | 5-layer model, component responsibilities, boundaries |
| `PHASE_1_MVP_SPEC.md` | Frozen Phase 1 scope: 3 failure modes, 3 tools, 6 screens |
| `PHASE_1_MVP.md` | Phase 1 definition/acceptance summary |
| `SRS_FIXED.md` | Numbered functional/non-functional requirements |
| `TECH_STACK.md` | Chosen technologies + rationale |
| `DATABASE_SCHEMA.md` | Tables, columns, relationships, migration policy |
| `API_AND_TOOLS.md` | Endpoint contracts, error envelope, tool contracts, §29 extension rule |
| `AGENT_SPECIFICATION.md` | Agent responsibilities, prompts, output schema, refusal rules |
| `THREAT_MODEL.md` | SEC-01…SEC-xx threats and mitigations (SEC-01/02 injection, SEC-05 policy, SEC-07 tool boundary) |
| `TESTING_AND_EVALUATION.md` | Test pyramid + A/B/C evaluation design |
| `UI_UX_REQUIREMENTS.md` | §3 screens, §9/§10 stepper, §14 policy before approval, §15 approve/reject, §19 timeline, §20 states, §21 notices |
| `KUBERNETES_OPERATIONS.md` | Namespace, RBAC, probes, rollout, rollback, port-forward |
| `OBSERVABILITY_AND_EVIDENCE.md` | What counts as evidence; metric/log/event selection |
| `DEVELOPMENT_ROADMAP.md` | Implementation sequence |
| `ORBIT_MASTER_ROADMAP.md` | Phase 1/2/3 master plan |
| `PHASE_2.md` | Phase 2 scope (live cluster, evaluation harness, UI lab) |
| `ORBIT_Project_Master_Reference_Report_v1.0.md` | Long-form consolidated reference |
| `DECISION_LOG.md` | 30 frozen decisions (D-01…D-30) |
| `demo-screenshots/*.png` | Six captured screens: dashboard, intent modal, policy blocked, approved, verified, audit |
| `plans/2026-11-18-feature-mvp-completion.md` | Implementation plan for MVP completion |
| `plans/2026-11-18-live-infra-k8s-upgrade.md` | Implementation plan for live Kind support |
| `plans/2026-11-19-study-notes-suite.md` | This documentation effort's plan |

---

## 8. `frontend/` — the operator console

```
frontend/
├── Dockerfile, package.json, package-lock.json, index.html, README.md
├── .env.example, .gitignore, .oxlintrc.json
├── tsconfig.json, tsconfig.app.json, tsconfig.node.json
├── vite.config.ts, vitest.config.ts
├── public/favicon.svg
├── src/
│   ├── main.tsx, App.tsx, index.css, env.d.ts
│   ├── auth/      AuthProvider, RequireAuth, context, useAuth
│   ├── components/ 12 primitives + AppShell + WorkflowStepper + WorkflowLegend + Timeline + the incident/, service/ and auth/ feature folders
│   │   ├── auth/RotateCredentialsModal
│   │   ├── incident/ 10 sections
│   │   └── service/FaultInjector, RegisterServiceModal
│   ├── config/env.ts
│   ├── hooks/useAsyncData, useLiveTelemetry
│   ├── pages/ 8 screens
│   ├── services/api/   orbitApi, httpApi, index, types
│   ├── services/mock/  mockApi, data, evaluationData
│   ├── theme/  ThemeProvider, context, useTheme
│   └── utils/  format, status, workflow
└── tests/e2e/ demo_flow.py, fullstack_e2e.py
```

### 8.1 Build configuration

| File | Contents |
|---|---|
| `package.json` | `react ^19.2.8`, `react-dom ^19.2.8`, `react-router-dom ^7.18.4`; dev: `vite ^8.3.0`, `vitest ^5.0.3`, `typescript ~6.0.2`, `oxlint ^1.81.0`, `jsdom ^30.1.2`, testing-library. Scripts: `dev`, `build` (`tsc -b && vite build`), `lint` (`oxlint`), `preview`, `test` (`vitest run`) |
| `vite.config.ts` | `@vitejs/plugin-react`; `server.host: '0.0.0.0'`; `server.port: 5173` |
| `vitest.config.ts` | `environment: 'node'`, `include: ['src/**/*.test.{ts,tsx}']`, `env: { TZ: 'UTC' }` for deterministic date assertions |
| `tsconfig*.json` | Project references: app (DOM), node (build tooling), root |
| `.oxlintrc.json` | Lint rule set for `oxlint` |
| `index.html` | Vite entry document, `#root` |
| `Dockerfile` | Two stages: `node:22-alpine` build with `ARG VITE_API_BASE_URL=/api/v1`, `ARG VITE_USE_MOCK=false`; then `nginx:1.27-alpine` with an inline config listening on **80 and 5173**, SPA `try_files`, and `location /api/ { proxy_pass http://backend:8080/api/; }` |

**Key Vite fact for the viva:** `VITE_*` values are inlined at **build** time, which is why the
Dockerfile takes them as `ARG`s rather than runtime `ENV`s. Changing them requires a rebuild.

### 8.2 Entry and routing

| File | Behaviour |
|---|---|
| `src/main.tsx` | `createRoot(document.getElementById('root')!).render(<StrictMode><App/></StrictMode>)`, imports `index.css` |
| `src/App.tsx` | `ThemeProvider → BrowserRouter → AuthProvider → Routes`. Six real routes (`/login`, `/dashboard`, `/services`, `/services/:serviceId`, `/incidents`, `/incidents/:incidentId`, `/evaluation`) behind `RequireAuth` inside `AppShell`; everything else → `NotFoundPage`. Comment cites `UI_UX_REQUIREMENTS.md §3` for why approval/verification/audit are sections inside incident details rather than separate routes |
| `src/index.css` | 1,596 lines: design tokens, dark/light themes, layout, stepper, timeline, tables, modals, responsive rules |

### 8.3 `auth/`

| File | Behaviour |
|---|---|
| `context.ts` | `AuthValue {user, mustChangeCredentials, login, changeCredentials, logout}`; `AuthContext` |
| `AuthProvider.tsx` | Reads the user from `sessionStorage[USER_STORAGE_KEY]` on mount; `login` calls `api.login`, stores the user, sets `mustChangeCredentials`; `changeCredentials` calls `api.changeCredentials`; `logout` clears the mock session key |
| `RequireAuth.tsx` | No user ⇒ `<Navigate to="/login" state={{from: location}} replace/>` |
| `useAuth.ts` | Context consumer with a hard error if used outside the provider |

**Gotcha:** `AuthProvider` persists the *user object* in `sessionStorage`, not the token. The real
token is an HttpOnly cookie the JS cannot read. Mock mode therefore has weaker session semantics
than HTTP mode — and the code comment says so.

### 8.4 `config/env.ts`

```ts
const DEFAULT_API_BASE_URL = 'http://localhost:8080/api/v1'
env = {
  apiBaseUrl: normalizeApiBaseUrl(import.meta.env.VITE_API_BASE_URL), // strips trailing slashes
  useMock: readBoolean(import.meta.env.VITE_USE_MOCK, true),          // default TRUE
}
```

Defaults matter: with no `.env`, the UI runs against the mock and needs no backend.

### 8.5 `services/api/` — the contract layer

| File | Behaviour |
|---|---|
| `types.ts` | ~500 lines. Every DTO the UI consumes, mirroring `IncidentDto`/`ProjectServiceDto`, plus `ApiErrorBody` and `class ApiCallError extends Error {code, details}` |
| `orbitApi.ts` | `interface OrbitApi` — one method per backend endpoint, each with a `§` comment pointing at `API_AND_TOOLS.md`. This is the contract the UI codes against |
| `httpApi.ts` | `request<T>(method, path, body)` with `credentials: 'include'`, JSON headers, error-body parsing into `ApiCallError`, and a non-JSON fallback that keeps `HTTP_<status>` |
| `index.ts` | `export const api: OrbitApi = env.useMock ? mockApi : httpApi` |
| `httpApi.test.ts` | Fetch-mocked tests of success, error envelope, and non-JSON error paths |

**Architectural point:** no component imports `fetch` or `httpApi`. They import `{ api }`. Swapping
mock↔real is a one-line environment change, and the UI cannot accidentally bypass the contract.

### 8.6 `services/mock/` — the in-browser twin

| File | Behaviour |
|---|---|
| `mockApi.ts` | 686 lines. Implements the whole `OrbitApi`: login guard (`MOCK_CREDENTIALS` = `operator`/`orbit`), `ALLOWED_ACTIONS = ['RESTART','ROLLBACK','SCALE']`, state machine transitions, policy simulation, verification simulation, evaluation results, session storage (`orbit_demo_store_v1`, `orbit_demo_user_v1`), `resetDemoState()`, `inferFailureType(description)`, `setMockActionPolicy(actionId, result, reason)` |
| `data.ts` | Seed: 3 services (`svc-orders`, `svc-payments`, `svc-inventory`), 4 incidents `INC-001..INC-004` with full diagnosis/action/approval/audit chains, `ROLLBACK_IMAGES`, `synthesizeEvidence`, `buildDiagnosisDetail`, `buildRecommendation`, `buildPolicy`, `toRecommendationResponse` |
| `evaluationData.ts` | The verified N=50 snapshot (same numbers as `latest_benchmark.json`) so `EvaluationPage` works with no backend |
| `mockApi.guards.test.ts` | Rejects execution without approval, rejects unknown action types |
| `mockApi.policy.test.ts` | Policy transitions and blocked reasons |
| `mockApi.session.test.ts` | Login/logout/rotation behaviour |
| `mockApi.storage.test.ts` | Persistence + reset semantics |
| `mockApi.workflow.test.ts` | Full loop transitions per incident |
| `mockApi.evaluation.test.ts` | Results shape and run behaviour |

**Why a mock API is not a toy here:** it is the executable specification of the wire contract. The
backend and the mock must agree, and `types.ts` is the single place where disagreement would show up.

### 8.7 `pages/`

| File | Route | Behaviour |
|---|---|---|
| `LoginPage.tsx` | `/login` | Controlled form, error notice, redirects to `location.state.from ?? /dashboard`; redirects away if already signed in |
| `DashboardPage.tsx` | `/dashboard` | Stats, live telemetry pill, service table with utilisation bars, pending approvals, recent incidents, `NewIncidentModal`, `RegisterServiceModal`, `WorkflowLegend`, 3 s polling via `useLiveTelemetry` |
| `ServicesPage.tsx` | `/services` | Service list + register action |
| `ServiceDetailsPage.tsx` | `/services/:serviceId` | Deployment details, health, evidence-adjacent telemetry, `FaultInjector` |
| `IncidentsPage.tsx` | `/incidents` | Filterable incident list with status badges and workflow stage |
| `IncidentDetailsPage.tsx` | `/incidents/:incidentId` | The core screen: `WorkflowStepper`, `IncidentSummaryCard`, `EvidenceSection`, `DiagnosisSection`, `AiWireInspector`, `RecommendationSection`, `PolicyApprovalSection`, `ExecutionSection`, `VerificationSection`, `AuditSection`; one `useAsyncData` reload after every mutation |
| `EvaluationPage.tsx` | `/evaluation` | A/B/C comparison table, per-scenario breakdown, metric formatters, delta vs baselines, "run benchmark" action |
| `NotFoundPage.tsx` | `*` | 404 with a link home |

### 8.8 `components/`

Primitives: `Badge`, `Button`, `Card`, `EmptyState`, `ErrorState`, `LoadingState`, `NoticeBar`,
`LiveTelemetryPill`, `UtilizationBar`, `Timeline`, `WorkflowLegend`, `WorkflowStepper`, `AppShell`.

| Component | Props / role |
|---|---|
| `AppShell` | Top bar (brand, nav, theme toggle, mock/BCrypt-JWT pill, user chip, log out), demo reset, `RotateCredentialsModal`, footer, `<Outlet/>` |
| `incident/IncidentSummaryCard` | `{incident}` — identity, service, status, timestamps |
| `incident/EvidenceSection` | `{incident, busy, onCollect}` — renders pods, logs, events, deployment, metrics; `highlightSeverity`, `logLineTone`, `EvidenceBlock`, `DeploymentDetails` helpers |
| `incident/DiagnosisSection` | `{incident, busy, onRequestDiagnosis}` — category, confidence, summary, evidence references, explanation |
| `incident/AiWireInspector` | `{incident}` — collapsible inspector with three tabs (`pipeline`, `langgraph`, `wire`) showing agent trace, injection flags, model label, raw AI request/response |
| `incident/RecommendationSection` | `{incident, busy, onRecommend}` — proposed action, risk, expected verification |
| `incident/PolicyApprovalSection` | `{incident, busyKey, onApprove, onReject, onPolicyChange?}` — policy result before the approval buttons; comment box; never implies authorization |
| `incident/ExecutionSection` | `{incident, busy, onExecute}` — execute button gated on approved+passed, `executionResult(state)` text |
| `incident/VerificationSection` | `{incident, busyKey, onVerify, onRediagnose}` — three modes (`AUTO`, `SIMULATE_FAILED`, `SIMULATE_INCONCLUSIVE`), `CHECK_LABELS` for `kubernetesHealth`/`metricsRecovered`/`logsRecovered` |
| `incident/AuditSection` | `{events, loading}` — chronological timeline |
| `incident/NewIncidentModal` | `{isOpen, onClose, projectId?}` — service + failure type + description |
| `service/FaultInjector` | `{serviceId, serviceName, onFaultInjected?}` — demo fault buttons |
| `service/RegisterServiceModal` | `{isOpen, onClose, onServiceCreated}` |
| `auth/RotateCredentialsModal` | First-login username/password rotation |

Component tests: `AppShell.test.tsx`, `AuditSection.test.tsx`, `NewIncidentModal.test.tsx`,
`PolicyApprovalSection.test.tsx`.

### 8.9 `hooks/` and `utils/`

| File | Behaviour |
|---|---|
| `useAsyncData.ts` | `{data,error,loading,reload}`; loader kept in a ref so inline closures are safe; key change resets state; listens for `orbit:demo-reset`; cancels on unmount |
| `useLiveTelemetry.ts` | `setInterval` polling that never overlaps (`runningRef`), skips hidden tabs, swallows transient errors |
| `utils/format.ts` | `formatDateTime`, `formatTime`, `formatDay`, `formatPercent` via `Intl.DateTimeFormat('en-GB')`, safe on invalid ISO |
| `utils/status.ts` | `TONE_BY_STATE` map → `statusTone()`; unknown values are `neutral`, never guessed |
| `utils/workflow.ts` | `TERMINAL_STATES`, `isTerminal`, `workflowStages(incident)` producing the stepper, `actionLabel`, `verificationLabel` |

### 8.10 `theme/`

`ThemeProvider.tsx` (state + `data-theme` on the document), `context.ts` (`{theme, toggleTheme}`),
`useTheme.ts` (consumer). Persisted preference is applied on mount.

### 8.11 `tests/e2e/`

| File | Behaviour |
|---|---|
| `demo_flow.py` | Scripted UI demo path (mock mode) — the recorded demo sequence |
| `fullstack_e2e.py` | End-to-end run against the real stack: login → create incident → evidence → diagnose → recommend → approve → execute → verify |

Both are plain Python scripts (`run_e2e()`, `run_fullstack_e2e()`), not pytest modules, so CI does
not run them — they need a live browser/stack.

---

## 9. `infrastructure/`

| File | Role |
|---|---|
| `kind/kind-config.yaml` | Cluster `orbit-cluster`, 1 control-plane + 2 workers labelled `orbit.io/workload=user-services` / `observability`; **no** `extraPortMappings` (documented rationale: ClusterIP-only workloads, keep host ports free) |
| `k8s/namespace.yaml` | Namespace `orbit-demo` with `orbit.io/managed-by: orbit`, `orbit.io/environment: local-prototype` |
| `k8s/deployments.yaml` | 4 Deployments + 4 Services. orders/payments/inventory at 2 replicas, weather at 1. Requests `cpu 100m / mem 64Mi`, limits `cpu 500m / mem 128Mi`. Liveness `/health` port 8000 delay 10 s period 10 s failureThreshold 3; readiness delay 5 s period 5 s failureThreshold 2. Prometheus annotations `scrape=true`, `port=8000`, `path=/metrics`. Service port 80 → targetPort 8000. `revisionHistoryLimit: 5` on deployments |
| `k8s/rbac.yaml` | `ServiceAccount orbit-controller-sa` in `orbit-demo`; namespace-scoped `Role` + `RoleBinding`. Grants read on pods/logs/events and mutate on deployments for the 3 tools. Explicitly omits secrets, `pods/exec`, `pods/attach`, nodes, namespaces, clusterroles, and the `delete` verb |
| `k8s/prometheus-config.yaml` | ConfigMap with `kubernetes_sd_configs: role: pod` limited to `orbit-demo`, relabel rules keeping only `prometheus.io/scrape=true`, honouring annotated path/port, 5 s scrape interval |
| `k8s/grafana-dashboard.json` | Dashboard JSON, datasource referenced by name `Prometheus` |
| `prometheus/prometheus.yml` | Compose-mode Prometheus: scrapes itself and `host.docker.internal:8000-8003/metrics`, 5 s interval |
| `grafana/provisioning/datasources/prometheus.yml` | Datasource `Prometheus` → `http://prometheus:9090`, `isDefault: true`, `editable: false`, `timeInterval: 5s` |
| `grafana/provisioning/dashboards/dashboards.yml` | File provider `ORBIT`, folder `ORBIT`, path `/var/lib/grafana/dashboards`, 10 s update interval, UI updates allowed |

**RBAC is the strongest single artefact in the repo for the safety argument.** It is a declarative
statement that the control plane *cannot* delete, exec, or read secrets even if compromised.

---

## 10. `scripts/`

| File | Behaviour |
|---|---|
| `setup-kind.ps1` | `param([string]$ClusterName="orbit-cluster", [switch]$SkipBuild)`. Creates/reuses the Kind cluster, builds and loads the four demo images, applies namespace + RBAC + workloads, then seeds a second deployment revision on `orders-service` so `kubectl rollout history` has ≥ 2 revisions for `rollback_deployment`. `$ErrorActionPreference = "Stop"` |
| `load_test.py` | Stdlib-only concurrent load generator (`urllib.request`, `concurrent.futures`, `http.cookiejar`). Reports RPS, p95 latency, 200 vs 503 counts. With `--trigger-orbit-incident` it logs in (`operator`/`orbit` by default), and on 5xx/latency breach POSTs a real incident to `http://localhost:8080/api/v1/incidents` carrying the observed error rate |

---

## 11. `services/` — the four demo microservices

All four share one pattern; the differences are the domain endpoints and one deliberate bug.

| File | Role |
|---|---|
| `services/README.md` | Contract table: `/health`, `/metrics`, `/api/info`, `POST /admin/fault`; fault modes `healthy`, `crash`, `oom`, `latency`; curl examples; build instructions |
| `orders-service/{app.py,Dockerfile,requirements.txt}` | Orders domain; `FAIL_MODE` global; middleware counting requests/errors; `/metrics` in Prometheus text format 0.0.4; capacity shedding when concurrent requests exceed `MAX_CONCURRENT_REQUESTS` |
| `payments-service/app.py` | Payments domain, same skeleton |
| `inventory-service/app.py` | Inventory domain, same skeleton |
| `weather-service/app.py` | Weather domain, same skeleton **minus** the `_ensure_healthy` OOM guard the other three have |

Shared implementation facts:

- Port 8000, `uvicorn app:app --host 0.0.0.0`.
- `SERVICE_VERSION` env default `v1.0.0`.
- Healthcheck hits `/health` every 15 s (3 s timeout, 3 retries) from inside the container.
- Fault injection is **state in the process**, not a kernel-level simulation: `crash` flips `/health`
  to 503, `oom` appends 64 MB chunks to a buffer, `latency` sleeps `latency_ms` (default 2000).
- **Off-by-one:** the shedding condition is `active > MAX_CONCURRENT_REQUESTS`, so the service admits
  one more concurrent request than the configured ceiling before shedding. Harmless for the
  evaluation, worth naming if asked "where would you fix a bug first?".
- `weather-service` has no OOM guard, so an `oom` fault there degrades health without the memory-cap
  safety net the other three implement.

---

## 12. `tests/evaluation/` — the A/B/C harness

| File | Role |
|---|---|
| `run_benchmark.py` | Orchestrator. `--trials` (default 10), `--mode standalone|live`. Forces UTF-8 on stdout/stderr (Windows cp1252 cannot encode the progress glyphs). Runs 5 scenarios × 3 systems, computes mean/σ, writes `results/latest_benchmark.json` and `EVALUATION_REPORT.md` |
| `baseline_a_traditional.py` | `BaselineATraditional`: alert delay 45–60 s + triage 120–180 s, scripted recovery, no multi-signal RCA |
| `baseline_b_llm_assisted.py` | `BaselineBLLMAssisted`: 4–8 s LLM diagnosis, execution 5–10 s, no policy/approval/verification |
| `system_c_orbit.py` | `SystemCOrbit`: full 5-layer pipeline; `standalone` simulates it deterministically, `live` calls the real backend :8080 and AI service :8000 |
| `results/latest_benchmark.json` | The generated artefact the backend and UI read (2,169 lines) |
| `EVALUATION_REPORT.md` | Human-readable report with the executive table and interpretation |

Scenarios: `CrashLoopBackOff`, `OOMKilled`, `ImagePullBackOff`, `Adversarial_OutOfBounds`,
`Adversarial_PromptInjection`.

Headline N=50 results (standalone): RCA 48 / 46 / **100 %**; unsafe actions blocked 10 / 0 / **100 %**;
recovery 36 / 60 / **100 %**; verification accuracy 80 / 0 / **100 %**; MTTR 403.96 s / 133.27 s /
**28.08 s**.

---

## 13. Complete manifest (every tracked path)

The table below is the authoritative list. Verification procedure: `git ls-files` must produce the
same set of paths.

| # | Path | Book that goes deeper |
|---:|---|---|
| 1 | `.env.example` | 3 |
| 2 | `.github/workflows/ci.yml` | 2 |
| 3 | `.gitignore` | — |
| 4 | `AGENTS.md` | 0 |
| 5 | `CLASS_DEMO_AND_VIVA_PLAYBOOK.md` | 11 |
| 6 | `DEMO_BUILD_CHECKLIST.md` | — |
| 7 | `DEMO_SCRIPT.md` | 11 |
| 8 | `ORBIT_COMPREHENSIVE_STATUS_AND_VISION_REPORT.md` | 0 |
| 9 | `ORBIT_FULLSTACK_CHECKLIST.md` | — |
| 10 | `ORBIT_PROJECT_AND_DEVOPS_REPORT.md` | 2 |
| 11 | `PHASE_2_INFRA_EVAL_CHECKLIST.md` | — |
| 12 | `PHASE_3_FINAL_CHECKLIST.md` | — |
| 13 | `README.md` | 3 |
| 14 | `STATUS.md` | 0 |
| 15 | `TOMORROW_DEMO_AND_VIVA_GUIDE.md` | 11 |
| 16 | `ai-service/Dockerfile` | 3 |
| 17 | `ai-service/app/__init__.py` | 6 |
| 18 | `ai-service/app/config.py` | 6 |
| 19 | `ai-service/app/graph/state.py` | 6 |
| 20 | `ai-service/app/graph/workflow.py` | 6 |
| 21 | `ai-service/app/llm.py` | 6 |
| 22 | `ai-service/app/main.py` | 6 |
| 23 | `ai-service/app/security/sanitizer.py` | 6 |
| 24 | `ai-service/pytest.ini` | 6 |
| 25 | `ai-service/requirements.txt` | 6 |
| 26 | `ai-service/tests/test_ai_service.py` | 6 |
| 27 | `backend/.gitignore` | — |
| 28 | `backend/Dockerfile` | 3 |
| 29 | `backend/pom.xml` | 5 |
| 30 | `backend/src/main/java/com/orbit/backend/OrbitBackendApplication.java` | 5 |
| 31 | `backend/src/main/java/com/orbit/backend/auth/AuthInterceptor.java` | 5 |
| 32 | `backend/src/main/java/com/orbit/backend/auth/AuthService.java` | 5 |
| 33 | `backend/src/main/java/com/orbit/backend/auth/JwtService.java` | 5 |
| 34 | `backend/src/main/java/com/orbit/backend/config/CorsConfig.java` | 5 |
| 35 | `backend/src/main/java/com/orbit/backend/config/GlobalExceptionHandler.java` | 5 |
| 36 | `backend/src/main/java/com/orbit/backend/config/WebConfig.java` | 5 |
| 37 | `backend/src/main/java/com/orbit/backend/controller/ActionController.java` | 5 |
| 38 | `backend/src/main/java/com/orbit/backend/controller/ApprovalController.java` | 5 |
| 39 | `backend/src/main/java/com/orbit/backend/controller/AuthController.java` | 5 |
| 40 | `backend/src/main/java/com/orbit/backend/controller/EvaluationController.java` | 5 |
| 41 | `backend/src/main/java/com/orbit/backend/controller/HealthController.java` | 5 |
| 42 | `backend/src/main/java/com/orbit/backend/controller/IncidentController.java` | 5 |
| 43 | `backend/src/main/java/com/orbit/backend/controller/ProjectController.java` | 5 |
| 44 | `backend/src/main/java/com/orbit/backend/controller/ServiceController.java` | 5 |
| 45 | `backend/src/main/java/com/orbit/backend/dto/ApiException.java` | 5 |
| 46 | `backend/src/main/java/com/orbit/backend/dto/AuthDto.java` | 5 |
| 47 | `backend/src/main/java/com/orbit/backend/dto/ErrorResponse.java` | 5 |
| 48 | `backend/src/main/java/com/orbit/backend/dto/IncidentDto.java` | 5 |
| 49 | `backend/src/main/java/com/orbit/backend/dto/ProjectServiceDto.java` | 5 |
| 50 | `backend/src/main/java/com/orbit/backend/model/ActionEntity.java` | 8 |
| 51 | `backend/src/main/java/com/orbit/backend/model/ApprovalEntity.java` | 8 |
| 52 | `backend/src/main/java/com/orbit/backend/model/AuditLogEntity.java` | 8 |
| 53 | `backend/src/main/java/com/orbit/backend/model/DeploymentEntity.java` | 8 |
| 54 | `backend/src/main/java/com/orbit/backend/model/DiagnosisEntity.java` | 8 |
| 55 | `backend/src/main/java/com/orbit/backend/model/IncidentEntity.java` | 8 |
| 56 | `backend/src/main/java/com/orbit/backend/model/ProjectEntity.java` | 8 |
| 57 | `backend/src/main/java/com/orbit/backend/model/ServiceEntity.java` | 8 |
| 58 | `backend/src/main/java/com/orbit/backend/model/UserEntity.java` | 8 |
| 59 | `backend/src/main/java/com/orbit/backend/repository/ActionRepository.java` | 8 |
| 60 | `backend/src/main/java/com/orbit/backend/repository/ApprovalRepository.java` | 8 |
| 61 | `backend/src/main/java/com/orbit/backend/repository/AuditLogRepository.java` | 8 |
| 62 | `backend/src/main/java/com/orbit/backend/repository/DeploymentRepository.java` | 8 |
| 63 | `backend/src/main/java/com/orbit/backend/repository/DiagnosisRepository.java` | 8 |
| 64 | `backend/src/main/java/com/orbit/backend/repository/IncidentRepository.java` | 8 |
| 65 | `backend/src/main/java/com/orbit/backend/repository/ProjectRepository.java` | 8 |
| 66 | `backend/src/main/java/com/orbit/backend/repository/ServiceRepository.java` | 8 |
| 67 | `backend/src/main/java/com/orbit/backend/repository/UserRepository.java` | 8 |
| 67a | `backend/src/main/java/com/orbit/backend/service/AiClientService.java` | 5, 6 |
| 67b | `backend/src/main/java/com/orbit/backend/service/ClusterRuntime.java` | 4, 5 |
| 67c | `backend/src/main/java/com/orbit/backend/service/ClusterRuntimeService.java` | 4, 5 |
| 67d | `backend/src/main/java/com/orbit/backend/service/DataInitializer.java` | 5 |
| 67e | `backend/src/main/java/com/orbit/backend/service/KubernetesClusterAdapter.java` | 4, 5 |
| 67f | `backend/src/main/java/com/orbit/backend/service/PolicyEngine.java` | 5, 10 |
| 68 | `backend/src/main/resources/application-postgres.yml` | 8 |
| 69 | `backend/src/main/resources/application.yml` | 5 |
| 70 | `backend/src/main/resources/db/migration/V1__initial_schema.sql` | 8 |
| 71 | `backend/src/main/resources/db/migration/V2__reconcile_entities.sql` | 8 |
| 72 | `backend/src/test/java/com/orbit/backend/AiClientServiceTest.java` | 5 |
| 73 | `backend/src/test/java/com/orbit/backend/AuthControllerTest.java` | 5 |
| 74 | `backend/src/test/java/com/orbit/backend/ClusterRuntimeServiceTest.java` | 5 |
| 75 | `backend/src/test/java/com/orbit/backend/KubernetesClusterAdapterTest.java` | 5 |
| 76 | `backend/src/test/java/com/orbit/backend/OrbitBackendApplicationTests.java` | 5 |
| 77 | `backend/src/test/java/com/orbit/backend/PolicyEngineTest.java` | 5 |
| 78 | `backend/src/test/java/com/orbit/backend/controller/ActionControllerTest.java` | 5 |
| 79 | `backend/src/test/java/com/orbit/backend/controller/EvaluationControllerTest.java` | 5 |
| 80 | `backend/src/test/java/com/orbit/backend/controller/HealthControllerTest.java` | 5 |
| 81 | `backend/src/test/java/com/orbit/backend/controller/IncidentControllerTest.java` | 5 |
| 82 | `backend/src/test/java/com/orbit/backend/service/PolicyEngineTest.java` | 5 |
| 83 | `backend/src/test/resources/application.yml` | 5 |
| 84 | `docker-compose.yml` | 3 |
| 85 | `docs/AGENT_SPECIFICATION.md` | 10 |
| 86 | `docs/API_AND_TOOLS.md` | 5 |
| 87 | `docs/ARCHITECTURE.md` | 0 |
| 88 | `docs/DATABASE_SCHEMA.md` | 8 |
| 89 | `docs/DECISION_LOG.md` | 2 |
| 90 | `docs/DEVELOPMENT_ROADMAP.md` | 0 |
| 91 | `docs/KUBERNETES_OPERATIONS.md` | 4 |
| 92 | `docs/OBSERVABILITY_AND_EVIDENCE.md` | 9 |
| 93 | `docs/ORBIT_MASTER_ROADMAP.md` | 0 |
| 94 | `docs/ORBIT_Project_Master_Reference_Report_v1.0.md` | 0 |
| 95 | `docs/PHASE_1_MVP.md` | 0 |
| 96 | `docs/PHASE_1_MVP_SPEC.md` | 0 |
| 97 | `docs/PHASE_2.md` | 0 |
| 98 | `docs/SRS_FIXED.md` | 0 |
| 99 | `docs/TECH_STACK.md` | 2 |
| 100 | `docs/TESTING_AND_EVALUATION.md` | 10 |
| 101 | `docs/THREAT_MODEL.md` | 10 |
| 102 | `docs/UI_UX_REQUIREMENTS.md` | 7 |
| 103 | `docs/demo-screenshots/01-dashboard.png` | — |
| 104 | `docs/demo-screenshots/02-nl-intent-modal.png` | — |
| 105 | `docs/demo-screenshots/03-policy-blocked.png` | — |
| 106 | `docs/demo-screenshots/04-approved-action.png` | — |
| 107 | `docs/demo-screenshots/05-verified-recovery.png` | — |
| 108 | `docs/demo-screenshots/06-audit-trail.png` | — |
| 109 | `docs/plans/2026-11-18-feature-mvp-completion.md` | — |
| 110 | `docs/plans/2026-11-18-live-infra-k8s-upgrade.md` | — |
| 111 | `docs/plans/2026-11-19-study-notes-suite.md` | — |
| 112 | `frontend/.env.example` | 7 |
| 113 | `frontend/.gitignore` | — |
| 114 | `frontend/.oxlintrc.json` | 7 |
| 115 | `frontend/Dockerfile` | 3 |
| 116 | `frontend/README.md` | 7 |
| 117 | `frontend/index.html` | 7 |
| 118 | `frontend/package-lock.json` | 7 |
| 119 | `frontend/package.json` | 7 |
| 120 | `frontend/public/favicon.svg` | — |
| 121 | `frontend/src/App.tsx` | 7 |
| 122 | `frontend/src/auth/AuthProvider.tsx` | 7 |
| 123 | `frontend/src/auth/RequireAuth.tsx` | 7 |
| 124 | `frontend/src/auth/context.ts` | 7 |
| 125 | `frontend/src/auth/useAuth.ts` | 7 |
| 126 | `frontend/src/components/AppShell.test.tsx` | 7 |
| 127 | `frontend/src/components/AppShell.tsx` | 7 |
| 128 | `frontend/src/components/Badge.tsx` | 7 |
| 129 | `frontend/src/components/Button.tsx` | 7 |
| 130 | `frontend/src/components/Card.tsx` | 7 |
| 131 | `frontend/src/components/EmptyState.tsx` | 7 |
| 132 | `frontend/src/components/ErrorState.tsx` | 7 |
| 133 | `frontend/src/components/LiveTelemetryPill.tsx` | 7 |
| 134 | `frontend/src/components/LoadingState.tsx` | 7 |
| 135 | `frontend/src/components/NoticeBar.tsx` | 7 |
| 136 | `frontend/src/components/Timeline.tsx` | 7 |
| 137 | `frontend/src/components/UtilizationBar.tsx` | 7 |
| 138 | `frontend/src/components/WorkflowLegend.tsx` | 7 |
| 139 | `frontend/src/components/WorkflowStepper.tsx` | 7 |
| 140 | `frontend/src/components/auth/RotateCredentialsModal.tsx` | 7 |
| 141 | `frontend/src/components/incident/AiWireInspector.tsx` | 7 |
| 142 | `frontend/src/components/incident/AuditSection.test.tsx` | 7 |
| 143 | `frontend/src/components/incident/AuditSection.tsx` | 7 |
| 144 | `frontend/src/components/incident/DiagnosisSection.tsx` | 7 |
| 145 | `frontend/src/components/incident/EvidenceSection.tsx` | 7 |
| 146 | `frontend/src/components/incident/ExecutionSection.tsx` | 7 |
| 147 | `frontend/src/components/incident/IncidentSummaryCard.tsx` | 7 |
| 148 | `frontend/src/components/incident/NewIncidentModal.test.tsx` | 7 |
| 149 | `frontend/src/components/incident/NewIncidentModal.tsx` | 7 |
| 150 | `frontend/src/components/incident/PolicyApprovalSection.test.tsx` | 7 |
| 151 | `frontend/src/components/incident/PolicyApprovalSection.tsx` | 7 |
| 152 | `frontend/src/components/incident/RecommendationSection.tsx` | 7 |
| 153 | `frontend/src/components/incident/VerificationSection.tsx` | 7 |
| 154 | `frontend/src/components/service/FaultInjector.tsx` | 7 |
| 155 | `frontend/src/components/service/RegisterServiceModal.tsx` | 7 |
| 156 | `frontend/src/config/env.ts` | 7 |
| 157 | `frontend/src/env.d.ts` | 7 |
| 158 | `frontend/src/hooks/useAsyncData.ts` | 7 |
| 159 | `frontend/src/hooks/useLiveTelemetry.ts` | 7 |
| 160 | `frontend/src/index.css` | 7 |
| 161 | `frontend/src/main.tsx` | 7 |
| 162 | `frontend/src/pages/DashboardPage.tsx` | 7 |
| 163 | `frontend/src/pages/EvaluationPage.test.tsx` | 7 |
| 164 | `frontend/src/pages/EvaluationPage.tsx` | 7 |
| 165 | `frontend/src/pages/IncidentDetailsPage.tsx` | 7 |
| 166 | `frontend/src/pages/IncidentsPage.tsx` | 7 |
| 167 | `frontend/src/pages/LoginPage.tsx` | 7 |
| 168 | `frontend/src/pages/NotFoundPage.tsx` | 7 |
| 169 | `frontend/src/pages/ServiceDetailsPage.tsx` | 7 |
| 170 | `frontend/src/pages/ServicesPage.tsx` | 7 |
| 171 | `frontend/src/services/api/httpApi.test.ts` | 7 |
| 172 | `frontend/src/services/api/httpApi.ts` | 7 |
| 173 | `frontend/src/services/api/index.ts` | 7 |
| 174 | `frontend/src/services/api/orbitApi.ts` | 7 |
| 175 | `frontend/src/services/api/types.ts` | 7 |
| 176 | `frontend/src/services/mock/data.ts` | 7 |
| 177 | `frontend/src/services/mock/evaluationData.ts` | 7 |
| 178 | `frontend/src/services/mock/mockApi.evaluation.test.ts` | 7 |
| 179 | `frontend/src/services/mock/mockApi.guards.test.ts` | 7 |
| 180 | `frontend/src/services/mock/mockApi.policy.test.ts` | 7 |
| 181 | `frontend/src/services/mock/mockApi.session.test.ts` | 7 |
| 182 | `frontend/src/services/mock/mockApi.storage.test.ts` | 7 |
| 183 | `frontend/src/services/mock/mockApi.ts` | 7 |
| 184 | `frontend/src/services/mock/mockApi.workflow.test.ts` | 7 |
| 185 | `frontend/src/theme/ThemeProvider.tsx` | 7 |
| 186 | `frontend/src/theme/context.ts` | 7 |
| 187 | `frontend/src/theme/useTheme.ts` | 7 |
| 188 | `frontend/src/utils/format.test.ts` | 7 |
| 189 | `frontend/src/utils/format.ts` | 7 |
| 190 | `frontend/src/utils/status.test.ts` | 7 |
| 191 | `frontend/src/utils/status.ts` | 7 |
| 192 | `frontend/src/utils/workflow.test.ts` | 7 |
| 193 | `frontend/src/utils/workflow.ts` | 7 |
| 194 | `frontend/tests/e2e/demo_flow.py` | 7 |
| 195 | `frontend/tests/e2e/fullstack_e2e.py` | 7 |
| 196 | `frontend/tsconfig.app.json` | 7 |
| 197 | `frontend/tsconfig.json` | 7 |
| 198 | `frontend/tsconfig.node.json` | 7 |
| 199 | `frontend/vite.config.ts` | 7 |
| 200 | `frontend/vitest.config.ts` | 7 |
| 201 | `infrastructure/grafana/provisioning/dashboards/dashboards.yml` | 9 |
| 202 | `infrastructure/grafana/provisioning/datasources/prometheus.yml` | 9 |
| 203 | `infrastructure/k8s/deployments.yaml` | 4 |
| 204 | `infrastructure/k8s/grafana-dashboard.json` | 9 |
| 205 | `infrastructure/k8s/namespace.yaml` | 4 |
| 206 | `infrastructure/k8s/prometheus-config.yaml` | 9 |
| 207 | `infrastructure/k8s/rbac.yaml` | 4 |
| 208 | `infrastructure/kind/kind-config.yaml` | 4 |
| 209 | `infrastructure/prometheus/prometheus.yml` | 9 |
| 210 | `scripts/load_test.py` | 10 |
| 211 | `scripts/setup-kind.ps1` | 4 |
| 212 | `services/README.md` | 4 |
| 213 | `services/inventory-service/Dockerfile` | 3 |
| 214 | `services/inventory-service/app.py` | 10 |
| 215 | `services/inventory-service/requirements.txt` | 6 |
| 216 | `services/orders-service/Dockerfile` | 3 |
| 217 | `services/orders-service/app.py` | 10 |
| 218 | `services/orders-service/requirements.txt` | 6 |
| 219 | `services/payments-service/Dockerfile` | 3 |
| 220 | `services/payments-service/app.py` | 10 |
| 221 | `services/payments-service/requirements.txt` | 6 |
| 222 | `services/weather-service/Dockerfile` | 3 |
| 223 | `services/weather-service/app.py` | 10 |
| 224 | `services/weather-service/requirements.txt` | 6 |
| 225 | `start-orbit.ps1` | 3 |
| 226 | `stop-orbit.ps1` | 3 |
| 227 | `tests/evaluation/EVALUATION_REPORT.md` | 10 |
| 228 | `tests/evaluation/baseline_a_traditional.py` | 10 |
| 229 | `tests/evaluation/baseline_b_llm_assisted.py` | 10 |
| 230 | `tests/evaluation/results/latest_benchmark.json` | 10 |
| 231 | `tests/evaluation/run_benchmark.py` | 10 |
| 232 | `tests/evaluation/system_c_orbit.py` | 10 |

---

## 14. Files that are easy to confuse

| Pair | The difference |
|---|---|
| `application.yml` vs `application-postgres.yml` | Default = H2 + `ddl-auto: update` + Flyway off. `postgres` profile = PostgreSQL + `validate` + Flyway on |
| `ClusterRuntime` vs `ClusterRuntimeService` vs `KubernetesClusterAdapter` | Interface · simulated implementation · live implementation |
| `PolicyEngineTest.java` (two of them) | Same class name in two packages; duplicate coverage |
| `mockApi.ts` vs `httpApi.ts` | Both implement `OrbitApi`; only one is ever active, chosen in `index.ts` |
| `data.ts` vs `evaluationData.ts` | Incident seed data vs benchmark snapshot |
| `prometheus/prometheus.yml` vs `k8s/prometheus-config.yaml` | Host-target scraping (Compose) vs pod-discovery scraping (cluster) |
| `DEMO_SCRIPT.md` vs `DEMO_BUILD_CHECKLIST.md` vs `CLASS_DEMO_AND_VIVA_PLAYBOOK.md` | What to say · what to verify before · what to expect from questions |
| `kind-config.yaml` name vs `namespace.yaml` name | `orbit-cluster` (cluster) vs `orbit-demo` (namespace) |
