# ORBIT Phase 1 MVP

**Project:** ORBIT — Agentic DevOps / Kubernetes Operations Platform  
**Phase:** Phase 1 — Semester MVP  
**Target duration:** 8–12 weeks  
**Status:** FROZEN  
**Purpose:** Implementation target for the current semester

---

## 1. Purpose of This Document

This document defines the **final Phase 1 MVP scope** for ORBIT.

Phase 1 is intentionally limited so that one undergraduate developer can learn the required technologies while implementing a complete, demonstrable end-to-end system within approximately 8–12 weeks.

This document is the primary reference for deciding what **must be implemented this semester**.

> If a feature is not listed as a Phase 1 requirement, it is not required for MVP completion unless we explicitly change this document.

The larger ORBIT vision is maintained separately in the Phase 2 and Master Roadmap documents.

---

## 2. Phase 1 Goal

Build and evaluate a Kubernetes-focused Agentic DevOps prototype that can:

1. Accept a natural-language operational request or detect/investigate a selected failure.
2. Identify the target service and operational intent.
3. Collect relevant Kubernetes, log, metric, and deployment evidence.
4. Diagnose the likely failure cause using an AI agent.
5. Present evidence-backed diagnosis and confidence.
6. Recommend a limited, reversible remediation.
7. Apply risk and policy controls.
8. Obtain human approval for impactful actions.
9. Execute the approved action through a controlled tool.
10. Verify whether the service recovered.
11. Record the workflow in an auditable history.

### Core MVP principle

> **Complete end-to-end workflow is more important than a large number of features.**

The MVP should demonstrate the closed loop:

```text
Request / Failure
      ↓
Intent
      ↓
Evidence
      ↓
Diagnosis
      ↓
Recommendation
      ↓
Policy + Risk Check
      ↓
Human Approval
      ↓
Controlled Execution
      ↓
Verification
      ↓
Resolved / Escalated
```

---

## 3. Phase 1 Scope

### 3.1 Infrastructure

The MVP will use:

- One local Kubernetes environment.
- Kind or Minikube.
- Two or three small demonstration microservices.
- Docker packaging.
- GitHub repository.
- GitHub Actions CI/CD.

The exact local Kubernetes runtime will be selected during implementation.

### 3.2 AI / Agent

The MVP will contain:

- One primary diagnosis/planning agent.
- Natural-language interface.
- Structured intent output.
- Tool calling.
- Evidence-aware diagnosis.
- Structured recommendations.
- Confidence/evidence reporting where practical.

The MVP will **not** require a multi-agent architecture.

### 3.3 Observability

The MVP will use:

- Kubernetes events.
- Kubernetes state.
- Application logs.
- Prometheus metrics.
- Grafana dashboards.
- Health checks.

OpenTelemetry is optional and must not become a Phase 1 dependency.

### 3.4 Controlled Remediation

Phase 1 will implement three core reversible remediation actions:

1. **Restart** a service/pod.
2. **Rollback** a deployment.
3. **Bounded scaling** of a service.

Additional reversible actions may be added only if the core MVP remains on schedule.

### 3.5 Safety and Governance

The MVP must include:

- Allow-listed tools.
- Schema validation.
- Kubernetes RBAC.
- Risk classification.
- Policy checks.
- Dry-run capability where appropriate.
- Human approval.
- Audit logging.

The AI must not receive unrestricted shell or arbitrary Kubernetes execution privileges.

### 3.6 Verification

After remediation, ORBIT must perform verification using relevant checks such as:

- Kubernetes health/state.
- Rollout status.
- Application health.
- Metrics/error checks.
- Stability checks where practical.

Verification must produce an explicit result such as:

- `SUCCESS`
- `FAILED`
- `INCONCLUSIVE`

If recovery cannot be confirmed, ORBIT must stop the current recovery path and either re-diagnose using fresh evidence or escalate to the human operator.

---

## 4. Phase 1 User Workflow

The primary operator workflow is:

```text
Open ORBIT
    ↓
Select / identify service
    ↓
Incident detected or investigation requested
    ↓
Collect relevant evidence
    ↓
Generate diagnosis
    ↓
Show evidence + diagnosis
    ↓
Recommend remediation
    ↓
Risk + policy check
    ↓
Human approval
    ↓
Execute controlled remediation
    ↓
Verify recovery
    ↓
Resolve or escalate
    ↓
Record complete audit history
```

The user must be able to understand:

- What happened.
- What evidence ORBIT found.
- What ORBIT thinks caused it.
- How confident ORBIT is.
- What action ORBIT proposes.
- Why the action is proposed.
- What risk it carries.
- Whether approval is required.
- What happened after execution.
- Whether recovery was verified.

---

## 5. Phase 1 Diagnosis Scenarios

The MVP will focus on three reproducible Kubernetes failure scenarios.

### Scenario 1 — CrashLoopBackOff

Expected workflow:

```text
Detect
  ↓
Collect pod state, events and logs
  ↓
Diagnose likely application/container failure
  ↓
Recommend restart
  ↓
Human approval
  ↓
Restart
  ↓
Verify recovery
```

### Scenario 2 — OOMKilled

Expected workflow:

```text
Detect
  ↓
Collect metrics, pod state and logs
  ↓
Diagnose memory exhaustion
  ↓
Recommend bounded remediation
  ↓
Human approval
  ↓
Execute
  ↓
Verify recovery
```

### Scenario 3 — ImagePullBackOff

Expected workflow:

```text
Detect
  ↓
Inspect Kubernetes events and deployment state
  ↓
Identify image/deployment problem
  ↓
Recommend rollback where appropriate
  ↓
Human approval
  ↓
Rollback
  ↓
Verify recovery
```

These scenarios are deliberately different so that ORBIT is evaluated on multiple failure classes rather than one repeated failure pattern.

---

## 6. Phase 1 Feature List

### 6.1 Frontend

**MUST HAVE**

- Login.
- Dashboard.
- Service list.
- Service health/status.
- Incident list.
- Incident details.
- Evidence view.
- Diagnosis view.
- Remediation recommendation.
- Approval screen.
- Execution status.
- Verification result.
- Audit history.

**NOT REQUIRED**

- Mobile application.
- Complex analytics dashboard.
- Enterprise multi-tenant UI.
- Advanced collaboration.
- Extensive dashboard customization.

### 6.2 Backend

**MUST HAVE**

- REST API.
- Authentication.
- Authorization.
- Project management.
- Service management.
- Deployment records.
- Incident records.
- Diagnosis records.
- Action records.
- Approval records.
- Audit records.
- AI-service communication.

### 6.3 AI Service

**MUST HAVE**

- Python AI service.
- FastAPI.
- LangGraph.
- LLM integration.
- Structured outputs.
- Intent parsing.
- Evidence-aware diagnosis.
- Tool calling.
- Structured remediation recommendations.

### 6.4 Kubernetes / DevOps

**MUST HAVE**

- Docker.
- Local Kubernetes.
- Two or three demo services.
- Deployment.
- Rollback.
- Restart.
- Bounded scaling.
- Kubernetes state inspection.
- Kubernetes events.
- Application logs.
- Prometheus metrics.
- Grafana visualization.
- GitHub Actions CI/CD.

### 6.5 Safety

**MUST HAVE**

- Allow-listed tools.
- Input/schema validation.
- RBAC.
- Risk classification.
- Policy checks.
- Human approval.
- Audit logging.
- Controlled execution boundary.

### 6.6 Verification

**MUST HAVE**

- Kubernetes health verification.
- Application health verification.
- Rollout/deployment verification.
- Metrics/error checks where relevant.
- Recovery result.
- Failed-verification handling.

---

## 7. Data Stored by the MVP

PostgreSQL will store ORBIT control-plane records:

- User
- Project
- Service
- Deployment
- Incident
- Diagnosis
- Action
- Approval
- AuditLog

PostgreSQL is **not** the telemetry database.

Operational telemetry remains with its appropriate systems:

```text
Kubernetes → state/events
Prometheus → metrics
Logging system → logs
PostgreSQL → ORBIT operational records + audit history
```

---

## 8. API and System Boundaries

The MVP uses:

- REST.
- JSON.
- Versioned API paths such as `/api/v1/...`.
- Structured requests and responses.

The communication boundaries are:

```text
React
  ↓ REST/JSON
Spring Boot
  ↓
 ├── PostgreSQL
 ├── Python AI Service
 └── Controlled Tool Layer
          ↓
      Kubernetes
```

Important security boundary:

```text
AI Agent
   ↓
Recommendation
   ↓
Policy / Risk Check
   ↓
Human Approval
   ↓
Controlled Tool
   ↓
Kubernetes
```

The AI must **not** directly execute arbitrary Kubernetes commands.

---

## 9. Technology Stack

| Area | Phase 1 |
|---|---|
| Backend | Java 21 + Spring Boot |
| Security | Spring Security |
| API | REST + JSON |
| Database | PostgreSQL |
| AI Service | Python + FastAPI |
| Agent Orchestration | LangGraph |
| LLM | LLM API supporting structured outputs/tool calling |
| Frontend | React + TypeScript |
| Containers | Docker |
| Kubernetes | Kind or Minikube |
| CI/CD | GitHub Actions |
| Metrics | Prometheus |
| Visualization | Grafana |
| Logs | Application/Kubernetes logs |
| Authorization | Application security + Kubernetes RBAC |
| Source Control | Git + GitHub |

The exact LLM model/provider and the final local Kubernetes runtime are implementation-time decisions and are not treated as permanent architectural commitments in this MVP document.

---

## 10. Phase 1 Evaluation

ORBIT will be evaluated using repeatable failure scenarios.

### Primary metrics

| Metric | Meaning |
|---|---|
| Detection Success | Did ORBIT recognize the incident? |
| Diagnosis Accuracy | Did ORBIT identify the likely cause correctly? |
| Action Success | Did the approved remediation execute correctly? |
| Recovery Success | Did the service recover? |
| Verification Accuracy | Did ORBIT correctly determine recovery status? |

Additional measurements:

- Diagnosis confidence.
- Time to diagnosis.
- Time to recovery.
- Number of remediation attempts.
- Human approval/rejection.
- Failed actions.
- False diagnoses.
- End-to-end success rate.

### Headline metric

**End-to-End Success**

> Percentage of test incidents for which ORBIT successfully completes incident → evidence → diagnosis → approved remediation → verified recovery.

A successful MVP should demonstrate this workflow reliably for the selected scenarios.

---

## 11. Phase 1 Definition of Done

Phase 1 is considered complete when the following can be demonstrated:

- A demo microservice can be deployed to the local Kubernetes environment.
- ORBIT can observe the selected operational failure.
- ORBIT can collect relevant evidence.
- ORBIT can diagnose the selected failure scenario.
- ORBIT can explain the diagnosis using evidence.
- ORBIT can recommend a supported remediation.
- The recommendation passes the defined policy/risk path.
- A human can approve or reject the action.
- Only an approved action can execute.
- The controlled tool performs the remediation.
- ORBIT verifies the result.
- The system records the complete operation in the audit history.
- The three primary failure scenarios can be reproduced and evaluated.

---

## 12. Explicit Phase 1 Out of Scope

The following are **not MVP requirements**:

- Multi-cloud provisioning.
- Simultaneous AWS + Azure + GCP support.
- Unrestricted infrastructure creation.
- Unrestricted shell access.
- Autonomous IAM/security changes.
- Production-grade self-healing.
- General-purpose durable memory.
- Fully autonomous multi-agent planning.
- Custom LLM training.
- Building a container scheduler.
- Building a metrics database.
- Building a general-purpose workflow engine.
- Cloud-scale observability.
- Reinforcement-learning optimization.
- Advanced canary deployment.
- Advanced incident memory.
- Large-scale multi-cluster management.

These belong to future work where appropriate.

---

## 13. MVP Freeze Rule

The Phase 1 scope is considered **FROZEN**.

New features should not be added simply because they are interesting.

If a new feature is proposed during implementation, it must be evaluated against:

1. Does it directly support the end-to-end MVP workflow?
2. Is it necessary for one of the three primary scenarios?
3. Can it fit within the 8–12 week target?
4. Does it create significant new learning or infrastructure overhead?
5. Does adding it require removing or delaying an existing MVP feature?

If the answer indicates that it threatens the core workflow or schedule, the feature moves to Phase 2.

---

## 14. Success Principle

The goal of Phase 1 is **not maximum feature count**.

The goal is:

> **One reliable, explainable, safe, human-approved, end-to-end Kubernetes incident diagnosis and recovery workflow.**

A smaller system that actually works, can be demonstrated, evaluated, documented, and open-sourced is more valuable than a larger system that remains incomplete.

---

## 15. Relationship to Future ORBIT

Phase 1 is the foundation for the larger ORBIT project.

```text
                 ORBIT
                   │
          ┌────────┴────────┐
          │                 │
      PHASE 1            PHASE 2+
     8–12 weeks          Expansion
          │                 │
          └────────┬────────┘
                   ↓
          Larger ORBIT Vision
```

Future capabilities may include:

- Additional planning/policy agents.
- Incident-history retrieval.
- Canary deployment.
- Fault injection.
- Additional LLM providers/local models.
- MCP-based tool surfaces.
- Limited autonomous low-risk healing.
- More advanced incident memory.
- Broader deployment and recovery capabilities.

These are intentionally excluded from the Phase 1 commitment.
