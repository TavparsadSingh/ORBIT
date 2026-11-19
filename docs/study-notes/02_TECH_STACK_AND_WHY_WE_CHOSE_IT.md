# Book 2 — Technology Stack and Why We Chose It

> **Purpose.** For every technology in the repository: the exact version that is actually present,
> the job it does, why it beat the alternatives, and the one sentence you should be able to say in a
> viva. Versions are read from the manifests, not from memory.
>
> **Rule for the viva.** Never say "latest". Say the version in the file and the reason it is pinned
> that way.

---

## 1. Stack at a glance

```
┌──────────────────────────────────────────────────────────────────────────────┐
│ UI         React 19.2 · TypeScript ~6.0 · Vite 8.3 · React Router 7.18       │
│            Vitest 5.0 · Testing Library · oxlint 1.81 · Node 22 · Nginx 1.27 │
├──────────────────────────────────────────────────────────────────────────────┤
│ Control    Java 21 · Spring Boot 3.5.16 · Spring Data JPA · Hibernate        │
│ plane      jjwt 0.12.6 · spring-security-crypto (BCrypt) · Jackson          │
│            H2 (default profile) · PostgreSQL 17 (postgres profile) · Flyway  │
├──────────────────────────────────────────────────────────────────────────────┤
│ AI         Python 3.12 · FastAPI ≥0.115 · Uvicorn ≥0.30 · Pydantic ≥2.7      │
│            LangGraph ≥0.2 · langchain-core ≥0.3 · langchain-ollama ≥1.1      │
│            httpx ≥0.27 · Ollama · qwen2.5-coder:7b                           │
├──────────────────────────────────────────────────────────────────────────────┤
│ Runtime    Docker · Docker Compose · Kind (Kubernetes) · kubectl v1.31.4      │
├──────────────────────────────────────────────────────────────────────────────┤
│ Observe    Prometheus v2.54.1 · Grafana 11.2.0 · K8s events · app logs       │
├──────────────────────────────────────────────────────────────────────────────┤
│ CI         GitHub Actions · PowerShell 7 (local launchers)                    │
└──────────────────────────────────────────────────────────────────────────────┘
```

---

## 2. Version table (the one to memorise)

| Technology | Version actually in the repo | Where it is declared |
|---|---|---|
| Java | **21** | `backend/pom.xml` `<java.version>21</java.version>` |
| Spring Boot | **3.5.16** | `backend/pom.xml` parent |
| Maven (build image) | **3.9.9** + Temurin 21 | `backend/Dockerfile` `maven:3.9.9-eclipse-temurin-21-alpine` |
| Java runtime (container) | Temurin **21 JRE** Alpine | `backend/Dockerfile` `eclipse-temurin:21-jre-alpine` |
| jjwt | **0.12.6** | `backend/pom.xml` (api / impl / jackson) |
| PostgreSQL | **17** (`postgres:17-alpine`) | `docker-compose.yml` |
| H2 | Spring Boot-managed | `backend/pom.xml` (runtime) |
| Flyway | Spring Boot-managed (`flyway-core` + `flyway-database-postgresql`) | `backend/pom.xml` |
| Python | **3.12** (`python:3.12-slim`) | `ai-service/Dockerfile`, `services/*/Dockerfile` |
| FastAPI | **≥0.115.0** | `ai-service/requirements.txt` |
| Uvicorn | **≥0.30.0** | `ai-service/requirements.txt` |
| Pydantic | **≥2.7.0** | `ai-service/requirements.txt` |
| LangGraph | **≥0.2.0** | `ai-service/requirements.txt` |
| langchain-core | **≥0.3.0** | `ai-service/requirements.txt` |
| langchain-ollama | **≥1.1.0** | `ai-service/requirements.txt` |
| httpx | **≥0.27.0** | `ai-service/requirements.txt` |
| pytest / pytest-asyncio | **≥8.0.0** / **≥0.23.0** | `ai-service/requirements.txt` |
| Ollama model | **`qwen2.5-coder:7b`** | `ai-service/app/config.py`, Dockerfiles, `docker-compose.yml` |
| Node (build image) | **22** (`node:22-alpine`) | `frontend/Dockerfile` |
| React / React DOM | **^19.2.8** | `frontend/package.json` |
| React Router | **^7.18.4** | `frontend/package.json` |
| TypeScript | **~6.0.2** | `frontend/package.json` |
| Vite | **^8.3.0** | `frontend/package.json` |
| Vitest | **^5.0.3** | `frontend/package.json` |
| jsdom | **^30.1.2** | `frontend/package.json` |
| oxlint | **^1.81.0** | `frontend/package.json` |
| @vitejs/plugin-react | **^6.1.1** | `frontend/package.json` |
| Testing Library | **@testing-library/react ^16.3.3**, **dom ^10.4.2** | `frontend/package.json` |
| @types/node / react / react-dom | **^24.13.3** / **^19.2.18** / **^19.2.7** | `frontend/package.json` |
| Nginx | **1.27-alpine** | `frontend/Dockerfile` |
| Prometheus | **v2.54.1** | `docker-compose.yml` |
| Grafana | **11.2.0** | `docker-compose.yml` |
| kubectl (baked into backend image) | **v1.31.4** | `backend/Dockerfile` `ARG KUBECTL_VERSION` |
| Kind cluster | `orbit-cluster`, 3 nodes | `infrastructure/kind/kind-config.yaml` |
| Kubernetes namespace | `orbit-demo` | `infrastructure/k8s/namespace.yaml` |

### Pinning strategy (and how to defend it)

| Ecosystem | Policy | Why |
|---|---|---|
| Maven | Spring Boot BOM owns versions except jjwt | One coherent, tested dependency set; only jjwt is pinned because it is outside the BOM |
| pip | Floor constraints (`>=`) | The LangGraph/LangChain API moved fast during the project; floors allow security patches without a lock-file round trip |
| npm | Caret for runtime, tilde for TypeScript | Caret for bug-fix/minor upgrades; TypeScript is tilde because minor releases can change type-checking behaviour and break `tsc -b` |
| Docker images | Exact tags (`postgres:17-alpine`, `prom/prometheus:v2.54.1`, `grafana/grafana:11.2.0`, `nginx:1.27-alpine`) | A demo that changes under you on the day of the viva is a bad demo |
| Kubernetes | `imagePullPolicy: IfNotPresent` + `orbit/<svc>:v1.0.0` | Images are side-loaded by `setup-kind.ps1`, not pulled from a registry |

---

## 3. Java 21 + Spring Boot 3.5.16 (control plane)

**Role.** Owns authentication, the REST contract, persistence, policy evaluation, approval
bookkeeping, audit logging, and the only code path that can reach the cluster.

**Why Java 21**

1. Spring Boot 3.x requires Java 17+; 21 is the current LTS with virtual threads available.
2. Records, sealed types, and pattern matching (`instanceof Map<?,?> m`) make the DTO/mapping code
   short — you can see it in `EvaluationController.decorate` and `summarizeByScenario`.
3. A typed, statically compiled control plane is easier to audit than a dynamically typed one. For a
   safety-critical boundary, "the compiler checked it" is a real argument.

**Why Spring Boot**

1. **The boundary is explicit in the package layout.** `controller/`, `service/`, `repository/`,
   `model/` — a marker can point at a package and ask "what is allowed here?"
2. **Spring Data JPA removes ~all persistence boilerplate.** Nine interfaces, zero SQL in Java.
3. **`HandlerInterceptor` gives a single, readable auth gate** (`AuthInterceptor.preHandle`) instead
   of a filter chain assembled from annotated magic.
4. **First-class test support.** `spring-boot-starter-test` plus an H2 test profile means the whole
   control plane is testable with `mvn test`, no database and no cluster.

**Alternatives rejected**

| Alternative | Why not |
|---|---|
| Node/Express or NestJS backend | Would unify languages with the frontend but lose JPA, the mature transaction model, and the strongly typed domain the safety argument depends on |
| Django / FastAPI for the control plane too | Would collapse the two-brain split into one runtime, which destroys the "AI has no credentials" claim |
| Quarkus / Micronaut | Faster startup, but smaller ecosystem familiarity and no benefit at this scale |
| Plain servlets / JDBC | Maximum transparency, unacceptable development cost for 9 entities and 30 endpoints |
| Spring Security full starter | Powerful but opaque here; ORBIT needs the auth decision to be *visible in the repo* |

**Say this in the viva:** "Spring Boot is not there to be modern. It is there so that the only class
with a `kubectl` dependency is a single, reviewable service."

---

## 4. jjwt 0.12.6 + spring-security-crypto

**Role.** Stateless session: a signed JWT in an HttpOnly cookie; BCrypt for password storage.

**Why jjwt**

1. Explicit, readable token construction (`Jwts.builder().subject(id).claim("role", role).signWith(key).compact()`).
2. `Keys.hmacShaKeyFor` enforces the HS256 key-length rule at runtime — which is exactly why
   `JwtService` can fail closed on a short secret.
3. Three artefacts (`api`, `impl`, `jackson`) keep the compile-time surface minimal.

**Why `spring-security-crypto` alone**

- It provides `BCryptPasswordEncoder` **without** pulling in the servlet filter chain. ORBIT gets
  industry-standard hashing and keeps its own visible interceptor. Compare: the full starter would
  add a `SecurityFilterChain` whose defaults would silently fight the custom interceptor.

**Alternatives rejected:** `sessionId` + server-side session table (stateful, extra table, breaks the
stateless container story); OAuth2/OIDC (correct for production, enormous for a localhost prototype
with one seeded operator); `Paseto`/`nimbus-jose-jwt` (fine, but jjwt's API is the most legible).

**Known limitation to state:** there is no refresh-token rotation and no server-side revocation list.
Logout clears the cookie; a stolen token remains valid until expiry. For a Phase 1 prototype with a
single local operator this is acceptable; say so before the examiner does.

---

## 5. H2 (default) + PostgreSQL 17 (profile) + Flyway

**Role.** H2 keeps the three-process local demo zero-dependency. PostgreSQL is the "real" control
plane database. Flyway owns the schema in the PostgreSQL path.

**Why H2 by default**

- `start-orbit.ps1` must work on a marker's laptop with nothing installed but Java, Node, and Python.
- H2 runs in PostgreSQL compatibility mode (`MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE`), so the same
  JPA mappings work in both.
- A file DB (`./data/orbitdb`, `AUTO_SERVER=TRUE`) means state survives a backend restart, which is
  what makes a demo feel real.

**Why PostgreSQL 17 in Compose**

- Real `TIMESTAMP`, `UUID`, FK semantics and MVCC for the schema the evaluation describes — the
  approval→action→incident chain is a set of constraints, not documents.
- It is the database named in the spec, so the artefact matches the document.
- The `postgres` profile is the only place `ddl-auto: validate` and Flyway both run, which is what makes
  schema drift visible instead of silent.

**A correction worth stating plainly:** `V1` used `JSONB` for six payload columns and "H2's JSON support
is not equivalent" was part of the original rationale — but `V3` converts those columns to `TEXT` to
match the entity mappings, so the shipped schema does **not** use `JSONB` features. Do not claim GIN
indexing as a benefit; claim relational integrity, which is the argument that actually survives.

**Why Flyway**

- The schema is versioned in SQL a marker can read, not inferred from annotations.
- `V2` and `V3` are themselves teaching artefacts: they show that entity-first development drifted from
  `V1` twice — first in missing columns, then in column types — and had to be reconciled.
- Flyway refuses to start on a checksum mismatch, which prevents silent schema drift.

**The honest part (do not skip):** `application.yml` sets `flyway.enabled: false` and
`ddl-auto: update`. Flyway + `ddl-auto: validate` only happen under the `postgres` profile
(`application-postgres.yml`). `README.md` describes the PostgreSQL path as if it were the default.
State the difference plainly: *"the default demo path is H2/Hibernate; the production-shaped path is
PostgreSQL/Flyway, opt-in via the `postgres` profile."*

**Alternatives rejected:** MongoDB (no relational integrity for approval→action→incident chains);
SQLite (weaker concurrency/JSON); MySQL (no advantage, and JSONB is better); Liquibase (XML/YAML
migrations are less readable than plain SQL for a viva).

---

## 6. Python 3.12 + FastAPI + Uvicorn + Pydantic 2

**Role.** The AI service: three endpoints (`/ai/v1/health`, `/ai/v1/intent`, `/ai/v1/diagnose`), the
LangGraph workflow, the injection shield, and the Ollama client.

**Why FastAPI**

1. **Pydantic models *are* the contract.** `DiagnoseRequest`/`DiagnoseResponse` document the wire
   format and validate it at the edge, which is why the Java side can deserialize without defensive
   parsing everywhere.
2. **Automatic OpenAPI** at `/docs` — useful during development, harmless in the demo.
3. **Async-native** so the Ollama call does not block the health endpoint.

**Why Uvicorn** — the standard ASGI server for FastAPI; `--host 0.0.0.0 --port 8000` is the whole
deployment story.

**Why Pydantic 2** — Rust-backed validation is fast enough to sit in the request path, and
`model_json_schema` is what makes Ollama's *structured output* mode possible.

**Alternatives rejected:** Flask (no native async, no typed contracts); Django REST (ORM and admin
are dead weight for a stateless service); plain `http.server` (no validation, no docs); gRPC
(excellent for internal RPC, but the demo needs curl-able endpoints and browser-visible traces).

---

## 7. LangGraph ≥0.2 (+ langchain-core, langchain-ollama)

**Role.** The four-node diagnosis pipeline:
`parse_context → analyze_evidence → synthesize_diagnosis → plan_remediation`.

**Why LangGraph**

1. **The pipeline is a graph you can draw**, and each node's name appears in `agentTrace`, so the UI
   can show the operator exactly which stage produced which statement.
2. **State is explicit.** `graph/state.py` is a typed object, not hidden conversation memory. That
   matters for reproducibility: same evidence in, same trace shape out.
3. **Node boundaries are the natural place to put the sanitizer and the fallbacks.** Security and
   degradation are structural, not bolted on.

**Honest correction:** the graph is **linear** — four nodes, unconditional edges, no conditional
routing. If asked "where are the conditional edges?", the correct answer is "there are none; the
conditional behaviour lives inside the nodes as fallbacks, which keeps the trace deterministic."

**Why `langchain-ollama`** — the maintained integration with Ollama's structured-output mode; it
turns "ask a model for JSON" into "get a validated object or an exception you can fall back from".

**Alternatives rejected**

| Alternative | Why not |
|---|---|
| Raw `requests` + prompt engineering | No schema enforcement; you end up regex-scraping prose, which is exactly the failure mode ORBIT is arguing against |
| LangChain `AgentExecutor` with tools | Gives the model tool-calling authority — the opposite of the design goal |
| AutoGen / CrewAI multi-agent | Multi-agent debate adds nondeterminism and cannot be justified for a 4-step pipeline |
| A fine-tuned classifier | Better accuracy ceiling, far worse transparency and far higher cost for a semester project |
| Hosted LLM API | Sends cluster telemetry off-machine and adds a network dependency to the demo |

---

## 8. Ollama + qwen2.5-coder:7b

**Role.** Local inference. `OLLAMA_BASE_URL` defaults to `http://localhost:11434`; containers reach
the host via `host.docker.internal:11434`.

**Why Ollama**

1. **No data leaves the machine.** The evidence bundle contains pod names, log lines, and namespace
   detail — shipping that to a cloud API is a data-governance problem a marker will notice.
2. **No API key, no cost, no rate limit.** The evaluation runs 150 trials; a paid API would make the
   benchmark itself an experiment in quota management.
3. **Deterministic-enough for a demo** with a fixed model tag and a 25-second timeout.

**Why `qwen2.5-coder:7b`**

- 7B runs on a laptop GPU/CPU without quantisation gymnastics.
- The "coder" variant is stronger on structured/log-shaped input, which is most of the evidence.
- Fixed tag ⇒ fixed behaviour across runs, which the benchmark needs.

**Alternatives rejected:** Llama 3 8B (fine, but weaker on structured output in testing); Mistral 7B
(smaller context discipline); 70B models (unrunnable on the target hardware); hosted GPT/Claude
(data egress, cost, dependency).

**Known limitation to state:** a 7B local model will occasionally produce a low-quality or
schema-invalid diagnosis. That is *why* there is a fallback path and *why* the output is a proposal,
not an action.

---

## 9. React 19 + TypeScript ~6.0 + Vite 8

**Role.** The operator console: dashboard, services, incidents, the incident closed-loop screen, and
the evaluation lab.

**Why React**

1. The incident screen is a composition of ~10 sections over one aggregate object — component
   composition with a single `useAsyncData` reload is the natural fit.
2. Huge ecosystem for accessible primitives and testing.
3. The team already knew it; a semester project is not the place to learn a framework and a domain
   at once.

**Why TypeScript**

- `services/api/types.ts` is the executable form of `docs/API_AND_TOOLS.md`. The compiler catches
  contract drift between the UI and the backend DTOs — which is the single most common bug class in a
  three-runtime system.
- Discriminated unions (`IncidentState`, `ActionState`, `VerificationStatus`) make impossible states
  hard to render.

**Why Vite**

- Sub-second HMR; `server.host: '0.0.0.0'` so health checks on `127.0.0.1` work inside containers.
- `VITE_*` inlining at build time makes the mock/real switch a pure build parameter.
- `vite build` output is static files that Nginx serves with SPA fallback — no Node in production.

**Alternatives rejected**

| Alternative | Why not |
|---|---|
| Next.js | SSR and routing server add a second backend; ORBIT already has one |
| Angular | Heavier, more ceremony, no benefit here |
| Vue/Svelte | Perfectly capable; team familiarity decided it |
| Redux / Zustand | The state is server-derived plus two small contexts (auth, theme); a store would be indirection |
| Tailwind | `index.css` (1,596 lines) is a deliberate, readable design-token system; utility soup would obscure the UI spec mapping |
| plain JS | Loses the contract-checking that `types.ts` provides |

---

## 10. React Router 7.18

**Role.** Six real routes plus `*` → `NotFoundPage`; `RequireAuth` wraps the shell.

**Why:** the routing table *is* the UI specification (`UI_UX_REQUIREMENTS.md §3`). `App.tsx` can be
read in 44 lines and compared against the doc. Nested routes give the `AppShell` + `<Outlet/>`
pattern for free.

**Alternative rejected:** a single-page tab switch. It would hide deep links, which the demo needs
(`/incidents/INC-001` must be shareable and reloadable).

**Gotcha:** the Nginx config must have `try_files $uri $uri/ /index.html`, otherwise a reload on
`/incidents/INC-001` returns 404. It does.

---

## 11. Vitest 5 + Testing Library + jsdom + oxlint

**Role.** Frontend tests: utils (`format`, `status`, `workflow`), the API layer (`httpApi`), the mock
API's guards/policy/session/storage/workflow/evaluation behaviour, and three components.

**Why Vitest:** it reuses the Vite config and transform pipeline, so there is no second bundler
config to drift. `environment: 'node'` with explicit `jsdom` where needed, and `env: { TZ: 'UTC' }`
to make date assertions deterministic.

**Why Testing Library:** tests assert what the operator sees ("Approve" button, comment box), not
component internals. That is the right level for a UI whose job is to *not* imply authorization.

**Why oxlint over ESLint:** dramatically faster, zero-config for this codebase, and `npm run lint`
runs in CI without a plugin-resolution rabbit hole.

---

## 12. Docker + Docker Compose

**Role.** Six services on one bridge network (`orbit-network`), two named volumes.

**Why Docker:** the three runtimes have incompatible native dependencies. Containerising each one
makes "works on my machine" a non-argument, and makes the Compose file the deployment document.

**Why Compose (not Kubernetes) for the control plane:** Kubernetes is the *target* infrastructure.
Running the control plane inside the cluster it manages would conflate the thing being observed with
the thing observing it, and would make the demo depend on the cluster being healthy. Compose keeps
the observer outside the observed.

**Alternatives rejected:** running everything on the host (irreproducible); Helm chart for the whole
stack (a chart for six services is ceremony, and it would put the control plane in-cluster);
Podman-only (fine, but Docker is what the marker will have).

---

## 13. Kind + kubectl v1.31.4 + least-privilege RBAC

**Role.** Real Kubernetes target: `orbit-cluster` with 1 control-plane + 2 workers, workloads in
`orbit-demo`, reached by the backend through `kubectl` when the `k8s` profile is active.

**Why Kind over Minikube**

1. Nodes are containers, so startup is seconds and teardown is `kind delete cluster`.
2. Multi-node is trivial (`nodes:` list), which the RBAC/label story needs.
3. `kind load docker-image` side-loads the four demo images without a registry.
4. It runs cleanly alongside Docker Compose on the same Docker engine.

**Why kubectl instead of the Kubernetes Java client**

- **Auditability.** `ProcessBuilder("kubectl", "get", "pods", "-n", ns, "-o", "json")` with an argv
  array is readable and provably shell-free. A client library hides the request in an object graph.
- **The RBAC story stays honest.** kubectl uses the mounted kubeconfig's service account, so the
  Role in `rbac.yaml` is the real limit.
- **Failure modes are legible.** A non-zero exit code and stderr are exactly what you want to log.

**Why RBAC is namespace-scoped:** a `ClusterRole` would let a compromised control plane read other
namespaces. `rbac.yaml` declares `Role` + `RoleBinding`, grants read on pods/logs/events and mutate on
deployments, and **omits** `delete`, `pods/exec`, `pods/attach`, `secrets`, nodes, and namespaces.

**Alternatives rejected:** Minikube (heavier VM story on Windows), k3d/k3s (viable, Kind's multi-node
config is simpler), client-go (opaque), Helm for the demo workloads (four plain manifests are easier
to read), `kubectl apply -f` with generated YAML at runtime (would give the AI indirect YAML
authorship — a boundary violation).

---

## 14. Prometheus v2.54.1 + Grafana 11.2.0

**Role.** Prometheus scrapes `/metrics` from the four demo services (5 s interval) and answers the
backend's post-action queries; Grafana renders the provisioned dashboard.

**Why Prometheus**

- The demo services already emit Prometheus text format 0.0.4 (`/metrics`), so the contract is one
  HTTP endpoint.
- Pull-based scraping means the *observer* decides what to collect — the services cannot push
  arbitrary data into the control plane.
- `promql` gives the verification step a numeric predicate (`ready replicas`, `restart rate`,
  `error rate`) instead of a vibe.

**Why Grafana**

- Provisioning-as-code (`datasources/prometheus.yml`, `dashboards/dashboards.yml`) means the
  dashboard is in git, not in someone's browser profile.
- The same `grafana-dashboard.json` ships to Compose and to Kubernetes.

**Alternatives rejected:** ELK (log-centric, heavy, and ORBIT already reads logs through the K8s
API); Datadog/New Relic (SaaS, data egress, cost); a hand-rolled metrics table in PostgreSQL (the
exact anti-pattern the architecture forbids); VictoriaMetrics (fine, unnecessary).

---

## 15. GitHub Actions

**Role.** Three independent jobs (Python, Java, Node) on push/PR to `main`.

**Why:** each runtime is validated in its own toolchain with no shared services. No job needs a
cluster, a database, or a model, which is what makes the pipeline fast and hermetic. The workflow
file doubles as the "how to test this repo" document.

**Alternatives rejected:** Jenkins (self-hosted maintenance), GitLab CI (the repo lives on GitHub),
a single monolithic job (slower, and one failure hides the other two).

---

## 16. PowerShell 7 launchers

**Role.** `start-orbit.ps1`, `stop-orbit.ps1`, `scripts/setup-kind.ps1`.

**Why:** the development environment is Windows. Background jobs (`Start-Job`/`Stop-Job`) give a
one-command bring-up with health polling, and `setup-kind.ps1` can drive `kind`, `docker`, and
`kubectl` in one idempotent script.

**Limitation:** not cross-platform. Linux/macOS users fall back to the documented `docker compose`
and `kind` commands. Say this before it is asked.

---

## 17. What was deliberately *not* added

| Not used | Why not |
|---|---|
| Message queue (Kafka/Rabbit) | The loop is synchronous and human-gated; a queue would add a failure mode with no benefit |
| Redis | No cache need; sessions are stateless JWTs |
| Terraform / Pulumi | The target is one local Kind cluster, not cloud infrastructure |
| Helm / ArgoCD | No continuous deployment target; the artefacts are demo manifests |
| A vector database / RAG | Evidence is a bounded JSON bundle, not a corpus. Retrieval would add nondeterminism |
| An agent framework with tool-calling | Directly contradicts the "AI has no execution authority" invariant |
| Microservice mesh / service discovery | Six containers on one bridge network do not need it |
| A second AI model for "consensus" | Doubles cost and latency to hide, not fix, single-model variance |

Every one of these is a decision you can defend in one sentence: *"it would add a failure mode or an
authority we deliberately do not want."*

---

## 18. One-line answers

- **Java + Spring Boot:** the boundary where irreversible things happen should be statically typed,
  transactional, and boring.
- **Python + FastAPI:** the reasoning layer should be fast to iterate and must have no credentials.
- **LangGraph:** the pipeline must be a graph the operator can see, not a conversation the operator
  must trust.
- **Ollama:** telemetry never leaves the machine.
- **PostgreSQL:** decisions are relational; telemetry is not.
- **React + TypeScript:** the API contract is enforced by the compiler, not by hope.
- **Docker Compose:** the observer stays outside the observed.
- **Kind:** the target must be real Kubernetes, but reproducible in seconds.
- **Prometheus + Grafana:** verification needs numbers, not impressions.
- **GitHub Actions:** three runtimes, three jobs, no shared state, no excuses.
