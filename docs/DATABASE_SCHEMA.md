# ORBIT — Phase 1 Database Schema

**Project:** ORBIT — Agentic AI-Powered DevOps Platform  
**Document:** PostgreSQL Database Schema Reference  
**Scope:** Phase 1 Semester MVP  
**Target:** 8–12 weeks  
**Status:** FROZEN FOR PHASE 1

---

## 1. Purpose

This document defines the Phase 1 PostgreSQL control-plane data model for ORBIT.

The database stores ORBIT's application and operational workflow records.

It does **not** replace Kubernetes, Prometheus, or the application logging system as the primary telemetry store.

The core relationship is:

```text
User
  ↓
Project
  ↓
Service
  ↓
Incident
  ↓
Diagnosis
  ↓
Action
  ↓
Approval
  ↓
Verification
  ↓
AuditLog
```

---

# 2. Database Responsibility

PostgreSQL stores:

- Authentication-related user records.
- Roles/authorization information required by the application.
- Projects.
- Services.
- Deployment records.
- Incidents.
- Diagnoses.
- Remediation actions.
- Approval decisions.
- Audit records.

External systems remain responsible for their native operational data:

```text
Kubernetes
    → workload state, pod state, events

Prometheus
    → metrics

Application / Kubernetes logging
    → logs

PostgreSQL
    → ORBIT control-plane records
```

---

# 3. Core Entities

Phase 1 requires the following core entities:

```text
users
projects
services
deployments
incidents
diagnoses
actions
approvals
audit_logs
```

---

# 4. Entity Relationship Overview

```text
┌──────────┐
│  users   │
└────┬─────┘
     │
     │ owns / participates
     ▼
┌────────────┐
│  projects  │
└─────┬──────┘
      │
      ▼
┌────────────┐
│  services  │
└─────┬──────┘
      │
      ├──────────────► deployments
      │
      ▼
┌────────────┐
│  incidents │
└─────┬──────┘
      │
      ├──────────────► diagnoses
      │
      └──────────────► actions
                           │
                           ▼
                       approvals

incidents / actions / approvals
              │
              ▼
          audit_logs
```

---

# 5. `users`

Stores ORBIT application users.

## Purpose

Supports authentication, authorization, and attribution of human actions.

## Proposed fields

| Field | Type | Constraint |
|---|---|---|
| id | UUID | Primary key |
| username | VARCHAR | Unique, not null |
| password_hash | VARCHAR | Not null if password authentication is used |
| role | VARCHAR / ENUM | Not null |
| created_at | TIMESTAMP | Not null |
| updated_at | TIMESTAMP | Not null |
| active | BOOLEAN | Not null |

## Roles

Phase 1 requires at least:

```text
OPERATOR
ADMIN
```

The exact authentication implementation may determine additional technical fields.

---

# 6. `projects`

Represents an ORBIT project/environment grouping.

## Proposed fields

| Field | Type | Constraint |
|---|---|---|
| id | UUID | Primary key |
| name | VARCHAR | Unique |
| description | TEXT | Nullable |
| created_at | TIMESTAMP | Not null |
| updated_at | TIMESTAMP | Not null |

A project can contain multiple services.

---

# 7. Project/User Relationship

If the Phase 1 implementation requires multiple users per project, a join table can be introduced:

```text
project_users
```

with:

| Field | Type |
|---|---|
| project_id | UUID |
| user_id | UUID |
| role | VARCHAR |

This should be added only if required by the selected authorization design.

For a minimal MVP, authorization may remain application-role based.

---

# 8. `services`

Represents Kubernetes-backed services monitored/managed by ORBIT.

## Proposed fields

| Field | Type | Constraint |
|---|---|---|
| id | UUID | Primary key |
| project_id | UUID | Foreign key |
| name | VARCHAR | Not null |
| namespace | VARCHAR | Not null |
| workload_name | VARCHAR | Not null |
| workload_kind | VARCHAR | Not null |
| created_at | TIMESTAMP | Not null |
| updated_at | TIMESTAMP | Not null |

## Relationship

```text
project 1 ─────── N services
```

A service belongs to one project.

---

# 9. `deployments`

Stores deployment/version information needed by ORBIT's operational workflow.

## Proposed fields

| Field | Type | Constraint |
|---|---|---|
| id | UUID | Primary key |
| service_id | UUID | Foreign key |
| revision | INTEGER | Not null |
| image | VARCHAR | Not null |
| status | VARCHAR | Not null |
| deployed_at | TIMESTAMP | Not null |
| metadata | JSONB | Nullable |

The deployment record provides ORBIT with a control-plane representation of relevant deployment information.

Kubernetes remains the authoritative source for live deployment state.

---

# 10. `incidents`

Represents an operational investigation.

## Proposed fields

| Field | Type | Constraint |
|---|---|---|
| id | UUID | Primary key |
| project_id | UUID | Foreign key |
| service_id | UUID | Foreign key |
| source | VARCHAR | Not null |
| description | TEXT | Nullable |
| status | VARCHAR | Not null |
| detected_at | TIMESTAMP | Not null |
| resolved_at | TIMESTAMP | Nullable |
| created_by | UUID | Foreign key, nullable |
| created_at | TIMESTAMP | Not null |
| updated_at | TIMESTAMP | Not null |

## Example statuses

```text
INVESTIGATING
DIAGNOSED
RECOMMENDED
PENDING_APPROVAL
EXECUTING
VERIFYING
RESOLVED
FAILED
ESCALATED
```

The exact state machine should remain consistent with the API/tool contract.

---

# 11. Evidence Storage

Phase 1 should avoid duplicating all Kubernetes logs and Prometheus metrics into PostgreSQL.

The incident can store **references and relevant structured evidence metadata**.

For example, an incident/evidence record may contain:

```text
source
source_reference
collected_at
summary
metadata
```

If a separate evidence table is required during implementation, the recommended conceptual structure is:

```text
incident_evidence
```

with:

| Field | Type |
|---|---|
| id | UUID |
| incident_id | UUID |
| source | VARCHAR |
| reference | TEXT |
| summary | TEXT |
| metadata | JSONB |
| collected_at | TIMESTAMP |

The full telemetry remains in its source system.

---

# 12. `diagnoses`

Stores AI-generated diagnosis results associated with incidents.

## Proposed fields

| Field | Type | Constraint |
|---|---|---|
| id | UUID | Primary key |
| incident_id | UUID | Foreign key |
| category | VARCHAR | Not null |
| summary | TEXT | Not null |
| confidence | DECIMAL | Nullable |
| evidence_references | JSONB | Not null |
| explanation | TEXT | Nullable |
| model_metadata | JSONB | Nullable |
| created_at | TIMESTAMP | Not null |

## Important

A diagnosis should retain references to the evidence supporting it.

This allows the operator to understand:

```text
Diagnosis
    ↓
Supporting Evidence
```

rather than receiving an unsupported AI conclusion.

---

# 13. `actions`

Stores remediation recommendations and execution records.

## Proposed fields

| Field | Type | Constraint |
|---|---|---|
| id | UUID | Primary key |
| incident_id | UUID | Foreign key |
| diagnosis_id | UUID | Foreign key |
| action_type | VARCHAR | Not null |
| target_service_id | UUID | Foreign key |
| parameters | JSONB | Not null |
| reason | TEXT | Not null |
| risk_level | VARCHAR | Not null |
| approval_required | BOOLEAN | Not null |
| status | VARCHAR | Not null |
| execution_result | JSONB | Nullable |
| created_at | TIMESTAMP | Not null |
| executed_at | TIMESTAMP | Nullable |

## Phase 1 action types

```text
RESTART
ROLLBACK
SCALE
```

No arbitrary command should be represented as a generic executable action.

---

# 14. `approvals`

Stores human approval decisions.

## Proposed fields

| Field | Type | Constraint |
|---|---|---|
| id | UUID | Primary key |
| action_id | UUID | Foreign key |
| requested_at | TIMESTAMP | Not null |
| decided_at | TIMESTAMP | Nullable |
| decided_by | UUID | Foreign key, nullable |
| decision | VARCHAR | Not null |
| comment | TEXT | Nullable |

## Decisions

```text
APPROVED
REJECTED
```

The approval record is part of the safety boundary.

---

# 15. `audit_logs`

Stores the chronological operational history.

## Proposed fields

| Field | Type | Constraint |
|---|---|---|
| id | UUID | Primary key |
| incident_id | UUID | Foreign key, nullable |
| action_id | UUID | Foreign key, nullable |
| user_id | UUID | Foreign key, nullable |
| event_type | VARCHAR | Not null |
| event_data | JSONB | Nullable |
| created_at | TIMESTAMP | Not null |

## Example event types

```text
INCIDENT_CREATED
EVIDENCE_COLLECTED
DIAGNOSIS_CREATED
RECOMMENDATION_CREATED
POLICY_EVALUATED
APPROVAL_REQUESTED
ACTION_APPROVED
ACTION_REJECTED
ACTION_STARTED
ACTION_COMPLETED
ACTION_FAILED
VERIFICATION_STARTED
VERIFICATION_COMPLETED
INCIDENT_RESOLVED
INCIDENT_ESCALATED
```

---

# 16. Verification Data

Phase 1 verification results can be stored as part of the action record or in a dedicated table if the implementation requires multiple verification attempts.

Recommended conceptual entity:

```text
verification_results
```

Potential fields:

| Field | Type |
|---|---|
| id | UUID |
| action_id | UUID |
| status | VARCHAR |
| checks | JSONB |
| summary | TEXT |
| created_at | TIMESTAMP |

Possible status values:

```text
SUCCESS
FAILED
INCONCLUSIVE
```

For the minimal MVP, storing the final verification result with the action may be sufficient.

---

# 17. Relationships

## User → Incidents

A user may create multiple incidents.

```text
users 1 ─────── N incidents
```

## Project → Services

```text
projects 1 ─────── N services
```

## Service → Deployments

```text
services 1 ─────── N deployments
```

## Service → Incidents

```text
services 1 ─────── N incidents
```

## Incident → Diagnoses

```text
incidents 1 ─────── N diagnoses
```

Multiple diagnoses may exist if re-diagnosis occurs.

## Incident → Actions

```text
incidents 1 ─────── N actions
```

## Diagnosis → Actions

```text
diagnoses 1 ─────── N actions
```

## Action → Approval

```text
actions 1 ─────── N approvals
```

Normally a Phase 1 action will have one active approval decision.

## Incident/Action → Audit Logs

```text
incident/action 1 ─────── N audit_logs
```

---

# 18. Referential Integrity

Foreign-key relationships should be enforced where appropriate.

Important relationships:

```text
services.project_id
    → projects.id

deployments.service_id
    → services.id

incidents.project_id
    → projects.id

incidents.service_id
    → services.id

diagnoses.incident_id
    → incidents.id

actions.incident_id
    → incidents.id

actions.diagnosis_id
    → diagnoses.id

actions.target_service_id
    → services.id

approvals.action_id
    → actions.id
```

Deletion behavior must be selected carefully so that audit history is not accidentally destroyed.

---

# 19. Auditability Requirements

The database must preserve enough information to answer:

### What happened?

```text
Incident
```

### What evidence was considered?

```text
Evidence references
```

### What did ORBIT diagnose?

```text
Diagnosis
```

### What did ORBIT recommend?

```text
Action
```

### Why was the action allowed?

```text
Risk / Policy / Approval
```

### Who approved it?

```text
Approval
```

### What actually happened?

```text
Execution result
```

### Did recovery succeed?

```text
Verification
```

### When did each event happen?

```text
Audit log timestamps
```

---

# 20. Data Integrity Rules

The application should enforce the following:

1. An action cannot be marked approved without an approval record.
2. An approval must reference an existing action.
3. An action must belong to an existing incident.
4. A diagnosis must belong to an existing incident.
5. A service must belong to an existing project.
6. A deployment must belong to an existing service.
7. An execution result must reference the action that produced it.
8. Verification must reference the action being verified.
9. Audit records should not be silently deleted as part of normal workflow operations.

---

# 21. Indexing Strategy

Phase 1 should create indexes for frequently queried relationships.

Recommended candidates:

```text
services(project_id)

deployments(service_id)

incidents(project_id)

incidents(service_id)

incidents(status)

diagnoses(incident_id)

actions(incident_id)

actions(status)

approvals(action_id)

approvals(decision)

audit_logs(incident_id)

audit_logs(action_id)

audit_logs(created_at)
```

The final index set should be based on actual query patterns.

---

# 22. Database and Telemetry Boundary

This boundary is important:

```text
                ORBIT
                  │
       ┌──────────┴──────────┐
       │                     │
 Control Plane          Observability
       │                     │
 PostgreSQL          ┌───────┼────────┐
                     │       │        │
                 Kubernetes Logs  Prometheus
```

Do not turn PostgreSQL into a duplicate metrics/logging database merely for convenience.

---

# 23. Example Incident Record

Conceptually:

```json
{
  "id": "inc-001",
  "serviceId": "svc-orders",
  "status": "PENDING_APPROVAL",
  "description": "Orders service is repeatedly restarting."
}
```

Associated records:

```text
Incident
  ↓
Evidence references
  ↓
Diagnosis
  ↓
Action
  ↓
Approval
  ↓
Execution
  ↓
Verification
  ↓
Audit history
```

---

# 24. Migration Strategy

Database schema changes should be version-controlled.

A migration tool should be selected during implementation, for example:

```text
Flyway
```

or another equivalent approach already supported by the project.

The important requirement is:

> **The database schema must be reproducible from version-controlled migrations.**

Do not rely on manually creating tables in a local PostgreSQL instance.

---

# 25. Seed Data

The Phase 1 environment should provide minimal seed/demo data sufficient to demonstrate:

- One project.
- 2–3 services.
- Representative deployments.
- One operator/admin account through the chosen authentication setup.

Seed data must not contain real secrets.

---

# 26. Phase 1 Schema Freeze

The following data concepts are frozen for Phase 1:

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

Evidence and verification may be implemented either as dedicated tables or as structured fields where that is sufficient for the MVP.

This flexibility exists to prevent unnecessary database complexity while preserving the required workflow.

---

# 27. Future Schema Extensions

Phase 2 may introduce additional entities for:

- Incident history.
- Similar-incident retrieval.
- Advanced evidence.
- Fault-injection experiments.
- Benchmark runs.
- Canary deployments.
- Expanded remediation.
- Operational memory.

These should not be added to the Phase 1 schema unless required by the actual MVP implementation.

---

# 28. Final Database Principle

> **PostgreSQL is ORBIT's control-plane and workflow database, not its observability backend.**

The database must make the operational chain traceable:

```text
Incident
   ↓
Evidence
   ↓
Diagnosis
   ↓
Action
   ↓
Approval
   ↓
Execution
   ↓
Verification
   ↓
Audit
```

This structure provides the persistence required for a safe, auditable Phase 1 ORBIT workflow while keeping the implementation small enough for the 8–12 week target.
