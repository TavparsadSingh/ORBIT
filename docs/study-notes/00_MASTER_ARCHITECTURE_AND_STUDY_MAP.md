# Book 0 — Master Architecture and Study Map

> **Scope.** This is the entry point to the twelve-book ORBIT study set. It gives you the whole
> system on one page: what ORBIT is, how the pieces are wired, which port is which, where state
> lives, and the order in which to read the remaining books.
>
> **Grounding rule.** Everything here is derived from the tracked source tree
> (`git ls-files`, 237 files at the time of writing). Where the code contradicts `STATUS.md` or the
> `docs/` specification set, this book states the code's behaviour and marks the contradiction
> explicitly.

---

## 1. What ORBIT is

ORBIT is a Kubernetes-focused **agentic DevOps research prototype**. It runs a controlled,
evidence-grounded, human-approved workflow for diagnosing and recovering from three selected
Kubernetes failures:

| Failure | Cluster signature | Recovery tool |
|---|---|---|
| `CrashLoopBackOff` | restart count climbing, liveness failing | `restart_service` or `rollback_deployment` |
| `OOMKilled` | exit code 137, memory limit exceeded | `scale_service` |
| `ImagePullBackOff` | image not pullable, no ready pods | `rollback_deployment` |

The project's claim is not "AI can fix Kubernetes". It is narrower and defensible:

> **A language model can participate in infrastructure recovery without being trusted to perform it,
> because evidence, authorisation, execution and verification are four separate mechanisms.**

Five layers express that claim:

```
Intent → Evidence → Reasoning → Control → Verification
```

| Layer | Question it answers | Owner |
|---|---|---|
| **Intent** | What does the operator want? | React UI + `/ai/v1/intent` |
| **Evidence** | What is actually true in the cluster? | `KubernetesClusterAdapter` |
| **Reasoning** | What is probably wrong, and what might fix it? | Python AI service (LangGraph) |
| **Control** | May this specific action happen? | `PolicyEngine` + human approval + bounded tool |
| **Verification** | Did it actually work? | Fresh cluster reads → three-valued verdict |

---

## 2. The two-brain split

The single most important structural decision: **the reasoner cannot act**.

```
┌───────────────────────────────────────────────────────────────────────────────────┐
│                              OPERATOR (browser)                                   │
│                         React 19 + TypeScript + Vite                              │
│                      http://localhost:5173  (dev)  /  :80 (built)                 │
└───────────────────────────────┬───────────────────────────────────────────────────┘
                                │  REST /api/v1  (cookie ORBIT_TOKEN)
                                ▼
┌───────────────────────────────────────────────────────────────────────────────────┐
│                        CONTROL PLANE — Java 21 / Spring Boot 3.5.16               │
│                              http://localhost:8080                                │
│                                                                                   │
│  AuthInterceptor ──► Controller ──► PolicyEngine ──► Approval ──► ActionController│
│                                          │                              │         │
│                                          ▼                              ▼         │
│                                   JPA / Hibernate              ClusterRuntime      │
│                                          │                      (interface)        │
│                                          ▼                              │         │
│                                   PostgreSQL / H2                       │         │
│                                                                         │         │
│  ★ This process is the ONLY holder of Kubernetes credentials ★          │         │
└───────────────────────────────┬───────────────────────────────────┬─────┼─────────┘
                                │ HTTP (evidence in, proposal out)   │     │ kubectl
                                ▼                                   │     ▼
┌──────────────────────────────────────────────────┐                │  ┌──────────────────┐
│        REASONING — Python 3.12 / FastAPI          │                │  │  KIND CLUSTER    │
│              http://localhost:8000                │                │  │  orbit-cluster   │
│                                                   │                │  │  namespace       │
│  /ai/v1/health   /ai/v1/intent   /ai/v1/diagnose  │                │  │  orbit-demo      │
│                                                   │                │  │                  │
│  LangGraph: parse_context → analyze_evidence →    │                │  │  4 Deployments   │
│             synthesize_diagnosis → plan_remedy    │                │  │  4 Services      │
│                                                   │                │  │  RBAC Role       │
│  sanitizer.py   ← prompt-injection shield         │                │  └────────┬─────────┘
│                                                   │                │           │ /metrics
│  ★ NO database credentials                        │                │           ▼
│  ★ NO Kubernetes credentials                      │                │  ┌──────────────────┐
│  ★ NO kubectl binary                              │                │  │   PROMETHEUS     │
└───────────────────────┬───────────────────────────┘                │  │   :9090          │
                        │ HTTP to :11434                             │  └────────┬─────────┘
                        ▼                                            │           │
                 ┌──────────────┐                                    │           ▼
                 │    OLLAMA    │  qwen2.5-coder:7b                  │  ┌──────────────────┐
                 │   :11434     │  (host machine)                    │  │    GRAFANA       │
                 └──────────────┘                                    │  │    :3000         │
                                                                     │  └──────────────────┘
```

### Why two brains instead of one monolith

1. **Authority separation is structural, not prompt-based.** The Python service has no database
   credentials, no Kubernetes credentials and no `kubectl`. Even a fully compromised model process can
   only return JSON.
2. **Different failure modes, different blast radii.** An Ollama timeout degrades diagnosis quality
   inside the AI service (`modelUsed = "fallback-rules"`); it does not touch authentication, approvals
   or the audit log. If the AI service is entirely unreachable, the backend **fails closed** with
   `503 AI_SERVICE_UNAVAILABLE` (`SEC-11`) rather than inventing a diagnosis.
3. **Different ecosystems.** Spring gives the control plane a typed, transactional, widely-audited
   substrate; Python gives the reasoning layer LangGraph, LangChain and Ollama. Forcing either into the
   other's runtime would cost more than the boundary does.
4. **Auditability.** A marker can point at one process and say "this is where irreversible things
   happen" — and at another and say "this one cannot do anything".

---

## 3. The canonical closed loop

Nine stages, five HTTP calls from the UI, one mutation, one verification.

```
 ┌──────────────┐
 │   OPERATOR   │
 └──────┬───────┘
        │ 1. create incident (service, failure type, description)
        ▼
 ┌──────────────────────────────┐
 │  BACKEND                     │
 │  POST /incidents             │─────► incidents row, status=OPEN
 │                              │─────► audit: INCIDENT_CREATED
 │  POST /incidents/{id}/evidence│
 │     └─► ClusterRuntime       │
 │         gatherEvidenceBundle │─────► pods, events, logs, rollout, metrics
 │                              │─────► status=INVESTIGATING
 │                              │─────► audit: EVIDENCE_COLLECTED
 │  POST /incidents/{id}/diagnosis
 │     └─► AiClientService ─────┼─────► AI SERVICE
 │                              │         parse_context
 │                              │         analyze_evidence
 │                              │         synthesize_diagnosis
 │                              │         plan_remediation
 │                              │◄───── {category, confidence, refs, proposal}
 │                              │─────► diagnoses row, status=DIAGNOSED
 │                              │─────► audit: DIAGNOSIS_COMPLETED
 │  POST /incidents/{id}/recommendation
 │     └─► PolicyEngine         │─────► PASSED | BLOCKED (+ reason)
 │                              │─────► actions row, approvals row
 │                              │─────► status=PENDING_APPROVAL
 │                              │─────► audit: RECOMMENDATION_CREATED
 └──────────────┬───────────────┘
                │ 2. operator reviews evidence, policy reason, parameters
                ▼
 ┌──────────────────────────────┐
 │  POST /approvals/{id}/approve│─────► decision=APPROVED, decided_by=<user>
 │  (OPERATOR / ADMIN only)     │─────► action.status=APPROVED
 │                              │─────► audit: ACTION_APPROVED
 └──────────────┬───────────────┘
                │ 3. execute
                ▼
 ┌──────────────────────────────┐
 │  POST /actions/{id}/execute  │
 │    guard: policyStatus != BLOCKED   (403 ACTION_NOT_ALLOWED)
 │    guard: status == APPROVED        (403 APPROVAL_REQUIRED)
 │    └─► ClusterRuntime        │─────► kubectl rollout restart | undo | scale
 │                              │─────► action.status=EXECUTED
 │                              │─────► audit: ACTION_EXECUTED
 └──────────────┬───────────────┘
                │ 4. verify (fresh reads, never the stored bundle)
                ▼
 ┌──────────────────────────────┐
 │  POST /actions/{id}/verify   │
 │    guard: status == EXECUTED        (409 ACTION_NOT_EXECUTED)
 │    └─► kubectl get deployment/pods  │
 │        generation vs observedGeneration
 │        availableReplicas / updatedReplicas
 │        pod Ready + container ready  │
 └──────────────┬───────────────┘
                │
      ┌─────────┼──────────┐
      ▼         ▼          ▼
  SUCCESS    FAILED   INCONCLUSIVE
      │         │          │
  RESOLVED   FAILED   INCONCLUSIVE      audit: VERIFICATION_COMPLETED
```

**The rule that makes this a loop and not a pipeline:** nothing after stage 4 is assumed. Verification
reads the cluster again, and a `FAILED`/`INCONCLUSIVE` verdict is a real, recorded outcome — not an
error to be retried automatically (`SEC-12`).

---

## 4. Port and network topology

### 4.1 The port table

| Port | Process | Protocol | Where it runs | Purpose |
|---:|---|---|---|---|
| **5173** | Vite dev server **or** Nginx | HTTP | host / container | Operator UI (dev HMR; the built image also listens here) |
| **80** | Nginx | HTTP | container | Built UI, same origin as the `/api/` proxy |
| **8080** | Spring Boot | HTTP | container | Control-plane REST API at `/api/v1` |
| **8000** | FastAPI | HTTP | container | AI service at `/ai/v1` |
| **11434** | Ollama | HTTP | **host** | Model server (`/api/tags`, chat completions) |
| **5432** | PostgreSQL 17 | TCP | container | Control-plane database `orbit` |
| **9090** | Prometheus | HTTP | container | Scrape target status, PromQL API |
| **3000** | Grafana | HTTP | container | Provisioned dashboards (`admin` / `orbit`) |
| **8000–8003** | Demo services (FastAPI) | HTTP | **host** | `orders`, `payments`, `inventory`, `weather` |
| **6443** | Kind API server | HTTPS | container→host | `kubectl` endpoint for `orbit-cluster` |

### 4.2 Topology diagram

```
                        ┌─────────────────────────────┐
   browser ────────────►│  frontend                    │
   :5173 or :80         │  Vite dev  |  Nginx :80/:5173 │
                        └──────┬──────────────┬────────┘
                               │ /api/        │ /ai/ (debug only)
                               ▼              ▼
                        ┌────────────┐  ┌──────────────┐
                        │ backend    │  │ ai-service    │
                        │ :8080      │  │ :8000         │
                        └──┬───┬───┬─┘  └──────┬───────┘
             jdbc:5432     │   │   │           │ :11434
                           │   │   └───────────┼──────────► host.docker.internal:11434 (Ollama)
                           ▼   │               │
                   ┌───────────┴──┐            │
                   │ postgres     │            │
                   │ :5432        │            │
                   └──────────────┘            │
                                               │
   ┌───────────────┐   scrape :8000-8003       │
   │ prometheus    │◄──────────────────────────┼──── host demo services
   │ :9090         │                           │
   └──────┬────────┘                           │
          │                                    │
          ▼                                    │
   ┌───────────────┐                           │
   │ grafana :3000 │                           │
   └───────────────┘                           │
                                               │
   ┌───────────────────────────────────────────┴──────────────┐
   │  Kind cluster "orbit-cluster"  (Docker containers as nodes)│
   │  namespace: orbit-demo                                     │
   │    Deployment orders-service    (2 replicas)               │
   │    Deployment payments-service  (2 replicas)               │
   │    Deployment inventory-service (2 replicas)               │
   │    Deployment weather-service   (1 replica)                │
   │    ServiceAccount orbit-controller-sa + Role (no delete)   │
   └────────────────────────────────────────────────────────────┘
                          ▲
                          │ kubectl (argv-only, 8 s timeout)
                          │ kubeconfig mounted read-only
                          └── backend container
```

### 4.3 Three “localhosts”, and one naming trap

| Context | `localhost` means |
|---|---|
| Host browser / host Python | the host machine |
| Inside the `ai-service` container | the `ai-service` container itself |
| Inside the `backend` container | the `backend` container itself |

That is why `OLLAMA_BASE_URL` is `http://host.docker.internal:11434` inside containers and
`http://localhost:11434` on the host.

**Naming precision:** the cluster is `orbit-cluster`; `orbit-demo` is the **namespace**. There is no
"orbit-demo cluster". Say it correctly once and the examiner stops probing.

**A real port contention to know about:** Compose publishes the AI service on host `8000`, and the
Prometheus Compose config scrapes `host.docker.internal:8000–8003` for the four demo services. Host
`8000` is therefore contended: if `ai-service` is up, the orders demo service must be started on a
different port (and the scrape target adjusted), or the two must not run simultaneously on `8000`.
This is a genuine configuration wrinkle, not a documentation slip — mention it if asked about running
everything at once.

---

## 5. Trust boundaries

```
 ┌────────────────────────────────────────────────────────────────────────┐
 │ TB1  Browser → Backend                                                 │
 │      Unauthenticated except /auth/login, /health.                      │
 │      Enforced by: AuthInterceptor on /api/v1/** (JWT cookie or Bearer)  │
 ├────────────────────────────────────────────────────────────────────────┤
 │ TB2  Backend → AI service                                              │
 │      No credentials. Evidence in, proposal out. Request is data.       │
 │      Enforced by: AiClientService (HTTP only, 3 s connect / 30 s read) │
 ├────────────────────────────────────────────────────────────────────────┤
 │ TB3  AI service → Ollama                                               │
 │      Local HTTP, no key, no egress.                                    │
 │      Enforced by: OLLAMA_BASE_URL + 25 s generation timeout            │
 ├────────────────────────────────────────────────────────────────────────┤
 │ TB4  Backend → Kubernetes                                             │
 │      The ONLY mutation path. argv-only kubectl, namespace-scoped Role. │
 │      Enforced by: KubernetesClusterAdapter (@Profile("k8s")) + RBAC    │
 ├────────────────────────────────────────────────────────────────────────┤
 │ TB5  Backend → PostgreSQL / H2                                        │
 │      Decisions only, never telemetry.                                  │
 │      Enforced by: JPA entities, Flyway migrations                      │
 └────────────────────────────────────────────────────────────────────────┘
```

**The four things that must never move across a boundary**

| Thing | Never goes to | Why |
|---|---|---|
| Kubernetes credentials | AI service | Would make prompt injection into cluster access |
| Database credentials | AI service | Would make the reasoner able to write approvals |
| JWT secret | frontend | Would let a client mint tokens |
| Raw model text | `ProcessBuilder` | Would make the model an execution channel |

---

## 6. Component responsibilities

| Component | Technology | Owns | Must never |
|---|---|---|---|
| React frontend | React 19 + TS + Vite | Rendering, routing, operator input | Touch Kubernetes or PostgreSQL directly |
| Spring Boot backend | Java 21, Spring Boot 3.5.16 | Auth, API, policy, approval, audit, persistence | Let the UI be the enforcement point |
| Python AI service | FastAPI + LangGraph | Diagnosis, recommendation, injection shielding | Hold credentials, execute anything |
| Controlled tool layer | `KubernetesClusterAdapter` | Three allow-listed kubectl operations | Accept a command string, or unbounded parameters |
| Kubernetes | Kind `orbit-cluster` | The target workloads | Be modified outside the tool layer |
| Prometheus / Grafana | v2.54.1 / 11.2.0 | Metrics and dashboards | Store decisions |
| PostgreSQL / H2 | 17 / embedded | Decisions and audit | Store telemetry |

---

## 7. Data ownership (the boundary people get wrong)

| Data | Lives in | Not in |
|---|---|---|
| Users, roles, password hashes | PostgreSQL / H2 (`users`) | — |
| Services and deployments (declared) | PostgreSQL / H2 | — |
| Incidents, diagnoses, actions, approvals | PostgreSQL / H2 | Prometheus |
| Audit trail | PostgreSQL / H2 (`audit_logs`) | log files |
| Metric samples | Prometheus TSDB | PostgreSQL |
| Pod phases, events | Kubernetes API (live) + evidence snapshot | Prometheus |
| Container logs | Container runtime, read via `kubectl logs` | PostgreSQL |
| Live deployment status | Kubernetes API (read at verification) | cached in Java |

**Why the snapshot exists at all:** the evidence bundle is stored once, as JSON, so the diagnosis is
reproducible and the approver sees exactly what the model saw. Verification deliberately uses *new*
reads, so "before" and "after" can never be confused.

---

## 8. Repository map

```
ORBIT/
├── AGENTS.md                  dev rules for AI agents
├── STATUS.md                  current operational state
├── README.md                  how to run everything
├── docker-compose.yml         6 services: postgres, backend, ai, frontend, prometheus, grafana
├── backend/                   Java 21 / Spring Boot control plane
│   ├── src/main/java/com/orbit/backend/
│   │   ├── auth/              JwtService, AuthInterceptor
│   │   ├── config/            CorsConfig, WebConfig
│   │   ├── controller/        8 controllers (auth, project, service, incident, approval, action,
│   │   │                      evaluation, health)
│   │   ├── dto/               IncidentDto, ApiException, request/response records
│   │   ├── model/             9 JPA entities
│   │   ├── repository/        9 Spring Data interfaces
│   │   └── service/           PolicyEngine, ClusterRuntime(+Service), KubernetesClusterAdapter,
│   │                          AiClientService, DataInitializer
│   └── src/main/resources/
│       ├── application.yml            H2 default profile
│       ├── application-postgres.yml   PostgreSQL + Flyway profile
│       └── db/migration/              V1, V2, V3
├── ai-service/                Python 3.12 / FastAPI
│   └── app/
│       ├── main.py            3 endpoints
│       ├── config.py          env + model config
│       ├── llm.py             Ollama client, structured output, schemas
│       ├── graph/             state.py, workflow.py (4 nodes, linear)
│       └── security/          sanitizer.py
├── frontend/                  React 19 + TS + Vite
│   └── src/
│       ├── App.tsx            routing table = UI spec
│       ├── pages/             7 pages
│       ├── components/        primitives + incident/ + service/ + auth/
│       ├── services/api/      types.ts, httpApi.ts, mockApi.ts, index.ts (the seam)
│       ├── hooks/             useAsyncData, useLiveTelemetry
│       └── utils/             format, status, workflow
├── services/                  4 demo microservices (orders, payments, inventory, weather)
├── infrastructure/
│   ├── kind/kind-config.yaml  orbit-cluster, 3 nodes
│   ├── k8s/                   namespace, deployments, rbac, prometheus-config, grafana dashboard
│   ├── prometheus/            Compose scrape config
│   └── grafana/provisioning/  datasource + dashboard provider
├── scripts/                   setup-kind, start-orbit, stop-orbit, load_test
├── tests/evaluation/          baselines A/B, system C, benchmark results, report
└── docs/                      specification set (this study-notes folder is a superset for revision)
```

---

## 9. Recommended study order

The books are numbered for reading, not for writing. Read them in this order:

### Pass 1 — the shape (≈2 hours)

| Order | Book | Why now |
|---:|---|---|
| 1 | **00 (this)** | One page of architecture and vocabulary |
| 2 | **01** | Every file, so nothing later is unfamiliar |
| 3 | **10** | The concepts the viva is actually about |

### Pass 2 — the technologies (≈6 hours, one book per sitting)

| Order | Book | Focus |
|---:|---|---|
| 4 | **05** Spring Boot + security | The chokepoint: auth → policy → approval → execute → verify |
| 5 | **06** FastAPI + LangGraph + Ollama | The reasoning brain, its fallbacks, and its shield |
| 6 | **08** PostgreSQL + Flyway | What is stored, what is not, and why |
| 7 | **04** Kubernetes + Kind | The target, the RBAC, the four verbs |
| 8 | **09** Prometheus + Grafana | Evidence and verification as numbers |
| 9 | **03** Docker + Compose | How it all starts, and how it fails to start |
| 10 | **07** React + TypeScript + Vite | The operator console and the API seam |
| 11 | **02** Tech stack | Versions, alternatives, one-line justifications |

### Pass 3 — the defence (≈2 hours)

| Order | Book | Focus |
|---:|---|---|
| 12 | **11** Viva Q&A bank | Rehearse the answers, then read the proofs |

### If you only have one hour

Read in this exact order: **00 §2–§5** (two brains, loop, ports, trust boundaries) → **11** Q17, Q22,
Q25, Q35, Q43, Q56–Q58 → **10 §22** (the limitations register). That is the load-bearing 20 % of the
material.

---

## 10. Glossary

| Term | Meaning in ORBIT |
|---|---|
| **Action** | A proposed remediation (type + bounded parameters) awaiting policy/approval |
| **Adapter** | `KubernetesClusterAdapter`, the only real-cluster `ClusterRuntime` implementation |
| **Approval** | A human decision row bound to one action, with identity and comment |
| **Audit log** | Append-only record of every state change in the loop |
| **Bounded tool** | One of three allow-listed operations with validated parameters |
| **ClusterRuntime** | Interface with a simulated and a real implementation |
| **Evidence bundle** | Structured snapshot: pods, events, logs, rollout history, metrics, warnings |
| **Evidence reference** | A path such as `kubernetes.pods[0]` that grounds a diagnosis claim |
| **Fail closed** | On uncertainty, refuse rather than proceed |
| **Grounded** | Every claim resolves to a specific evidence element |
| **INCONCLUSIVE** | Verification could not establish success or failure; not a synonym for failure |
| **PolicyEngine** | Pure, no-I/O allow-list and bounds evaluator |
| **Reasoning** | Model-produced diagnosis and proposal — never authorisation |
| **Verification** | Fresh post-action reads producing SUCCESS / FAILED / INCONCLUSIVE |
| **Shadow state** | The adapter's in-memory workload view, used when the cluster is unreachable |

---

## 11. Ten facts to memorise

| # | Fact |
|---:|---|
| 1 | Three tools: `restart_service`, `rollback_deployment`, `scale_service` — nothing else is representable |
| 2 | `scale_service` is bounded `1..5` in `PolicyEngine` **and** re-asserted in `KubernetesClusterAdapter` |
| 3 | Cluster `orbit-cluster` (Kind, 1 control-plane + 2 workers); namespace `orbit-demo` |
| 4 | RBAC `Role`: `get/list/watch` on pods, pods/log, events, services; `get/list/watch/patch` on deployments, replicasets; **no** delete, exec, attach, secrets |
| 5 | `execute` → 403 `ACTION_NOT_ALLOWED` if policy `BLOCKED`; 403 `APPROVAL_REQUIRED` if not `APPROVED` |
| 6 | `verify` → 409 `ACTION_NOT_EXECUTED` unless the action is `EXECUTED` |
| 7 | Verification is three-valued (`SUCCESS` / `FAILED` / `INCONCLUSIVE`) and defaults to `INCONCLUSIVE` |
| 8 | LangGraph is four linear nodes with **no** conditional edges; `modelUsed` is `ollama/qwen2.5-coder:7b` or `fallback-rules` |
| 9 | Default profile = H2 + `ddl-auto: update` + Flyway off; `postgres` profile = PostgreSQL + `validate` + Flyway on |
| 10 | Benchmark (N=50): RCA 48/46/100 %, unsafe blocked 10/0/100 %, recovery 36/60/100 %, MTTR 403.96/133.27/28.08 s |

---

## 12. How to run it

```powershell
# Full container stack
docker compose up --build -d
#   UI        http://localhost:5173  (and :80)
#   API       http://localhost:8080/api/v1/health
#   AI        http://localhost:8000/ai/v1/health
#   Grafana   http://localhost:3000   admin / orbit
#   Prometheus http://localhost:9090

# Local three-process mode (H2, no Docker services)
.\start-orbit.ps1

# Kubernetes target
.\scripts\setup-kind.ps1
kubectl -n orbit-demo get all
# then run the backend with SPRING_PROFILES_ACTIVE=k8s and a mounted kubeconfig
```

**First login:** the seeded operator is `operator` / `orbit`, with `mustChangeCredentials = true` — the
UI forces a rotation before any operational screen becomes reachable. That gate is server-side
(`AuthInterceptor`), not cosmetic.

---

## 13. Where the code and the documents disagree

Read these before quoting any `docs/` file as fact. Each is covered in depth in the book named.

| Claim in docs | Actual code | Detail |
|---|---|---|
| "Flyway creates the schema on first start" | Default profile has `flyway.enabled: false`, `ddl-auto: update` | Book 8 §6.3 |
| "PostgreSQL is the database" | Default is file-based H2; Compose runs Postgres through the default profile | Book 8 §7 |
| "V1 + V2 are the whole schema history" | `V3` aligns six `JSONB` columns with the entities' `TEXT` mappings | Book 8 §4.5, Book 11 Q48 |
| "Risk classification determines approval" | Risk is the constant `"MEDIUM"`; approval is always required | Book 10 §7 |
| "Scale and rollback are bounded" | Scale is `1..5`; rollback's upper bound is a `TODO` | Book 5 §8.2 |
| "The AI's proposal is re-validated at execution" | Policy runs at recommendation time only | Book 5 §9, Book 10 §22 L-1 |
| "Java falls back to a heuristic diagnosis" | It fails closed with `AI_SERVICE_UNAVAILABLE` | Book 6 §3.3 |
| "Events are filtered to the workload" | The filter's final clause admits every Deployment/Pod event | Book 9 §5, Book 10 §22 L-7 |

**Precedence order when two sources disagree:** source code → migrations → tests → `docs/` →
`STATUS.md`. That order is the one a marker can verify live.

**State of the working tree when these books were written.** Three fixes were present but not part of
this documentation commit: the Compose database was aligned to `orbit`/`orbit_user`, the
`server.servlet.context-path` was removed from `application-postgres.yml`, and
`V3__align_json_columns_with_entities.sql` was added. Books 8 and 11 describe the tree as it stands and
explain each fix, because the *failure* is the examinable part — but if you are reading a checkout that
predates them, the older behaviour is noted in the same places.
