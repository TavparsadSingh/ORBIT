# ORBIT Implementation vs. Specification

**Review date:** 2026-11-26  
**Review basis:** Source code and configuration are treated as factual; project specifications describe intended behavior.  
**Scope:** Application, deployment, and evaluation implementation against the principal Phase 1 specifications. `docs/` was read only and was not modified.

## Executive summary

ORBIT has a substantial end-to-end prototype: React operator workflow, Spring control plane, Python/LangGraph diagnosis service, policy and approval checks, allow-listed actions, audit records, Kubernetes adapter, evidence gathering, verification, container manifests, CI workflow, and evaluation harness are present in source.

The primary gap is the default operating mode. The backend selects an in-memory simulated cluster unless the `k8s` profile is explicitly enabled. Application persistence defaults to file-backed H2, while the intended PostgreSQL/Flyway setup is a separate profile. The checked-in defaults therefore support a demo loop, but do not by themselves establish the specified live Kubernetes + PostgreSQL MVP.

The implementation is best described as a **working prototype with a simulated default and opt-in live adapters**. Meaningful safety controls exist, but current test counts and live operation could not be independently re-verified in this environment.

## What the code actually implements

| Area | Observed implementation |
|---|---|
| Frontend | React + TypeScript application with API abstraction, operator pages, incident workflow, approvals, evaluation UI, and mock API/tests. The real API client calls Spring `/api/v1` routes. |
| Control plane | Spring Boot REST backend with authentication, role checks for approval, incident/action/approval/audit entities, deterministic policy validation, and service-to-AI HTTP integration. |
| AI | FastAPI service with intent/diagnosis endpoints, four sequential LangGraph nodes, structured Ollama output where available, deterministic fallback, allow-listed recommendations, and a telemetry sanitizer. |
| Action boundary | Execution checks blocked policy and approved action state, then dispatches restart, rollback, or scale through `ClusterRuntime`. Kubernetes commands use argument arrays and bounded operation/time limits. |
| Runtime modes | `ClusterRuntimeService` is the default (`@Primary`, `@Profile("!k8s")`) and maintains simulated workload state. `KubernetesClusterAdapter` is selected by the `k8s` profile and issues bounded `kubectl` calls. |
| Evidence and verification | Simulated mode returns generated state/evidence. Live adapter gathers pods, events, logs, rollout history and optional Prometheus metrics; verification checks deployment generation/availability and pod readiness, returning `SUCCESS`, `FAILED`, or `INCONCLUSIVE`. |
| Storage | Default `application.yml` uses file-backed H2, Hibernate `ddl-auto: update`, and Flyway disabled. A separate PostgreSQL config enables Flyway and `ddl-auto: validate`. |
| Deployment/observability | Compose defines PostgreSQL, backend, AI, frontend, Prometheus and Grafana. Kubernetes manifests include demo workloads and namespace-scoped RBAC. Prometheus has Compose host-service scrape targets and separate Kubernetes configuration. |
| Evaluation | Harness supports `standalone` simulation and `live` HTTP mode. The checked-in latest result is from standalone evaluation (50 trials per system across five scenarios). |

## Comparison with intended Phase 1

### Present and substantially aligned

- Code models the user-to-backend-to-AI-to-policy/approval-to-action workflow.
- AI is separate from Kubernetes execution; the backend owns the action path.
- The three declared remediation types are implemented, with replica bounds and rollback revision checks in policy code.
- Approval and role checks are server-side, and execution requires an approved action.
- Live Kubernetes access is constrained to a namespace and bounded operations; RBAC excludes secrets and `pods/exec`.
- Diagnosis output includes evidence references, and the AI input path sanitizes suspicious telemetry.
- Action verification is separate; the live adapter does not report success when the cluster cannot be read.
- The repository includes unit tests and a GitHub Actions workflow for Python, Java, frontend, and infrastructure checks.

### Material gaps between intent and delivered behavior

1. **Live Kubernetes is not the default runtime.** The ordinary Spring profile selects the in-memory simulator. A successful default demo therefore does not demonstrate real cluster observation or mutation. Live operation requires deliberate profile, cluster, `kubectl`, namespace, workload registration, and credential setup.

2. **Live workload discovery is incomplete.** `KubernetesClusterAdapter` keeps a `workloadCache`; `getAllWorkloads()` and `getWorkload()` read that cache, and registration populates it. The adapter queries live state for evidence and verification, but the inspected code does not build its service inventory from Kubernetes discovery. Existing cluster workloads are not automatically surfaced through that cache.

3. **PostgreSQL is configured but not the normal persistence path.** Default backend config uses H2 and disables Flyway. A separate PostgreSQL config exists, but Compose sets connection variables without activating the `postgres` profile in its shown configuration. The declared PostgreSQL/migration architecture is an available configuration path, not the checked-in default runtime.

4. **Evidence quality varies by runtime.** Live collection uses Kubernetes sources and optional Prometheus metrics. Simulated evidence is generated in Java. Prometheus collection may degrade with warnings; verification currently relies on deployment/pod readiness and reports metric/application states as labels rather than requiring fresh application-health or metric measurements for success.

5. **Live evaluation can silently become simulated evaluation.** In `SystemCOrbit.evaluate_scenario`, any exception in `live` mode is caught and execution falls through to `_evaluate_standalone`. A run requested as live can therefore produce synthetic results without clearly failing. Always interpret result metadata; the checked-in latest result says `standalone`.

6. **Evaluation results do not establish live end-to-end operation.** The latest result/report uses deterministic standalone trials. The harness has a live path, but it was not run in this review.

7. **Security configuration needs deployment discipline.** Default H2 configuration contains a fallback JWT signing secret. The PostgreSQL config also contains a literal secret despite a nearby comment saying it must be explicitly configured. These development defaults should not be treated as production-safe configuration.

8. **This review could not rerun tests.** Local execution was blocked because `python`, `mvnw.cmd`, and `npm` were unavailable. Counts in `STATUS.md` were not confirmed here.

## Verification performed

- Read root `AGENTS.md` and `STATUS.md`; consulted the Phase 1 architecture, MVP, SRS, API/tool, agent, threat, data, Kubernetes, observability, testing, technology, decision-log, and roadmap specifications.
- Traced backend runtime profile selection, data source/Flyway configuration, approval/execution guards, live evidence/verification paths, AI workflow/sanitizer, frontend API client, Compose/Kubernetes configuration, CI workflow, and evaluation mode handling.
- Attempted the existing Python, Java, and frontend test commands. All were unavailable at process startup (`python`, `mvnw.cmd`, and `npm` were not recognized); no passing result is claimed.
- Did not run a cluster, Docker Compose, or live benchmark.
- Did not modify files under `docs/`.

## Recommended next work

1. Make the intended demo/deployment mode explicit and ensure its launch path activates PostgreSQL and the live Kubernetes adapter when claiming live operation.
2. Make live evaluation fail clearly when dependencies are unavailable; do not report standalone fallback data as a live run.
3. Decide whether ORBIT seeds/registers workloads or discovers them from Kubernetes, then align implementation and demo evidence.
4. Verify PostgreSQL migrations, live evidence collection, all three bounded operations, approval rejection paths, and fresh post-action verification against Kind.
5. Re-run Python, Maven, frontend, lint/build, and CI checks in an environment with the project toolchains installed, then update operational claims from those results.

## Specification references consulted

`docs/ARCHITECTURE.md`, `docs/PHASE_1_MVP_SPEC.md`, `docs/SRS_FIXED.md`, `docs/API_AND_TOOLS.md`, `docs/AGENT_SPECIFICATION.md`, `docs/THREAT_MODEL.md`, `docs/DATABASE_SCHEMA.md`, `docs/KUBERNETES_OPERATIONS.md`, `docs/OBSERVABILITY_AND_EVIDENCE.md`, `docs/TESTING_AND_EVALUATION.md`, `docs/TECH_STACK.md`, `docs/DECISION_LOG.md`, `docs/DEVELOPMENT_ROADMAP.md`, `docs/ORBIT_MASTER_ROADMAP.md`, and `docs/PHASE_2.md`.
