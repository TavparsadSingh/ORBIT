# ORBIT — Decision Log

**Project:** ORBIT — Agentic AI-Powered DevOps Platform  
**Document:** Phase 1 Architecture and Scope Decision Log  
**Scope:** Phase 1 Semester MVP and Future Roadmap Decisions  
**Status:** ACTIVE REFERENCE

---

## 1. Purpose

This document records important ORBIT decisions and the reasoning behind them.

The purpose is to prevent repeated debates about already-settled design choices and to make future changes traceable.

A decision should be added when it materially affects:

```text
Architecture
Scope
Technology
Security
AI behavior
Infrastructure
Evaluation
Development workflow
```

This is a living record.

A later decision may supersede an earlier one, but the earlier decision should remain recorded.

---

# 2. Decision Status

Each decision uses one of these states:

```text
PROPOSED
ACCEPTED
FROZEN
SUPERSEDED
REJECTED
```

Phase 1 decisions marked **FROZEN** should not be changed casually.

---

# 3. Decision Format

Each important decision should record:

```text
Decision
Status
Date
Context
Options considered
Chosen approach
Reason
Impact
Future consideration
```

---

# 4. D001 — Build a Phase 1 MVP First

**Status:** FROZEN  
**Scope:** Phase 1

### Context

ORBIT is intended to become a larger Agentic DevOps platform, but the semester implementation window is approximately 8–12 weeks and also includes learning the required technologies.

### Decision

Build a deliberately bounded Phase 1 MVP first.

The primary Phase 1 workflow is:

```text
Deploy
 ↓
Observe
 ↓
Diagnose
 ↓
Recommend
 ↓
Policy / Risk
 ↓
Human Approval
 ↓
Recover
 ↓
Verify
```

### Reason

A smaller complete workflow is more valuable than many incomplete features.

### Impact

The semester implementation prioritizes an end-to-end working system.

### Future

Additional ORBIT capabilities can be added in later semesters.

---

# 5. D002 — Maintain a Larger ORBIT Roadmap

**Status:** FROZEN

### Decision

Maintain the broader ORBIT vision separately from Phase 1.

```text
ORBIT
 ├── Phase 1
 ├── Phase 2
 └── Future expansion
```

### Reason

This allows the semester MVP to remain small without losing the long-term direction.

### Impact

Future capabilities are documented without becoming automatic Phase 1 requirements.

---

# 6. D003 — One Primary AI Agent for Phase 1

**Status:** FROZEN

### Decision

Use one primary AI agent during Phase 1.

```text
One Agent
+
Controlled Tools
```

### Reason

A single-agent design reduces implementation complexity and keeps the research focus on the evidence → diagnosis → recommendation workflow.

The project baseline explicitly selected one LLM-powered diagnosis/planning agent for the initial implementation. fileciteturn42file2L1905-L1912

### Impact

Multi-agent orchestration is not a Phase 1 dependency.

### Future

Multi-agent designs may be evaluated later.

---

# 7. D004 — AI Is Not the Infrastructure Execution Authority

**Status:** FROZEN

### Decision

The AI agent cannot directly control Kubernetes.

The execution boundary is:

```text
AI
 ↓
Structured Recommendation / Tool Request
 ↓
Backend Validation
 ↓
Policy
 ↓
Approval
 ↓
Controlled Tool
 ↓
Kubernetes
```

### Reason

This provides a clear separation between reasoning and infrastructure authority.

### Impact

No arbitrary shell or unrestricted Kubernetes access is exposed to the agent.

---

# 8. D005 — Use Controlled Remediation Tools

**Status:** FROZEN

### Decision

Phase 1 supports three core remediation tools:

```text
restart_service
rollback_deployment
scale_service
```

### Reason

A small explicit tool set is easier to validate, secure, test, and demonstrate.

### Impact

The agent cannot invent arbitrary infrastructure operations.

### Future

Additional tools may be added through a deliberate scope decision.

---

# 9. D006 — Human Approval Before Impactful Actions

**Status:** FROZEN

### Decision

Impactful remediation actions must pass through human approval when required by the policy layer.

```text
Recommendation
 ↓
Policy / Risk
 ↓
Approval
 ↓
Execution
```

### Reason

The project intentionally uses human-in-the-loop control during Phase 1.

### Impact

A recommendation does not automatically become an infrastructure mutation.

---

# 10. D007 — Policy Is Separate from AI Reasoning

**Status:** FROZEN

### Decision

The AI may recommend an action, but it cannot determine final authorization.

```text
AI Recommendation
       ↓
Policy Evaluation
       ↓
Approval
       ↓
Execution
```

### Reason

Safety decisions should not depend solely on model output.

### Impact

Policy remains a deterministic control boundary.

---

# 11. D008 — Verification Is a Separate Stage

**Status:** FROZEN

### Decision

Every Phase 1 infrastructure mutation must be followed by fresh verification.

```text
Action
 ↓
Fresh Evidence
 ↓
Verification
 ↓
SUCCESS / FAILED / INCONCLUSIVE
```

### Reason

A successful API/tool call does not prove that the application recovered.

### Impact

ORBIT measures recovery rather than merely command execution.

---

# 12. D009 — Evidence-Grounded Diagnosis

**Status:** FROZEN

### Decision

The AI diagnosis must be grounded in collected operational evidence.

Core evidence sources include:

```text
Kubernetes state
Kubernetes events
Application logs
Prometheus metrics
Deployment context
```

### Reason

The central ORBIT concept is evidence-driven operational reasoning rather than unsupported AI guessing.

### Impact

Diagnosis outputs should reference supporting evidence.

---

# 13. D010 — Telemetry Is Untrusted Data

**Status:** FROZEN

### Decision

Operational telemetry is treated as data, not authorization.

```text
Logs
Events
Metrics
Deployment metadata
```

cannot directly instruct the agent to perform privileged operations.

### Reason

Telemetry may contain malicious or misleading content, including prompt-injection-style text.

### Impact

The control boundary remains outside the model context.

---

# 14. D011 — No Arbitrary Shell / `kubectl`

**Status:** FROZEN

### Decision

ORBIT Phase 1 will not expose arbitrary shell or arbitrary `kubectl` execution through the agent.

### Reason

Arbitrary command execution would substantially increase the blast radius and undermine the controlled-tool design.

### Impact

Kubernetes mutations must occur through explicit, validated operations.

---

# 15. D012 — Kubernetes Is the Phase 1 Infrastructure Target

**Status:** FROZEN

### Decision

Phase 1 targets a local Kubernetes environment.

### Reason

Kubernetes provides a realistic environment for demonstrating:

```text
Deployment
Observation
Failure
Remediation
Verification
```

while remaining practical for local development.

### Impact

Production-scale multi-cluster management is outside Phase 1.

---

# 16. D013 — PostgreSQL Is the Control-Plane Database

**Status:** FROZEN

### Decision

Use PostgreSQL for ORBIT application/control-plane data.

Examples:

```text
Users
Projects
Services
Incidents
Diagnoses
Actions
Approvals
Audit records
Evidence metadata/references
```

### Reason

ORBIT needs durable application state while existing telemetry systems remain responsible for telemetry.

### Impact

PostgreSQL is not used as a replacement for Prometheus or log storage.

---

# 17. D014 — React + TypeScript for the Frontend

**Status:** FROZEN

### Decision

Use React with TypeScript for the operator-facing frontend.

### Reason

It provides a practical web UI stack for the dashboard and incident workflow.

### Impact

The frontend communicates with the Spring Boot backend rather than directly accessing infrastructure.

---

# 18. D015 — Spring Boot as the Main Control Plane

**Status:** FROZEN

### Decision

Use Java 21 + Spring Boot for the main ORBIT backend/control plane.

Responsibilities include:

```text
API
Authentication
Authorization
Incident management
Policy
Approval
Audit
Database access
Tool coordination
```

### Reason

The backend needs a strong boundary around authorization, policy, approval, and infrastructure operations.

---

# 19. D016 — Python/FastAPI for the AI Service

**Status:** FROZEN

### Decision

Use Python + FastAPI for the AI/agent service.

### Reason

Python provides the intended environment for the AI integration and agent orchestration layer.

### Impact

The AI service remains separated from the main infrastructure control plane.

---

# 20. D017 — LangGraph for Phase 1 Agent Workflow

**Status:** FROZEN

### Decision

Use LangGraph for the Phase 1 agent workflow/orchestration.

### Reason

The agent requires explicit workflow/state transitions rather than an unstructured conversational loop.

### Impact

The agent workflow can represent:

```text
Evidence
 ↓
Diagnosis
 ↓
Recommendation
 ↓
Tool / Control Boundary
 ↓
Verification
```

---

# 21. D018 — Prometheus + Grafana for Metrics Observability

**Status:** FROZEN

### Decision

Use Prometheus for metrics collection and Grafana for visualization.

### Reason

They provide the metrics/observability foundation needed for diagnosis and verification.

### Impact

ORBIT consumes relevant operational evidence rather than attempting to replace these systems.

---

# 22. D019 — GitHub Actions for CI/CD

**Status:** FROZEN

### Decision

Use GitHub Actions for CI/CD automation.

### Initial focus

```text
Build
 ↓
Test
 ↓
Validate
 ↓
Package
```

Deployment automation can be expanded as implementation matures.

---

# 23. D020 — Docker for Reproducible Services

**Status:** FROZEN

### Decision

Use Docker to package ORBIT services and support reproducible local development.

### Reason

ORBIT contains multiple components:

```text
Frontend
Backend
AI Service
Database
```

Containers provide a practical way to run these consistently.

---

# 24. D021 — Build Safety Controls Before Autonomous Expansion

**Status:** FROZEN

### Decision

The implementation sequence prioritizes:

```text
Controlled execution
 ↓
Policy
 ↓
Approval
 ↓
Verification
 ↓
Audit
```

before expanding autonomy.

### Reason

A system that can act safely is more valuable than a system that can act broadly without reliable controls.

---

# 25. D022 — Phase 1 Failure Scenarios

**Status:** FROZEN

### Decision

The Phase 1 MVP prioritizes repeatable scenarios including:

```text
ImagePullBackOff
CrashLoopBackOff
OOMKilled / resource-related failure
```

### Reason

These scenarios provide practical opportunities to demonstrate:

```text
Evidence
Diagnosis
Remediation
Verification
```

### Impact

The initial system does not need to support every possible Kubernetes failure.

---

# 26. D023 — Three Core Remediation Actions

**Status:** FROZEN

### Decision

The Phase 1 remediation action set is:

```text
Restart
Rollback
Scale
```

### Reason

These actions provide meaningful operational coverage while keeping implementation manageable.

### Impact

More advanced actions remain future work.

---

# 27. D024 — Phase 1 Scope Must Be Protected

**Status:** FROZEN

### Decision

A proposed feature must satisfy the Phase 1 scope rule before implementation:

```text
Does it support the closed-loop MVP?
AND
Is it required or clearly valuable for the MVP?
AND
Can it be implemented without putting the 8–12 week target at risk?
```

If not, it belongs on the future roadmap.

### Reason

The main risk during the semester is scope expansion.

---

# 28. D025 — Documentation Is the Reference Before Implementation

**Status:** FROZEN

### Decision

The project uses dedicated reference documents for:

```text
Scope
Requirements
Architecture
Agent
Observability
Kubernetes operations
Database
API/tools
UI/UX
Security
Testing/evaluation
Technology
Roadmap
```

### Reason

The project is being learned and implemented simultaneously.

A stable reference set reduces repeated decisions and prevents accidental scope changes.

---

# 29. D026 — Measure ORBIT Against Baselines

**Status:** FROZEN

### Decision

Where practical, ORBIT should be evaluated against appropriate baselines.

Conceptually:

```text
Traditional DevOps
        vs
LLM-Assisted DevOps
        vs
ORBIT
```

Potential measurements include:

```text
Time to detection
Time to resolution
Manual interventions
Diagnosis accuracy
Recovery success
Unsafe actions blocked
Agent latency
Cost
```

### Reason

The project is intended to demonstrate not only that ORBIT works, but whether the approach provides measurable value.

---

# 30. D027 — Build for Open-Source Readiness, Not Premature Enterprise Scope

**Status:** FROZEN

### Decision

The architecture and implementation should be organized so that the resulting project can eventually be published as an open-source project.

However:

```text
Open-source readiness
≠
Enterprise feature completeness
```

### Reason

The project should be reusable and understandable by other developers without allowing enterprise requirements to overwhelm the semester MVP.

### Impact

Documentation, setup quality, safety boundaries, and clean interfaces matter.

---

# 31. D028 — Phase 1 Uses Local Infrastructure First

**Status:** FROZEN

### Decision

Build and validate the MVP locally before considering production/cloud expansion.

### Reason

Local infrastructure reduces operational complexity and cost while learning the system.

### Future

Cloud deployment and multi-cluster support can be evaluated after the MVP is stable.

---

# 32. D029 — Do Not Add Technology Without a Clear Role

**Status:** FROZEN

### Decision

New technologies should be introduced only when they have a clear requirement-driven purpose.

### Rule

```text
Requirement
 ↓
Need
 ↓
Technology
```

not:

```text
Interesting technology
 ↓
Find a use for it
```

### Reason

Technology sprawl is a major risk within an 8–12 week implementation.

---

# 33. D030 — Preserve Reversibility Where Practical

**Status:** FROZEN

### Decision

Phase 1 remediation should prefer bounded and reversible operational actions where practical.

### Examples

```text
Restart
Rollback
Controlled scale
```

### Reason

Reversible operations reduce the potential blast radius of an incorrect recommendation.

---

# 34. Decision Change Procedure

A frozen decision should not be changed casually.

Before changing one:

```text
1. Identify the decision.
2. Explain why it no longer works.
3. Identify affected documents.
4. Identify implementation impact.
5. Record the replacement decision.
6. Update dependent documents.
7. Test the new direction.
```

The old decision should be marked:

```text
SUPERSEDED
```

rather than deleted.

---

# 35. Decision Log Maintenance

During implementation, add a new decision when something materially changes the project.

Examples:

```text
Technology replacement
Architecture change
New security boundary
Scope reduction
New integration
Important implementation constraint
Major evaluation decision
```

Do not record trivial coding choices.

---

# 36. Final Principle

> **Freeze important decisions early, but keep the reasoning visible so future ORBIT development can change them deliberately rather than accidentally.**

The decision history should help ORBIT evolve across semesters without losing the reasoning behind the original Phase 1 design.
