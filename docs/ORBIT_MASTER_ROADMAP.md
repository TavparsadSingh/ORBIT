# ORBIT Master Roadmap

**Project:** ORBIT — Agentic AI-Powered DevOps Platform  
**Roadmap:** Phase 1 + Phase 2 + Long-Term Vision  
**Status:** FROZEN AS A ROADMAP  
**Current implementation target:** Phase 1 MVP, 8–12 weeks

---

## 1. Purpose

This document is the **master roadmap for ORBIT**.

It connects the three levels of the project:

```text
PHASE 1
Semester MVP
      ↓
PHASE 2
Future expansion
      ↓
LONG-TERM ORBIT
Broader research/open-source vision
```

The roadmap exists so that future features have a clear place without expanding the current semester scope.

### Core rule

> **Phase 1 is the current commitment. Phase 2 and Long-Term Vision are future directions.**

---

# 2. ORBIT Long-Term Vision

ORBIT is intended to become a controlled Agentic DevOps platform that can help investigate operational problems, reason over evidence, recommend safe actions, execute approved remediation, and verify the result.

The long-term loop is:

```text
Observe
  ↓
Understand
  ↓
Diagnose
  ↓
Plan
  ↓
Risk / Policy
  ↓
Human or Policy Approval
  ↓
Act
  ↓
Verify
  ↓
Recover / Rollback
  ↓
Learn from History
```

The long-term system should remain:

- Evidence-grounded.
- Policy-controlled.
- Auditable.
- Reversible where possible.
- Human-supervised for impactful actions.
- Measurable through reproducible evaluation.

---

# 3. Phase 1 — Semester MVP

**Timeline:** approximately 8–12 weeks

**Status:** CURRENT IMPLEMENTATION TARGET

## Objective

Build one reliable end-to-end workflow for selected Kubernetes failures.

```text
Failure / Request
      ↓
Evidence
      ↓
Diagnosis
      ↓
Recommendation
      ↓
Policy
      ↓
Human Approval
      ↓
Controlled Remediation
      ↓
Verification
      ↓
Recovery / Escalation
```

## Phase 1 Core Scope

### Platform

- React frontend.
- Spring Boot backend.
- PostgreSQL.
- Authentication and authorization.

### Kubernetes

- Local Kubernetes.
- 2–3 demonstration services.
- Deployment management.
- Kubernetes state/events.
- Logs.
- Prometheus metrics.

### AI

- Python AI service.
- FastAPI.
- LangGraph.
- One primary agent.
- Structured outputs.
- Evidence-aware diagnosis.
- Tool calling.

### Safety

- Allow-listed tools.
- Input validation.
- Risk classification.
- Policy checks.
- Human approval.
- Audit logging.
- Kubernetes RBAC.

### Remediation

- Restart.
- Rollback.
- Bounded scaling.

### Verification

- Kubernetes health.
- Application health.
- Deployment/rollout state.
- Relevant metrics/errors.
- Recovery result.

### Primary failure scenarios

1. CrashLoopBackOff.
2. OOMKilled.
3. ImagePullBackOff.

### Evaluation

- Detection success.
- Diagnosis accuracy.
- Action success.
- Recovery success.
- Verification accuracy.
- Time to diagnosis.
- Time to recovery.
- End-to-end success.

---

# 4. Phase 1 Definition of Done

Phase 1 is complete when ORBIT can demonstrate:

```text
Service failure
      ↓
Incident
      ↓
Evidence collection
      ↓
Correct diagnosis
      ↓
Evidence-backed explanation
      ↓
Safe remediation recommendation
      ↓
Human approval
      ↓
Controlled execution
      ↓
Successful verification
      ↓
Audit record
```

for the selected reproducible scenarios.

### Important

A feature is **not** required for Phase 1 merely because it is technically interesting.

If it does not help complete the core workflow, it belongs in Phase 2 or later.

---

# 5. Phase 2 — Future Expansion

**Timeline:** After Phase 1, potentially the next semester(s)

**Status:** FUTURE ROADMAP

Phase 2 expands the successful MVP rather than replacing it.

## Main expansion areas

### 5.1 More Failure Scenarios

Expand beyond the three MVP scenarios:

- Failed readiness probe.
- High CPU.
- High memory.
- Invalid configuration.
- Dependency failure.
- Failed rollout.
- Service unavailable.
- Container startup failures.
- Additional deployment failures.

Target:

> Approximately 20–40 repeatable scenarios for stronger evaluation.

---

### 5.2 Stronger Observability

Potential additions:

- OpenTelemetry.
- Distributed tracing.
- Richer application telemetry.
- CI/CD evidence.
- Deployment history.
- Dependency context.
- Cross-service evidence.

---

### 5.3 Incident History

Introduce operational memory:

```text
Past Incident
     ↓
Diagnosis
     ↓
Action
     ↓
Result
     ↓
Future Investigation
```

Potential features:

- Similar incident retrieval.
- Previous remediation lookup.
- Service-specific history.
- Failure-pattern history.
- Historical verification results.

---

### 5.4 Expanded Remediation

Potential additional controlled actions:

- Pause/resume rollout.
- CPU adjustment.
- Memory adjustment.
- Additional bounded scaling.
- Safe configuration corrections.
- Other reversible deployment operations.

Every new action continues through:

```text
Tool
 ↓
Validation
 ↓
Risk
 ↓
Policy
 ↓
Approval
 ↓
Execution
 ↓
Verification
```

---

### 5.5 Fault Injection

Build reproducible experiments using controlled fault injection.

Potential technology:

- Chaos Mesh.

Workflow:

```text
Create Failure
      ↓
Run ORBIT
      ↓
Measure Result
      ↓
Reset
      ↓
Repeat
```

This enables statistically stronger evaluation.

---

### 5.6 Stronger Evaluation

Compare ORBIT with baselines such as:

```text
Baseline A
Traditional DevOps + Human

Baseline B
LLM-assisted DevOps + Human

System C
ORBIT
```

Measure:

- Detection.
- Diagnosis.
- Recovery.
- Time to resolution.
- Unsafe actions.
- Human interventions.
- Tool calls.
- Cost.
- Latency.

---

### 5.7 Canary / Progressive Delivery

Potential future workflow:

```text
Small rollout
      ↓
Observe
      ↓
Compare
      ↓
Healthy?
   ↙       ↘
 YES       NO
  ↓         ↓
Continue   Rollback
```

This is not part of Phase 1.

---

### 5.8 Multi-Agent Research

Potential experiment:

```text
Planner
   ↓
Investigator
   ↓
Diagnosis
   ↓
Policy / Action
   ↓
Verification
```

But this should be evaluated against the Phase 1 single-agent architecture.

The goal is to determine whether multiple agents actually improve:

- Accuracy.
- Safety.
- Reliability.
- Efficiency.

Complexity alone is not an improvement.

---

### 5.9 MCP

Potential future integration for standardized tool/context interfaces.

Possible MCP surfaces:

- Kubernetes inspection.
- Evidence retrieval.
- Deployment operations.
- Verification.
- CI/CD information.

MCP remains optional and must not weaken ORBIT's safety boundary.

---

### 5.10 Limited Low-Risk Autonomy

Future risk-tiered autonomy may allow:

```text
LOW RISK
   ↓
Potentially automatic

MEDIUM RISK
   ↓
Approval / controlled execution

HIGH RISK
   ↓
Blocked or explicit human approval
```

This extends the existing safety architecture rather than removing human control.

---

# 6. Long-Term ORBIT Vision

After Phase 2, ORBIT can potentially grow into a broader research and open-source platform.

Possible capabilities:

- Broad Kubernetes failure coverage.
- Advanced incident memory.
- Rich multi-source evidence.
- More sophisticated verification.
- Progressive/canary deployment.
- Controlled autonomous low-risk operations.
- Multi-agent experimentation.
- MCP-based integrations.
- Cloud demonstrations.
- Large reproducible benchmark.
- Open-source contributor ecosystem.
- Academic research outputs.

These are **directional goals**, not commitments.

---

# 7. Roadmap at a Glance

| Area | Phase 1 | Phase 2 | Long-Term |
|---|---|---|---|
| Kubernetes | Local | Broader | Multi-environment |
| Services | 2–3 demo services | More services | Larger systems |
| Failure scenarios | 3 | 20–40 target | Broad coverage |
| AI | Single agent | Advanced agent research | Multi-agent optional |
| Evidence | K8s + logs + metrics | Richer telemetry | Multi-source |
| Remediation | 3 actions | Expanded actions | Broader controlled autonomy |
| Approval | Human | Risk-tiered | Policy-driven + human |
| Verification | Core checks | Advanced checks | Continuous verification |
| Memory | Basic records | Incident history | Advanced operational memory |
| Deployment | Standard | Canary/progressive | Advanced delivery |
| Fault injection | Manual/reproducible MVP tests | Automated | Large benchmark |
| Evaluation | MVP metrics | Comparative experiments | Research benchmark |
| MCP | No | Optional | Potential integration |
| Cloud | No requirement | Optional | Broader deployment |
| Open Source | Repository foundation | Reproducible project | Community ecosystem |
| Research | MVP evaluation | Strong experiments | Publication-quality work |

---

# 8. What Must Never Happen

The roadmap must not cause scope creep.

The following sequence is prohibited:

```text
Interesting future feature
        ↓
Add it to Phase 1
        ↓
Increase complexity
        ↓
Delay core workflow
        ↓
MVP becomes incomplete
```

Instead:

```text
Interesting future feature
        ↓
Put it in Phase 2 / Long-Term
        ↓
Finish Phase 1
        ↓
Evaluate results
        ↓
Select next feature
```

---

# 9. Decision Rule for Future Features

Whenever a new idea appears, classify it:

### Question 1

Is it necessary for the Phase 1 end-to-end workflow?

```text
YES → Phase 1 consideration
NO  → Phase 2+
```

### Question 2

If Phase 1, can it be completed without threatening the 8–12 week target?

```text
YES → Consider
NO  → Future
```

### Question 3

Does it improve an existing capability rather than creating a completely new subsystem?

```text
YES → Higher priority
NO  → Evaluate carefully
```

### Question 4

Does it improve measurable effectiveness, safety, reliability, or research value?

```text
YES → Strong candidate
NO  → Lower priority
```

---

# 10. Recommended Development Strategy

The project should grow incrementally:

```text
                 ORBIT
                   │
                   ▼
          ┌─────────────────┐
          │    PHASE 1      │
          │ Working MVP     │
          └────────┬────────┘
                   │
             Validate
                   │
                   ▼
          ┌─────────────────┐
          │    PHASE 2      │
          │ Expand + Test   │
          └────────┬────────┘
                   │
             Evaluate
                   │
                   ▼
          ┌─────────────────┐
          │ LONG-TERM ORBIT │
          │ Research/Open   │
          │ Source Platform  │
          └─────────────────┘
```

Each phase should be based on evidence from the previous phase.

---

# 11. Final Roadmap Freeze

The project is currently divided into:

## Phase 1 — BUILD

**8–12 weeks**

Build the minimum complete ORBIT loop.

## Phase 2 — EXPAND

**Future semester(s)**

Increase failure coverage, observability, remediation, memory, experimentation, and evaluation.

## Long-Term — RESEARCH / OPEN SOURCE

Build the broader ORBIT vision only after the foundation is proven.

---

# 12. Master Principle

> **Build small. Prove it works. Measure it. Then expand.**

The success of ORBIT should be demonstrated by a working, safe, explainable and measurable operational loop—not by the number of technologies or features included.

---

## Current Project Boundary

```text
CURRENT
████████████████████████
Phase 1 MVP
8–12 weeks
████████████████████████
        ↓
FUTURE
Phase 2
████████████████
        ↓
LONG-TERM
Full ORBIT Vision
████████████████████
```

**Phase 1 is the only implementation commitment at the current stage.**
