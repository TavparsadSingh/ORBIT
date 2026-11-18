# ORBIT — Development Roadmap

**Project:** ORBIT — Agentic AI-Powered DevOps Platform  
**Document:** Phase 1 Implementation Roadmap  
**Scope:** 8–12 Week Semester MVP  
**Status:** FROZEN FOR PHASE 1

---

## 1. Purpose

This document converts the finalized Phase 1 project decisions into an implementation sequence.

The objective is to build a **small but complete end-to-end ORBIT MVP**, not to implement every future ORBIT capability.

The primary Phase 1 workflow is:

```text
Deploy
  ↓
Observe
  ↓
Diagnose
  ↓
Approve
  ↓
Recover
  ↓
Verify
```

The MVP should be strong enough to:

- Demonstrate the complete workflow.
- Support the project report/research evaluation.
- Provide a credible resume project.
- Be structured cleanly enough for open-source continuation.
- Leave a clear foundation for later semesters.

---

# 2. Phase Structure

The overall ORBIT roadmap is divided into three implementation horizons.

```text
PHASE 1
Semester MVP
8–12 weeks
    ↓
PHASE 2
Expanded ORBIT
Future semester
    ↓
PHASE 3
Long-term / Research Expansion
Future roadmap
```

Phase 1 is the only phase with a fixed near-term delivery commitment.

---

# 3. Phase 1 Goal

The Phase 1 goal is:

> **Build and demonstrate a controlled Agentic DevOps workflow that can observe a selected Kubernetes failure, diagnose it using operational evidence, recommend a bounded remediation, require human approval, execute a controlled action, and verify whether recovery actually occurred.**

This is the minimum meaningful ORBIT product.

---

# 4. Phase 1 Priority Order

Development must follow this priority:

```text
P0 — Infrastructure Foundation
        ↓
P1 — Deploy + Observe
        ↓
P2 — Incident + Evidence
        ↓
P3 — AI Diagnosis
        ↓
P4 — Recommendation + Policy
        ↓
P5 — Approval + Controlled Action
        ↓
P6 — Verification
        ↓
P7 — Complete UI + Audit
        ↓
P8 — Testing + Evaluation
```

Do not start by building advanced AI features.

The system must first have a reliable operational environment in which the AI can work.

---

# 5. Week 1 — Project Foundation

## Objectives

Set up the development environment and repository structure.

## Tasks

- Initialize repository.
- Define branch strategy.
- Set up project documentation.
- Set up React application.
- Set up Spring Boot backend.
- Set up Python AI service.
- Set up PostgreSQL.
- Create local development configuration.
- Establish environment variable/secret strategy.
- Create initial CI workflow.
- Create basic service-to-service communication.

## Deliverable

A repository in which the major components can start independently.

```text
Frontend
Backend
AI Service
Database
Documentation
CI
```

---

# 6. Week 2 — Kubernetes + Observability Foundation

## Objectives

Create the operational environment ORBIT will manage/observe.

## Tasks

- Set up local Kubernetes.
- Deploy demo microservices.
- Containerize required applications.
- Create Kubernetes manifests/configuration.
- Establish Kubernetes API access through the backend/tool layer.
- Set up Prometheus.
- Set up logging.
- Confirm basic service health visibility.

## Deliverable

A working local environment where:

```text
Demo Service
     ↓
Kubernetes
     ↓
Metrics / Logs / Events
```

can be inspected.

---

# 7. Week 3 — Deployment + Incident Foundation

## Objectives

Connect the application workflow to operational state.

## Tasks

- Implement deployment workflow.
- Register projects/services.
- Implement service state retrieval.
- Implement incident creation.
- Implement incident persistence.
- Implement basic incident UI.
- Implement audit-event foundation.
- Create first repeatable failure scenario.

## Deliverable

A user can:

```text
Deploy service
   ↓
Create/observe incident
   ↓
See service state
```

---

# 8. Week 4 — Evidence Collection

## Objectives

Build the evidence layer before advanced AI diagnosis.

## Tasks

Implement adapters/collectors for:

- Kubernetes state.
- Kubernetes events.
- Application logs.
- Prometheus metrics.
- Deployment information.

Create structured evidence objects.

Store references/metadata in PostgreSQL rather than duplicating complete telemetry unnecessarily.

## Deliverable

For a selected incident:

```text
Incident
   ↓
Evidence Package
   ├── Kubernetes
   ├── Events
   ├── Logs
   ├── Metrics
   └── Deployment
```

---

# 9. Week 5 — AI Diagnosis

## Objectives

Add evidence-grounded AI reasoning.

## Tasks

- Connect Python AI service.
- Define diagnosis prompt/system instructions.
- Define structured diagnosis output.
- Pass selected evidence to the AI service.
- Implement evidence references.
- Implement confidence.
- Handle malformed/failed AI responses.
- Display diagnosis in the UI.

## Deliverable

```text
Incident
   ↓
Evidence
   ↓
AI Diagnosis
   ↓
Supporting Evidence
```

The AI must not directly execute infrastructure actions.

---

# 10. Week 6 — Recommendation + Policy

## Objectives

Convert diagnosis into a controlled remediation proposal.

## Tasks

- Define action schemas.
- Implement core action types:
  - Restart.
  - Rollback.
  - Bounded scale.
- Implement risk classification.
- Implement allow-list.
- Implement parameter validation.
- Implement policy checks.
- Create recommendation UI.
- Record recommendation in audit history.

## Deliverable

```text
Diagnosis
   ↓
Recommendation
   ↓
Risk
   ↓
Policy Result
```

No action should execute automatically merely because the AI recommends it.

---

# 11. Week 7 — Approval + Controlled Execution

## Objectives

Implement the human-in-the-loop execution boundary.

## Tasks

- Implement approval records.
- Implement approve/reject APIs.
- Implement authorization checks.
- Implement pending approval UI.
- Implement controlled tool executor.
- Connect approved actions to Kubernetes.
- Implement execution state.
- Implement execution result.
- Add audit events.

## Deliverable

```text
Recommendation
      ↓
Policy
      ↓
Human Approval
      ↓
Controlled Tool
      ↓
Kubernetes
```

This is one of the most important Phase 1 milestones.

---

# 12. Week 8 — Verification

## Objectives

Prove that execution actually produced the expected operational outcome.

## Tasks

- Implement fresh evidence collection after mutation.
- Define verification checks.
- Implement health verification.
- Implement deployment verification.
- Implement application-health verification.
- Implement relevant metric verification.
- Implement SUCCESS / FAILED / INCONCLUSIVE states.
- Display verification in the UI.

## Deliverable

```text
Action
 ↓
Fresh Evidence
 ↓
Verification
 ↓
Recovery Confirmed?
```

The system must not report recovery merely because a Kubernetes command succeeded.

---

# 13. Week 9 — Complete Incident Experience

## Objectives

Turn the functional backend workflow into a coherent operator experience.

## Tasks

Complete:

- Dashboard.
- Services.
- Service details.
- Incident list.
- Incident details.
- Evidence display.
- Diagnosis display.
- Recommendation display.
- Approval controls.
- Execution status.
- Verification result.
- Audit timeline.

## Deliverable

A user can follow the entire incident lifecycle through the ORBIT UI.

---

# 14. Week 10 — Security + Safety Hardening

## Objectives

Test and strengthen the safety boundary.

## Tasks

- Authentication checks.
- Authorization checks.
- Tool allow-list enforcement.
- Parameter validation.
- Kubernetes RBAC.
- Approval enforcement.
- Secret handling review.
- Prompt-injection tests.
- Invalid AI output tests.
- Unsafe action tests.
- Cross-project/service access tests.
- Duplicate execution protection.

## Deliverable

The infrastructure boundary fails safely when an action is invalid, unauthorized, unapproved, or unsafe.

---

# 15. Week 11 — Testing + Evaluation

## Objectives

Move from "it works" to measurable evidence.

## Tasks

- Run unit tests.
- Run integration tests.
- Run end-to-end tests.
- Execute core failure scenarios.
- Record diagnosis accuracy.
- Record remediation success.
- Record verification results.
- Record human intervention.
- Record timing.
- Record unsafe-action blocks.
- Compare baseline workflows where feasible.

## Deliverable

A reproducible evaluation dataset/results set for the project report.

---

# 16. Week 12 — Stabilization + Final Demonstration

## Objectives

Freeze the MVP and prepare it for presentation/open-source release.

## Tasks

- Fix critical bugs.
- Remove unnecessary scope.
- Improve error handling.
- Improve documentation.
- Clean repository.
- Add setup instructions.
- Add architecture documentation.
- Add demonstration scenario.
- Add screenshots where useful.
- Verify clean installation.
- Run final end-to-end demonstration.
- Tag/release Phase 1 MVP.

## Deliverable

```text
ORBIT Phase 1 MVP
        ↓
Working
        ↓
Documented
        ↓
Tested
        ↓
Demonstrable
        ↓
Ready for continuation
```

---

# 17. Minimum Viable Feature Set

The following are the Phase 1 **must-have** features.

## Infrastructure

- Local Kubernetes.
- Demo microservices.
- Containerized deployment.
- Basic CI/CD.

## Observability

- Kubernetes state.
- Kubernetes events.
- Logs.
- Prometheus metrics.
- Deployment information.

## Intelligence

- Natural-language operational request.
- Evidence-grounded diagnosis.
- Structured recommendation.
- Confidence.
- Evidence references.

## Safety

- Allow-listed tools.
- Parameter validation.
- Risk classification.
- Policy checks.
- Human approval.
- Kubernetes RBAC.
- No arbitrary shell execution.

## Remediation

- Restart.
- Rollback.
- Bounded scaling.

## Verification

- Fresh evidence.
- Health checks.
- Deployment checks.
- Application-health checks.
- Relevant metrics.
- Final recovery state.

## UI

- Dashboard.
- Services.
- Incidents.
- Incident details.
- Evidence.
- Diagnosis.
- Recommendation.
- Approval.
- Execution.
- Verification.
- Audit timeline.

---

# 18. Features Explicitly Deferred

Do not allow these to delay Phase 1:

- Large autonomous action catalog.
- Arbitrary shell execution.
- Fully autonomous remediation.
- Multi-cluster management.
- Advanced multi-agent architecture.
- Sophisticated long-term operational memory.
- Advanced predictive failure detection.
- Canary deployment automation.
- Complex enterprise identity federation.
- Full cloud deployment.
- Mobile UI.
- Large-scale multi-tenant platform features.

These belong to the future roadmap unless a Phase 1 requirement becomes blocked without them.

---

# 19. Phase 1 Critical Path

The critical path is:

```text
Kubernetes
   ↓
Observability
   ↓
Evidence Collection
   ↓
Diagnosis
   ↓
Recommendation
   ↓
Policy
   ↓
Approval
   ↓
Controlled Execution
   ↓
Verification
   ↓
End-to-End Demonstration
```

If time becomes limited, protect this path.

Do not spend the final weeks polishing secondary features while the closed-loop workflow is incomplete.

---

# 20. 8-Week Minimum Plan

If the semester becomes compressed, Phase 1 can be reduced to:

```text
Week 1
Foundation

Week 2
Kubernetes + Observability

Week 3
Incident + Evidence

Week 4
AI Diagnosis

Week 5
Recommendation + Policy

Week 6
Approval + Execution

Week 7
Verification + UI completion

Week 8
Testing + Demonstration
```

In this compressed version, advanced evaluation and non-essential UI polish are reduced.

---

# 21. 10-Week Recommended Plan

```text
W1  Foundation
W2  Kubernetes + Observability
W3  Deployment + Incident
W4  Evidence
W5  AI Diagnosis
W6  Recommendation + Policy
W7  Approval + Execution
W8  Verification
W9  UI + Integration
W10 Testing + Evaluation
```

This is the recommended target if development progresses normally.

---

# 22. 12-Week Safer Plan

```text
W1  Foundation
W2  Kubernetes
W3  Observability
W4  Deployment + Incident
W5  Evidence
W6  AI Diagnosis
W7  Recommendation + Policy
W8  Approval
W9  Controlled Execution
W10 Verification + UI
W11 Security + Testing
W12 Evaluation + Finalization
```

This provides more room for debugging and integration.

---

# 23. Milestone Gates

Each milestone must have a working output.

## Gate 1 — Foundation

```text
Frontend ✓
Backend ✓
AI Service ✓
Database ✓
```

## Gate 2 — Operational Environment

```text
Kubernetes ✓
Demo services ✓
Metrics ✓
Logs ✓
Events ✓
```

## Gate 3 — Intelligence

```text
Evidence ✓
Diagnosis ✓
Recommendation ✓
```

## Gate 4 — Safe Action

```text
Policy ✓
Approval ✓
Controlled execution ✓
```

## Gate 5 — Closed Loop

```text
Verification ✓
Audit ✓
```

## Gate 6 — MVP

```text
End-to-end scenario ✓
Safety tests ✓
Evaluation ✓
Documentation ✓
```

---

# 24. Scope Control Rule

When a new feature is suggested, evaluate it using:

```text
Does it directly improve the Phase 1 closed-loop workflow?
```

If:

```text
YES
 ↓
Can it be implemented without threatening the 8–12 week MVP?
```

If yes, consider it.

Otherwise:

```text
Phase 2 backlog
```

This prevents scope creep.

---

# 25. Definition of Done — Phase 1

ORBIT Phase 1 is done when:

```text
[ ] A demo service can be deployed.
[ ] A repeatable Kubernetes failure can be introduced.
[ ] ORBIT can obtain relevant evidence.
[ ] ORBIT can generate an evidence-grounded diagnosis.
[ ] ORBIT can recommend a bounded action.
[ ] Policy evaluates the action.
[ ] Human approval is enforced.
[ ] Controlled execution changes the target.
[ ] Fresh evidence is collected.
[ ] Recovery is independently verified.
[ ] Failed recovery is identified.
[ ] Audit history records the workflow.
[ ] Core security/safety tests pass.
[ ] End-to-end demonstration is repeatable.
[ ] Documentation is sufficient for another developer to run the MVP.
```

---

# 26. Open-Source Readiness

Because ORBIT is intended to become an open-source project, Phase 1 should maintain:

- Clear README.
- Setup instructions.
- Architecture documentation.
- Environment configuration example.
- Database migration instructions.
- Local Kubernetes instructions.
- Demo scenario instructions.
- Test instructions.
- API documentation.
- Contribution guidance where practical.
- No committed secrets.

Open-source readiness does **not** require enterprise-level packaging in Phase 1.

---

# 27. Resume-Ready MVP

The Phase 1 project should be described around the actual completed capability, not planned future features.

A strong final project claim should be based on:

```text
Agentic DevOps
+
Evidence-grounded diagnosis
+
Policy-controlled remediation
+
Human approval
+
Post-action verification
+
Kubernetes
```

Only capabilities actually implemented and demonstrated should be included in the final resume/project description.

---

# 28. Phase 2 Transition

After Phase 1 is stable:

```text
Phase 1 MVP
      ↓
Measure
      ↓
Identify limitations
      ↓
Select Phase 2 features
      ↓
Expand
```

Phase 2 should be driven by actual Phase 1 results rather than implementing the entire long-term roadmap immediately.

---

# 29. Final Development Principle

> **Build the smallest complete ORBIT loop first. Then make the loop better.**

The implementation priority is therefore:

```text
WORKING LOOP
     ↓
SAFE LOOP
     ↓
VERIFIED LOOP
     ↓
MEASURED LOOP
     ↓
BETTER LOOP
     ↓
LARGER ORBIT
```

The Phase 1 success condition is not "many features."

It is a reliable, demonstrable, evidence-grounded:

```text
Observe
 → Diagnose
 → Approve
 → Recover
 → Verify
```

workflow that can be extended in future semesters.
