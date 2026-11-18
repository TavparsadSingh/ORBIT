# AGENTS.md — ORBIT Development Instructions

## Project Identity

ORBIT is a Kubernetes-focused Agentic DevOps research prototype. It implements a controlled, evidence-grounded, human-approved end-to-end workflow for diagnosing and recovering from selected Kubernetes failures. This is a semester-long academic project (8–12 weeks).

Full specification lives in `docs/`. This file defines how to work on the project.

## Core Principles

1. **Working system before feature count** — a reliable closed loop matters more than many features.
2. **MVP before expansion** — Phase 1 scope is frozen. Future features go to Phase 2.
3. **Evidence-based engineering** — every diagnosis must reference collected evidence.
4. **Safety before autonomy** — the system must fail closed at the infrastructure boundary.
5. **Small, testable changes** — make logically isolated changes that can be verified.
6. **Do not silently change frozen decisions** — see `docs/DECISION_LOG.md` (30 frozen decisions).

## Architecture Rules

The system follows a 5-layer model:

```
Intent → Evidence → Reasoning → Control → Verification
```

### Critical Boundaries

- **Reasoning is not authorization, and authorization is not execution.**
- The AI agent diagnoses and recommends. It NEVER executes infrastructure changes.
- All mutations pass through: Validation → Risk Classification → Policy → Human Approval → Controlled Tool → Kubernetes.
- The frontend must NEVER directly access Kubernetes or PostgreSQL.
- The AI must NEVER have unrestricted shell or Kubernetes access.
- Only 3 allow-listed tools exist: `restart_service`, `rollback_deployment`, `scale_service`.
- PostgreSQL is the control-plane database. It is NOT a telemetry store (Prometheus = metrics, K8s = state/events, Logging = logs).
- Every mutation must be followed by fresh post-action verification.

### Component Responsibilities

| Component | Responsibility |
|---|---|
| React Frontend | Operator UI. No direct infrastructure access. |
| Spring Boot Backend | Control plane. Auth, API, policy, approval, audit, DB. |
| Python AI Service | Diagnosis and recommendation. No execution authority. |
| Controlled Tool Layer | Validated Kubernetes operations only. |
| Kubernetes | Target infrastructure. |

## Technology Rules

| Layer | Technology |
|---|---|
| Frontend | React + TypeScript |
| Backend | Java 21 + Spring Boot |
| AI Service | Python + FastAPI + LangGraph |
| Database | PostgreSQL |
| Containers | Docker |
| Orchestration | Local Kubernetes (Kind or Minikube) |
| Observability | Prometheus + Grafana |
| CI/CD | GitHub Actions |
| API | REST + JSON at `/api/v1` |

Do not introduce new technologies without recording a decision in `docs/DECISION_LOG.md`.

## AI Agent Development Rules

### Before Changing Code

1. Read `AGENTS.md` (this file).
2. Read `STATUS.md` to understand current state.
3. Read the relevant `docs/` file(s) for the task domain.
4. Inspect existing code before modifying it.
5. Understand the current task in context.

### While Implementing

- Make small, logically isolated changes.
- Do not add speculative features or abstractions.
- Do not create unnecessary files.
- Preserve existing architecture and patterns.
- Follow existing code conventions.
- Do not bypass policy, approval, or verification boundaries.
- Do not treat telemetry as authorization.

### After Making Changes

1. Test the changes where appropriate.
2. Record what was actually changed (not what was planned).
3. Record what was verified (not what was assumed).
4. Record remaining issues.
5. Update `STATUS.md` with current state.
6. Clearly identify the next recommended task.

**Never claim work was completed if it was not actually implemented and verified.**

## Safety Rules

The agent must NEVER introduce:

- Unrestricted shell execution
- Unrestricted Kubernetes access
- Unrestricted infrastructure creation
- Autonomous security/IAM changes
- Unsafe destructive operations
- Bypassing of policy, approval, or verification
- Direct AI-to-Kubernetes credential exposure
- Arbitrary `kubectl` command execution

The system must **fail closed**: if validation, authorization, policy, approval, or verification is uncertain → STOP.

## Documentation Rules

Do NOT duplicate the documentation set into `AGENTS.md` or `STATUS.md`.

Consult the relevant document for each task:

| Task Area | Document |
|---|---|
| Architecture questions | `docs/ARCHITECTURE.md` |
| Scope/MVP questions | `docs/PHASE_1_MVP_SPEC.md` |
| Requirements | `docs/SRS_FIXED.md` |
| Technology choices | `docs/TECH_STACK.md` |
| Data model | `docs/DATABASE_SCHEMA.md` |
| API/tool contracts | `docs/API_AND_TOOLS.md` |
| AI agent behavior | `docs/AGENT_SPECIFICATION.md` |
| Security/threats | `docs/THREAT_MODEL.md` |
| Testing/evaluation | `docs/TESTING_AND_EVALUATION.md` |
| Frontend/UI | `docs/UI_UX_REQUIREMENTS.md` |
| K8s operations | `docs/KUBERNETES_OPERATIONS.md` |
| Observability/evidence | `docs/OBSERVABILITY_AND_EVIDENCE.md` |
| Implementation sequence | `docs/DEVELOPMENT_ROADMAP.md` |
| Frozen decisions | `docs/DECISION_LOG.md` |
| Phase 2 planning | `docs/PHASE_2.md` |
| Master roadmap | `docs/ORBIT_MASTER_ROADMAP.md` |

## Testing Expectations

- Unit tests for business logic, validation, policy decisions.
- Integration tests for service-to-service communication.
- Safety tests for the infrastructure boundary (prompt injection, approval bypass, invalid parameters).
- End-to-end tests for the complete workflow on local Kubernetes.
- See `docs/TESTING_AND_EVALUATION.md` for full test plan.

## STATUS.md Update Requirement

Every AI agent MUST update `STATUS.md` after completing meaningful work. The update must be concise — current state only, not a diary. Git provides detailed history; `STATUS.md` provides the operational snapshot.
