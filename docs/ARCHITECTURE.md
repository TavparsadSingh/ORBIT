# ORBIT — Phase 1 Architecture

**Project:** ORBIT — Agentic AI-Powered DevOps Platform  
**Document:** Technical Architecture Reference  
**Scope:** Phase 1 Semester MVP  
**Target:** 8–12 weeks  
**Status:** FROZEN FOR PHASE 1

---

## 1. Purpose

This document defines the **technical architecture for the Phase 1 ORBIT MVP**.

It describes how the major components fit together, what each component is responsible for, how they communicate, and where the safety boundaries exist.

The architecture is intentionally designed around the frozen Phase 1 objective:

> **A controlled, evidence-grounded, human-approved end-to-end Kubernetes incident diagnosis and recovery workflow.**

---

# 2. Architectural Principle

ORBIT follows this operational pipeline:

```text
Intent
  ↓
Evidence
  ↓
Reasoning
  ↓
Risk / Policy
  ↓
Approval
  ↓
Action
  ↓
Verification
  ↓
Recovery / Rollback
```

The architecture must preserve this order.

The AI may reason about operational problems and recommend actions, but it must not bypass the policy, approval, and controlled execution boundaries.

---

# 3. High-Level Architecture

```text
                         ┌──────────────────┐
                         │      User        │
                         └────────┬─────────┘
                                  │
                                  ▼
                         ┌──────────────────┐
                         │ React Frontend   │
                         │   TypeScript     │
                         └────────┬─────────┘
                                  │
                              REST/JSON
                                  │
                                  ▼
                    ┌────────────────────────────┐
                    │   Spring Boot Backend      │
                    │        Control Plane       │
                    └───────┬──────────┬─────────┘
                            │          │
                ┌───────────┘          └──────────────┐
                ▼                                     ▼
       ┌─────────────────┐                    ┌───────────────┐
       │   PostgreSQL    │                    │ Python AI     │
       │ Control Records │                    │    Service    │
       └─────────────────┘                    └───────┬───────┘
                                                       │
                                                 Tool Requests
                                                       │
                                                       ▼
                                            ┌──────────────────┐
                                            │ Controlled Tool  │
                                            │     Layer        │
                                            └────────┬─────────┘
                                                     │
                                              Policy / Approval
                                                     │
                                                     ▼
                                            ┌──────────────────┐
                                            │    Kubernetes    │
                                            │     Cluster      │
                                            └────────┬─────────┘
                                                     │
                              ┌──────────────────────┼─────────────────────┐
                              ▼                      ▼                     ▼
                         Kubernetes              Logs               Prometheus
                         State/Events          /Application           Metrics
```

---

# 4. Component Responsibilities

## 4.1 React Frontend

The frontend is the operator-facing interface.

### Responsibilities

- Authentication interface.
- Dashboard.
- Service list.
- Service status.
- Incident list.
- Incident details.
- Evidence display.
- Diagnosis display.
- Remediation recommendation.
- Approval/rejection interface.
- Execution status.
- Verification result.
- Audit history.

### It does NOT

- Directly access Kubernetes.
- Directly access PostgreSQL.
- Directly execute remediation.
- Directly call the LLM for operational execution.

The frontend communicates through the backend API.

---

# 5. Spring Boot Backend

The Spring Boot application is the primary **control-plane backend**.

### Responsibilities

- Authentication and authorization.
- REST API.
- Request validation.
- Service/project management.
- Incident management.
- Coordination of evidence collection.
- Coordination with the AI service.
- Risk/policy coordination.
- Approval management.
- Action management.
- Verification coordination.
- Audit logging.
- Database access.

The backend acts as the main boundary between the user interface and operational services.

---

# 6. PostgreSQL

PostgreSQL stores ORBIT's operational/control-plane data.

### Phase 1 entities

```text
User
Project
Service
Deployment
Incident
Diagnosis
Action
Approval
AuditLog
```

### PostgreSQL should store

- Users and roles.
- Services.
- Deployment records.
- Incident records.
- Diagnosis records.
- Recommended/executed actions.
- Approval decisions.
- Audit history.

### PostgreSQL should NOT become

The primary telemetry store for Kubernetes metrics and logs.

Telemetry remains with the appropriate systems.

```text
Kubernetes → state/events
Prometheus → metrics
Logging → application logs
PostgreSQL → ORBIT operational records
```

---

# 7. Python AI Service

The Python service provides ORBIT's AI/agent capability.

### Phase 1 technologies

- Python.
- FastAPI.
- LangGraph.
- LLM integration.

### Responsibilities

- Interpret operational requests.
- Identify operational intent.
- Analyze structured evidence.
- Produce diagnosis.
- Produce supporting evidence references.
- Generate remediation recommendations.
- Request controlled tools where appropriate.
- Process verification results.

The AI service communicates with the backend through a defined service contract.

---

# 8. AI Agent Boundary

The AI agent is intentionally **not given unrestricted operational access**.

The safe architecture is:

```text
Operational Request
       ↓
AI Agent
       ↓
Evidence Analysis
       ↓
Diagnosis
       ↓
Recommendation
       ↓
Risk / Policy
       ↓
Human Approval
       ↓
Controlled Tool
       ↓
Kubernetes
```

Not:

```text
User
 ↓
LLM
 ↓
kubectl / shell
 ↓
Cluster
```

The second design is explicitly outside the Phase 1 architecture.

---

# 9. Controlled Tool Layer

The controlled tool layer provides the small set of operational capabilities that the agent is allowed to use.

### Phase 1 core tools

```text
restart_service
rollback_deployment
scale_service
```

Each tool must have:

- Defined input schema.
- Parameter validation.
- Allowed target/resource boundaries.
- Risk classification.
- Approval requirement.
- Execution behavior.
- Result schema.
- Failure handling.
- Verification requirements.

The tool layer is the boundary between **AI recommendations** and **real infrastructure changes**.

---

# 10. Policy and Approval Boundary

Operational actions pass through the safety path before execution.

```text
Recommendation
      ↓
Input Validation
      ↓
Risk Classification
      ↓
Policy Check
      ↓
Approval Required?
      │
   ┌──┴───┐
   │      │
  NO     YES
   │      │
   │   Human Review
   │      │
   │  ┌───┴───┐
   │  │       │
   │ Approve Reject
   │  │       │
   └──┤       ▼
      │      Stop
      ▼
   Execute
```

For impactful Phase 1 actions, human approval is required.

---

# 11. Kubernetes Boundary

Kubernetes is the infrastructure environment operated by ORBIT.

### ORBIT needs access to

- Workloads.
- Pods.
- Deployments.
- Events.
- Logs.
- Replica state.
- Rollout state.
- Health/status information.

### ORBIT can perform only defined Phase 1 operations

- Restart.
- Rollback.
- Bounded scaling.

Access should be controlled using Kubernetes RBAC.

---

# 12. Observability Architecture

ORBIT uses existing operational data sources rather than building a new observability system.

```text
                     Kubernetes
                         │
            ┌────────────┼────────────┐
            ▼            ▼            ▼
          State        Events        Logs
            │            │            │
            └────────────┼────────────┘
                         │
                         ▼
                Evidence Collection
                         ▲
                         │
                    Prometheus
                         │
                       Metrics
```

The evidence collector combines relevant signals into a structured evidence set.

---

# 13. Evidence Flow

The evidence flow is:

```text
Incident
   ↓
Identify target service
   ↓
Collect relevant evidence
   ├── Kubernetes state
   ├── Events
   ├── Logs
   ├── Metrics
   └── Deployment/version data
   ↓
Normalize / structure evidence
   ↓
AI diagnosis
```

The system should avoid sending irrelevant data to the AI where practical.

The goal is:

> **Relevant evidence → better diagnosis → safer action.**

---

# 14. Diagnosis Flow

```text
Incident
   ↓
Evidence Collector
   ↓
Structured Evidence
   ↓
AI Agent
   ↓
Diagnosis
   ├── Likely cause
   ├── Confidence
   ├── Supporting evidence
   └── Explanation
```

The diagnosis is stored as part of the incident workflow.

---

# 15. Remediation Flow

```text
Diagnosis
    ↓
Recommendation
    ↓
Risk Classification
    ↓
Policy Validation
    ↓
Human Approval
    ↓
Controlled Tool
    ↓
Kubernetes
    ↓
Execution Result
```

The action record should remain associated with the incident and diagnosis.

---

# 16. Verification Flow

Verification is a separate stage after execution.

```text
Remediation
     ↓
Wait for relevant state transition
     ↓
Collect fresh evidence
     ↓
Kubernetes health
     +
Application health
     +
Deployment / rollout state
     +
Relevant metrics/errors
     ↓
Verification
     ↓
SUCCESS / FAILED / INCONCLUSIVE
```

Verification must use fresh post-action information rather than assuming that execution success means recovery success.

---

# 17. Failed Recovery Flow

If verification fails:

```text
Execute Action
      ↓
Verify
      ↓
FAILED / INCONCLUSIVE
      ↓
Fresh Evidence
      ↓
Re-diagnosis or Escalation
```

The system must not create an uncontrolled infinite remediation loop.

---

# 18. Complete End-to-End Architecture Flow

```text
                         USER
                           │
                           ▼
                    ┌─────────────┐
                    │ React UI    │
                    └──────┬──────┘
                           │
                       REST/JSON
                           │
                           ▼
                  ┌─────────────────┐
                  │ Spring Boot     │
                  │ Control Plane   │
                  └────┬───────┬────┘
                       │       │
             ┌─────────┘       └─────────┐
             ▼                           ▼
       ┌───────────┐              ┌────────────┐
       │ PostgreSQL│              │ AI Service │
       └───────────┘              └─────┬──────┘
                                         │
                                  Evidence/Tools
                                         │
                                         ▼
                                ┌────────────────┐
                                │ Policy / Tool  │
                                │    Boundary    │
                                └───────┬────────┘
                                        │
                                  Approval
                                        │
                                        ▼
                                ┌──────────────┐
                                │  Kubernetes  │
                                └──────┬───────┘
                                       │
                         ┌─────────────┼─────────────┐
                         ▼             ▼             ▼
                       State         Logs         Metrics
                         │             │             │
                         └─────────────┼─────────────┘
                                       ▼
                                  Verification
                                       │
                                       ▼
                                  Final Result
                                       │
                                       ▼
                                  Audit Record
```

---

# 19. Security Boundaries

There are several important boundaries.

## User → Application

```text
User
 ↓
Authentication
 ↓
Authorization
 ↓
ORBIT API
```

## Application → Database

Only the backend accesses PostgreSQL.

## Backend → AI

The backend sends structured context to the AI service.

## AI → Tools

The AI can request only defined tools.

## Tools → Kubernetes

Operational permissions are controlled by Kubernetes RBAC.

The architecture therefore avoids giving the AI unrestricted infrastructure credentials.

---

# 20. Deployment Architecture

Phase 1 can run as a small set of containers.

```text
                  Local Machine
                       │
                 Kubernetes
                       │
        ┌──────────────┼──────────────┐
        ▼              ▼              ▼
   Frontend        Backend        AI Service
   Container       Container      Container
                       │              │
                       ▼              │
                   PostgreSQL         │
                       │              │
                       └──────────────┘

                   Operational Cluster
```

Prometheus and Grafana provide the observability layer required by the MVP.

The exact deployment manifests and local Kubernetes runtime are implementation details and will be documented separately.

---

# 21. CI/CD Architecture

The Phase 1 development pipeline is:

```text
Developer
    ↓
GitHub
    ↓
GitHub Actions
    ├── Build
    ├── Test
    ├── Package
    └── Build Docker Images
              ↓
        Container Registry
              ↓
         Kubernetes
              ↓
        Deploy / Update
```

The CI/CD pipeline should validate the system before deployment.

---

# 22. Phase 1 Failure-to-Architecture Mapping

| Failure | Evidence | Primary Diagnosis | Example Action |
|---|---|---|---|
| CrashLoopBackOff | Pod state, events, logs | Application/container failure | Restart |
| OOMKilled | Pod state, memory metrics, logs | Memory exhaustion | Bounded remediation |
| ImagePullBackOff | Events, image/deployment state | Image/deployment problem | Rollback where appropriate |

These are the primary Phase 1 evaluation scenarios.

---

# 23. Architectural Constraints

Phase 1 architecture is intentionally constrained.

### Required

- One primary AI agent.
- Local Kubernetes.
- REST/JSON.
- Spring Boot backend.
- Python AI service.
- PostgreSQL.
- Controlled tools.
- Human approval.
- Verification.
- Auditability.

### Not required

- Kafka/event bus.
- GraphQL.
- gRPC.
- Multi-agent orchestration.
- Multi-cloud infrastructure.
- Advanced distributed tracing.
- Complex microservice decomposition.

The purpose is to keep the architecture implementable within the 8–12 week target.

---

# 24. Architecture Extension Points

The architecture should allow future additions without changing the fundamental control loop.

Potential future extensions include:

```text
Additional evidence sources
          ↓
      Evidence Layer

Additional agents
          ↓
      Agent Layer

Additional tools
          ↓
      Tool Layer

Incident history
          ↓
      Memory Layer

Canary deployment
          ↓
   Deployment Layer

Fault injection
          ↓
   Evaluation Layer

MCP
          ↓
   Tool/Context Interface
```

These are future extension points, not Phase 1 dependencies.

---

# 25. Architecture Decision Summary

| Decision | Phase 1 |
|---|---|
| Frontend | React + TypeScript |
| Backend | Spring Boot |
| AI Service | Python + FastAPI |
| Agent | LangGraph + LLM |
| Database | PostgreSQL |
| API | REST + JSON |
| Infrastructure | Local Kubernetes |
| Metrics | Prometheus |
| Visualization | Grafana |
| Logs | Kubernetes/application logs |
| Tools | Allow-listed controlled tools |
| Safety | Policy + risk + approval |
| Execution | Kubernetes API/tool layer |
| Verification | Post-action health checks |
| CI/CD | GitHub Actions |
| Containers | Docker |
| AI direct cluster access | No |
| Frontend direct cluster access | No |
| Unrestricted shell execution | No |

---

# 26. Final Architecture Principle

The most important architectural rule is:

> **ORBIT separates reasoning from execution.**

```text
AI
 ↓
Think / Diagnose / Recommend
 ↓
Safety Boundary
 ↓
Human Approval
 ↓
Controlled Execution
 ↓
Verify
```

This separation is the foundation of ORBIT's safety, auditability, and research value.

---

## Architecture Freeze

The Phase 1 architecture is considered **frozen** at this level.

Implementation may refine:

- class names,
- endpoint details,
- internal module structure,
- database column definitions,
- Kubernetes manifests,
- UI layouts,
- exact LLM/provider configuration,

without changing the fundamental architecture defined here.

Any change that alters a major system boundary or the safety/execution model requires an explicit architecture decision.
