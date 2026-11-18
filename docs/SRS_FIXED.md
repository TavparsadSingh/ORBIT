# ORBIT — Software Requirements Specification (SRS)

**Project:** ORBIT — Agentic AI-Powered DevOps Platform  
**Document:** Software Requirements Specification  
**Scope:** Phase 1 Semester MVP  
**Target:** 8–12 weeks  
**Status:** FROZEN FOR PHASE 1

---

## 1. Document Purpose

This document defines the software requirements for the **Phase 1 ORBIT MVP**.

It translates the frozen project scope and roadmap into requirements that can be used during:

- system design,
- implementation,
- testing,
- evaluation,
- documentation,
- demonstration, and
- future extension.

Phase 1 is intentionally limited to a complete end-to-end operational workflow rather than a large number of independent features.

## 1.1 Document Role and Relationship to Other ORBIT Documents

This SRS defines the **software requirements** that the Phase 1 implementation must satisfy.

For scope decisions, the ORBIT documentation hierarchy is:

```text
ORBIT MASTER REFERENCE
        ↓
PHASE_1_MVP.md
        ↓
PHASE_1_MVP_SPEC.md
        ↓
SRS.md
        ↓
Implementation + Tests
```

The documents have different purposes:

- **`PHASE_1_MVP.md`** — defines the semester MVP plan, implementation focus, and delivery target.
- **`PHASE_1_MVP_SPEC.md`** — defines the authoritative Phase 1 product/feature boundary and acceptance criteria.
- **`SRS.md`** — translates that frozen scope into testable software requirements.

If a proposed feature is not part of the frozen Phase 1 scope, it must not be added to this SRS without an explicit scope decision.

---

# 2. Product Objective

ORBIT will provide a controlled workflow for investigating selected Kubernetes failures and assisting with their recovery.

The target workflow is:

```text
Incident / Request
       ↓
Intent
       ↓
Evidence Collection
       ↓
Diagnosis
       ↓
Recommendation
       ↓
Risk + Policy Check
       ↓
Human Approval
       ↓
Controlled Execution
       ↓
Verification
       ↓
Recovery / Escalation
```

The MVP must demonstrate this workflow for the selected Phase 1 scenarios.

---

# 3. Scope

## 3.1 In Scope

Phase 1 includes:

- Web-based ORBIT interface.
- Service selection and service status.
- Incident/investigation entry.
- Kubernetes evidence collection.
- Application log collection.
- Prometheus metric access.
- Evidence presentation.
- AI-assisted diagnosis.
- Evidence-backed diagnosis.
- Remediation recommendation.
- Risk classification.
- Policy enforcement.
- Human approval.
- Controlled remediation.
- Post-action verification.
- Audit history.
- CI/CD demonstration.
- Reproducible evaluation of selected failures.

## 3.2 Out of Scope

Phase 1 does not require:

- Multi-cloud deployment.
- Multi-cluster enterprise management.
- Mobile application.
- Fully autonomous high-risk remediation.
- Arbitrary shell execution by the AI.
- Arbitrary Kubernetes command execution by the AI.
- Multi-agent orchestration as a requirement.
- Custom LLM training.
- Distributed tracing as a required dependency.
- Advanced canary/progressive delivery.
- Large-scale incident memory.
- Production-scale enterprise AIOps functionality.

---

# 4. Users and Roles

## 4.1 Operator

The primary Phase 1 user.

The operator can:

- view services,
- view incidents,
- inspect evidence,
- review diagnoses,
- review recommendations,
- approve actions,
- reject actions,
- view execution results,
- view verification results,
- inspect audit history.

## 4.2 Administrator

A limited administrative role may be used for system configuration and access management.

The exact administrator capabilities are an implementation detail and must not expand the MVP unnecessarily.

---

# 5. Functional Requirements

## FR-01 — User Authentication

The system shall authenticate users before granting access to protected ORBIT functionality.

## FR-02 — Authorization

The system shall enforce authorization so that users can perform only actions permitted by their role.

## FR-03 — Service Management

The system shall allow the operator to view registered Phase 1 services and their relevant operational status.

## FR-04 — Service Context

The system shall associate an incident/investigation with a target service whenever a service-specific investigation is performed.

## FR-05 — Incident Creation

The system shall allow an operational incident/investigation to enter the ORBIT workflow.

The Phase 1 implementation may support both:

- monitoring/detected failure entry, and
- operator-initiated investigation.

## FR-06 — Evidence Collection

The system shall collect relevant evidence for an incident from supported sources.

Supported Phase 1 evidence includes:

- Kubernetes state,
- Kubernetes events,
- application logs,
- Prometheus metrics,
- deployment/version information.

## FR-07 — Evidence Structuring

The system shall represent collected evidence in a structured form suitable for diagnosis.

## FR-08 — Evidence Presentation

The system shall allow the operator to inspect the evidence used by ORBIT.

## FR-09 — AI Diagnosis

The system shall use the Phase 1 AI service to analyze relevant evidence and produce a structured diagnosis.

## FR-10 — Diagnosis Explanation

The system shall present:

- likely diagnosis,
- confidence where available,
- supporting evidence,
- reasoning/explanation suitable for operator review.

## FR-11 — Remediation Recommendation

The system shall generate a remediation recommendation associated with the diagnosis.

The recommendation shall identify:

- proposed action,
- target service,
- relevant parameters,
- reason,
- risk level,
- approval requirement.

## FR-12 — Risk Classification

The system shall classify proposed remediation according to the defined Phase 1 risk model.

## FR-13 — Policy Enforcement

The system shall evaluate proposed actions against configured safety policies before execution.

An action that fails policy validation shall not be executed.

## FR-14 — Tool Validation

The system shall validate tool inputs before an operational action is executed.

## FR-15 — Human Approval

The system shall support explicit human approval or rejection for impactful Phase 1 remediation actions.

## FR-16 — Approval Before Execution

The system shall prevent an approval-required action from executing before the required approval is recorded.

## FR-17 — Controlled Remediation

The system shall execute remediation only through controlled, allow-listed operational tools.

Phase 1 core remediation actions are:

1. Restart.
2. Rollback.
3. Bounded scaling.

## FR-18 — Kubernetes Interaction

The controlled execution layer shall interact with Kubernetes using the configured permissions and safety boundaries.

## FR-19 — Execution Result

The system shall record the result of a remediation attempt.

The result shall distinguish at minimum between successful and failed execution.

## FR-20 — Post-Action Verification

The system shall verify the operational state after remediation.

Verification shall use relevant available signals, including:

- Kubernetes state,
- rollout/deployment status,
- application health,
- relevant metrics or errors.

## FR-21 — Verification Result

The system shall produce an explicit verification outcome:

- SUCCESS,
- FAILED, or
- INCONCLUSIVE.

## FR-22 — Failed Recovery Handling

If recovery cannot be verified, the system shall not enter an uncontrolled remediation loop.

The system shall instead support fresh investigation/re-diagnosis or escalation to the operator.

## FR-23 — Audit Logging

The system shall record the major steps of an operational workflow, including:

- incident,
- evidence collection,
- diagnosis,
- recommendation,
- policy decision,
- approval/rejection,
- execution,
- verification,
- final outcome.

## FR-24 — CI/CD

The project shall provide a CI/CD workflow capable of building and testing the project and supporting containerized deployment to the Phase 1 Kubernetes environment.

## FR-25 — Evaluation Scenarios

The system shall support reproducible evaluation of the three primary Phase 1 failure scenarios:

- CrashLoopBackOff.
- OOMKilled.
- ImagePullBackOff.

---

# 6. Phase 1 Failure Requirements

## 6.1 CrashLoopBackOff

ORBIT shall be able to:

1. identify the affected workload,
2. collect relevant pod state,
3. collect Kubernetes events,
4. inspect relevant application logs,
5. diagnose the likely failure,
6. recommend an appropriate supported remediation,
7. obtain approval when required,
8. execute the controlled action,
9. verify recovery.

## 6.2 OOMKilled

ORBIT shall be able to:

1. identify the affected workload,
2. inspect memory-related evidence,
3. inspect pod/container state,
4. inspect relevant logs and metrics,
5. diagnose likely memory exhaustion,
6. recommend an appropriate bounded remediation,
7. obtain approval when required,
8. execute the controlled action,
9. verify recovery.

## 6.3 ImagePullBackOff

ORBIT shall be able to:

1. identify the affected workload,
2. inspect Kubernetes events,
3. inspect deployment/image information,
4. diagnose the likely image/deployment problem,
5. recommend an appropriate supported remediation,
6. obtain approval when required,
7. execute the controlled action,
8. verify recovery.

---

# 7. Safety Requirements

## SR-01 — No Unrestricted AI Execution

The AI service shall not have unrestricted access to shell commands or Kubernetes operations.

## SR-02 — Allow-Listed Tools

Operational actions shall be exposed through explicitly defined tools.

## SR-03 — Input Validation

Tool parameters shall be validated before execution.

## SR-04 — Policy Boundary

Policy evaluation shall occur before an approval-required action is executed.

## SR-05 — Approval Boundary

Human approval shall be recorded before execution when the policy requires approval.

## SR-06 — Controlled Permissions

Kubernetes permissions shall follow the minimum practical privileges required by the Phase 1 implementation.

## SR-07 — Auditability

Operational decisions and actions shall be recorded sufficiently to reconstruct the workflow.

## SR-08 — Bounded Recovery

The system shall not repeatedly execute remediation actions without a defined control boundary.

---

# 8. Non-Functional Requirements

## NFR-01 — Reliability

The core Phase 1 workflow should operate reliably enough for repeated demonstrations and evaluation.

## NFR-02 — Explainability

Diagnosis and remediation recommendations should be understandable to the operator and supported by collected evidence.

## NFR-03 — Auditability

Important system decisions and operational actions must be traceable.

## NFR-04 — Security

Access to the application, AI service, database, and Kubernetes environment shall follow defined authentication, authorization, and permission boundaries.

## NFR-05 — Maintainability

The implementation should keep the frontend, backend, AI service, data layer, and operational tools separated by clear interfaces.

## NFR-06 — Reproducibility

The primary evaluation scenarios should be reproducible in the Phase 1 environment.

## NFR-07 — Extensibility

The architecture should permit future failure scenarios, tools, and evaluation capabilities to be added without redesigning the entire system.

## NFR-08 — Usability

The operator should be able to understand the current incident, evidence, diagnosis, proposed action, approval state, and recovery result from the interface.

---

# 9. System Architecture Requirements

The Phase 1 implementation shall maintain the following major boundaries:

```text
React Frontend
      ↓ REST / JSON
Spring Boot Backend
      ↓
 ┌────┼───────────────┐
 ↓    ↓               ↓
DB   AI Service   Controlled Tools
                     ↓
                 Kubernetes
```

The AI-to-action boundary shall remain:

```text
AI Recommendation
       ↓
Risk / Policy
       ↓
Human Approval
       ↓
Controlled Tool
       ↓
Kubernetes
```

The frontend shall not directly access Kubernetes or PostgreSQL.

---

# 10. Data Requirements

The Phase 1 operational database shall support records for:

- User.
- Project.
- Service.
- Deployment.
- Incident.
- Diagnosis.
- Action.
- Approval.
- AuditLog.

Telemetry remains in its appropriate systems rather than being duplicated into PostgreSQL unnecessarily.

```text
Kubernetes → state / events
Prometheus → metrics
Logging → application logs
PostgreSQL → ORBIT control-plane records
```

---

# 11. AI Service Requirements

The Phase 1 AI service shall:

- expose a controlled service interface,
- accept structured operational context,
- process relevant evidence,
- produce structured diagnosis,
- provide supporting evidence,
- generate remediation recommendations,
- request controlled tools where appropriate,
- return structured results.

The AI service shall not independently bypass the safety and approval boundary.

---

# 12. Tool Requirements

Each operational tool shall have a defined contract containing at minimum:

- tool name,
- purpose,
- input schema,
- validation rules,
- risk classification,
- approval requirement,
- execution behavior,
- output schema,
- failure behavior,
- verification requirements.

Phase 1 core tools:

```text
restart_service
rollback_deployment
scale_service
```

---

# 13. API Requirements

The application shall use:

- REST,
- JSON,
- versioned API paths,
- structured request/response models,
- consistent error handling.

The Phase 1 API shall cover the required domains for:

- authentication,
- projects,
- services,
- incidents,
- diagnosis,
- actions,
- approvals,
- audit history.

The exact endpoint list and schemas will be finalized in the dedicated API contract document.

---

# 14. Verification Requirements

Verification shall occur after remediation.

The verification process should answer:

1. Is the Kubernetes workload healthy?
2. Is the application healthy?
3. Has the deployment/rollout reached the expected state?
4. Are relevant error/metric signals improving or stable?
5. Can recovery reasonably be declared?

The result must be explicit.

```text
SUCCESS
FAILED
INCONCLUSIVE
```

---

# 15. Evaluation Requirements

The Phase 1 evaluation shall measure at minimum:

- Detection success.
- Diagnosis accuracy.
- Action success.
- Recovery success.
- Verification accuracy.
- Time to diagnosis.
- Time to recovery.
- End-to-end success.

The primary end-to-end metric is:

> Percentage of tested incidents for which ORBIT completes the workflow from incident/request through evidence, diagnosis, approved remediation, and verified recovery.

Evaluation should be repeatable for the primary failure scenarios.

---

# 16. Acceptance Criteria

The Phase 1 MVP is acceptable when:

### AC-01

A demonstration service can be deployed to the configured local Kubernetes environment.

### AC-02

A supported failure scenario can be reproduced.

### AC-03

ORBIT can collect relevant evidence.

### AC-04

ORBIT can generate a correct or sufficiently accurate diagnosis for the supported scenario.

### AC-05

The diagnosis includes supporting evidence.

### AC-06

ORBIT can generate a supported remediation recommendation.

### AC-07

Policy and risk controls are applied.

### AC-08

An approval-required action cannot execute without human approval.

### AC-09

The approved remediation executes through a controlled tool.

### AC-10

ORBIT verifies the result after execution.

### AC-11

The workflow produces an explicit recovery outcome.

### AC-12

The major workflow events are available in audit history.

### AC-13

The three primary scenarios can be evaluated repeatedly.

### AC-14

The complete workflow can be demonstrated end-to-end.

---

# 17. Requirements Traceability

The main MVP chain is:

| Requirement Area | Primary Outcome |
|---|---|
| Authentication | Controlled user access |
| Service Management | Target context |
| Incident | Operational trigger |
| Evidence | Grounded investigation |
| Diagnosis | Likely root cause |
| Recommendation | Proposed recovery |
| Policy | Safety decision |
| Approval | Human control |
| Tool | Controlled execution |
| Kubernetes | Actual remediation |
| Verification | Recovery confirmation |
| Audit | Traceability |
| Evaluation | Evidence of system performance |

---

# 18. Scope-Control Rule

This SRS describes the Phase 1 implementation target.

If a proposed requirement is not necessary to satisfy the Phase 1 end-to-end workflow, it should normally be classified as Phase 2 or Long-Term work.

Adding a requirement to Phase 1 requires an explicit scope decision because the project has an 8–12 week implementation target.

---

# 19. Final Phase 1 Requirement Statement

> **ORBIT Phase 1 shall provide a controlled, evidence-grounded, human-approved end-to-end workflow for investigating selected Kubernetes failures, diagnosing their likely causes, recommending and executing bounded remediation through allow-listed tools, verifying recovery, and recording the complete operational history.**

This statement is the central requirement against which the Phase 1 implementation should be judged.
