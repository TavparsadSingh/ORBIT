# ORBIT — API & Tool Contracts

**Project:** ORBIT — Agentic AI-Powered DevOps Platform  
**Document:** Phase 1 API and Tool Contract Reference  
**Scope:** Phase 1 Semester MVP  
**Target:** 8–12 weeks  
**Status:** FROZEN FOR PHASE 1

---

## 1. Purpose

This document defines the communication contracts for the Phase 1 ORBIT system.

It covers:

- Frontend → Backend APIs.
- Backend → AI Service communication.
- AI tool-call contracts.
- Controlled Kubernetes operation contracts.
- Approval boundaries.
- Verification contracts.
- Common request/response rules.
- Error handling.

The purpose is to make implementation consistent across the frontend, Spring Boot backend, Python AI service, and controlled operational layer.

---

# 2. Contract Principle

The API architecture follows:

```text
React
  ↓
Spring Boot API
  ↓
AI Service
  ↓
Recommendation
  ↓
Policy / Approval
  ↓
Controlled Tool
  ↓
Kubernetes
  ↓
Verification
```

The frontend does not directly execute infrastructure operations.

The AI service does not receive unrestricted Kubernetes or shell access.

---

# 3. API Conventions

## 3.1 Base Path

All application APIs should use a versioned base path:

```text
/api/v1
```

## 3.2 Format

Requests and responses use:

```text
application/json
```

## 3.3 Authentication

Protected endpoints require an authenticated user/session according to the Phase 1 authentication implementation.

## 3.4 Error Format

API errors should follow one consistent structure:

```json
{
  "error": {
    "code": "ACTION_NOT_ALLOWED",
    "message": "The requested action is not permitted.",
    "details": {}
  }
}
```

The exact error-code enumeration may be extended during implementation without changing the architecture.

---

# 4. Resource Model

Phase 1 APIs are organized around these resources:

```text
Users
Projects
Services
Deployments
Incidents
Diagnoses
Actions
Approvals
Audit Logs
```

---

# 5. Authentication APIs

## 5.1 Login

```text
POST /api/v1/auth/login
```

### Request

```json
{
  "username": "operator",
  "password": "********"
}
```

### Response

```json
{
  "user": {
    "id": "user-123",
    "username": "operator",
    "role": "OPERATOR"
  },
  "session": {
    "authenticated": true
  }
}
```

The exact authentication mechanism may be finalized during implementation.

---

## 5.2 Current User

```text
GET /api/v1/auth/me
```

Returns the authenticated user's identity and role.

---

# 6. Project APIs

## 6.1 List Projects

```text
GET /api/v1/projects
```

Returns projects available to the authenticated user.

## 6.2 Project Details

```text
GET /api/v1/projects/{projectId}
```

Returns project metadata and associated services.

---

# 7. Service APIs

## 7.1 List Services

```text
GET /api/v1/projects/{projectId}/services
```

Returns registered Phase 1 services.

Example response:

```json
{
  "services": [
    {
      "id": "svc-orders",
      "name": "orders",
      "namespace": "orbit-demo",
      "status": "DEGRADED"
    }
  ]
}
```

## 7.2 Service Details

```text
GET /api/v1/services/{serviceId}
```

Returns service information and current operational state.

---

# 8. Incident APIs

## 8.1 Create Investigation

```text
POST /api/v1/incidents
```

### Request

```json
{
  "projectId": "project-1",
  "serviceId": "svc-orders",
  "source": "OPERATOR",
  "description": "Orders service appears unhealthy."
}
```

### Response

```json
{
  "incidentId": "inc-001",
  "status": "INVESTIGATING"
}
```

---

## 8.2 Get Incident

```text
GET /api/v1/incidents/{incidentId}
```

Returns the current incident state.

---

## 8.3 List Incidents

```text
GET /api/v1/projects/{projectId}/incidents
```

Returns incidents visible to the user.

---

# 9. Evidence API

Evidence collection may be initiated by the backend as part of investigation or diagnosis.

## 9.1 Collect Evidence

```text
POST /api/v1/incidents/{incidentId}/evidence
```

### Request

```json
{
  "serviceId": "svc-orders"
}
```

### Response

```json
{
  "incidentId": "inc-001",
  "evidence": {
    "kubernetes": {},
    "events": [],
    "logs": [],
    "metrics": {},
    "deployment": {}
  }
}
```

The exact evidence schemas will be finalized when the Kubernetes, logging, and Prometheus adapters are implemented.

---

# 10. Diagnosis API

## 10.1 Request Diagnosis

```text
POST /api/v1/incidents/{incidentId}/diagnosis
```

The backend gathers the required evidence and sends a structured diagnosis request to the AI service.

### Response

```json
{
  "diagnosisId": "diag-001",
  "incidentId": "inc-001",
  "status": "COMPLETED",
  "diagnosis": {
    "category": "CRASH_LOOP",
    "summary": "Container is repeatedly failing after startup.",
    "confidence": 0.91,
    "evidenceReferences": [
      "kubernetes.pod.status",
      "events.backoff",
      "logs.startup_error"
    ]
  }
}
```

The diagnosis must reference the evidence used to support it.

---

# 11. Recommendation API

## 11.1 Generate Recommendation

```text
POST /api/v1/incidents/{incidentId}/recommendation
```

### Response

```json
{
  "actionId": "action-001",
  "action": {
    "type": "RESTART",
    "targetServiceId": "svc-orders",
    "riskLevel": "MEDIUM",
    "approvalRequired": true,
    "reason": "Restart is a bounded recovery action supported by the observed failure."
  }
}
```

The recommendation is not execution.

It must pass through the policy and approval boundary.

---

# 12. Action APIs

## 12.1 Get Action

```text
GET /api/v1/actions/{actionId}
```

Returns the action state.

Possible states include:

```text
PROPOSED
PENDING_APPROVAL
APPROVED
REJECTED
EXECUTING
EXECUTED
FAILED
VERIFIED
```

---

## 12.2 Execute Action

```text
POST /api/v1/actions/{actionId}/execute
```

This endpoint must verify:

1. Action exists.
2. Action parameters are valid.
3. Action is allow-listed.
4. Policy permits execution.
5. Required approval exists.
6. User/session is authorized.

Only then can the controlled execution layer perform the operation.

The frontend should not provide arbitrary Kubernetes commands.

---

# 13. Approval APIs

## 13.1 Get Pending Approvals

```text
GET /api/v1/approvals/pending
```

Returns actions waiting for human approval.

## 13.2 Approve

```text
POST /api/v1/approvals/{approvalId}/approve
```

### Request

```json
{
  "comment": "Approved after reviewing the evidence."
}
```

## 13.3 Reject

```text
POST /api/v1/approvals/{approvalId}/reject
```

### Request

```json
{
  "comment": "Evidence is insufficient."
}
```

Approval/rejection must be recorded in the audit history.

---

# 14. Verification API

## 14.1 Start Verification

```text
POST /api/v1/actions/{actionId}/verify
```

The backend performs post-action verification using fresh operational evidence.

### Response

```json
{
  "verificationId": "verify-001",
  "status": "SUCCESS",
  "checks": {
    "kubernetesHealth": "HEALTHY",
    "deploymentState": "AVAILABLE",
    "applicationHealth": "HEALTHY",
    "relevantMetrics": "STABLE"
  }
}
```

Possible final verification outcomes:

```text
SUCCESS
FAILED
INCONCLUSIVE
```

---

# 15. Audit APIs

## 15.1 Incident Audit History

```text
GET /api/v1/incidents/{incidentId}/audit
```

Returns the chronological operational history.

Example:

```text
Incident Created
       ↓
Evidence Collected
       ↓
Diagnosis Created
       ↓
Recommendation Created
       ↓
Policy Evaluated
       ↓
Approval Granted
       ↓
Action Executed
       ↓
Verification Completed
```

---

# 16. Backend → AI Service Contract

The Spring Boot backend communicates with the Python AI service using a structured internal API.

Suggested base:

```text
POST /ai/v1/diagnose
```

The AI service should not depend on frontend-specific objects.

---

# 17. AI Diagnosis Request

Example:

```json
{
  "incident": {
    "id": "inc-001",
    "service": "orders",
    "description": "Service is repeatedly restarting."
  },
  "evidence": {
    "kubernetes": {},
    "events": [],
    "logs": [],
    "metrics": {},
    "deployment": {}
  }
}
```

The backend should provide only the relevant evidence needed for the diagnosis.

---

# 18. AI Diagnosis Response

The AI service returns structured data:

```json
{
  "diagnosis": {
    "category": "CRASH_LOOP",
    "summary": "Container repeatedly exits after startup.",
    "confidence": 0.91,
    "evidenceReferences": [
      "events.0",
      "logs.12",
      "kubernetes.pod.status"
    ]
  },
  "recommendation": {
    "tool": "restart_service",
    "parameters": {
      "serviceId": "svc-orders"
    },
    "reason": "Restart is an allow-listed bounded recovery action."
  }
}
```

The AI response is a **recommendation**, not an authorization to execute.

---

# 19. Tool Contract

Every operational tool must follow a defined contract.

Generic structure:

```json
{
  "tool": "restart_service",
  "riskLevel": "MEDIUM",
  "approvalRequired": true,
  "parameters": {},
  "validation": {},
  "execution": {},
  "verification": {}
}
```

---

# 20. Tool 1 — Restart Service

### Tool name

```text
restart_service
```

### Purpose

Restart a supported Kubernetes workload/service.

### Required parameters

```json
{
  "serviceId": "svc-orders"
}
```

### Validation

The system must verify:

- Service exists.
- Service belongs to the current project.
- Target is within the allowed scope.
- User/action is authorized.
- Tool is permitted by policy.

### Risk

```text
MEDIUM
```

### Approval

Required according to Phase 1 policy.

### Result

```json
{
  "success": true,
  "target": "svc-orders",
  "message": "Restart operation submitted."
}
```

---

# 21. Tool 2 — Rollback Deployment

### Tool name

```text
rollback_deployment
```

### Purpose

Rollback a supported deployment to a known previous revision.

### Required parameters

```json
{
  "serviceId": "svc-orders",
  "revision": 3
}
```

The implementation must define how valid revisions are selected and validated.

### Validation

The system must verify:

- Service exists.
- Deployment exists.
- Target revision is valid.
- Target belongs to the expected workload.
- Requested operation is within policy.

### Risk

```text
HIGH
```

### Approval

Explicit human approval required.

### Result

```json
{
  "success": true,
  "target": "svc-orders",
  "revision": 3
}
```

---

# 22. Tool 3 — Scale Service

### Tool name

```text
scale_service
```

### Purpose

Change the replica count within a predefined safe range.

### Required parameters

```json
{
  "serviceId": "svc-orders",
  "replicas": 3
}
```

### Validation

The system must verify:

- Service exists.
- Replica value is numeric.
- Replica value is within the configured bound.
- Target is authorized.
- Policy permits the operation.

Example boundary:

```text
minimumReplicas ≤ requestedReplicas ≤ maximumReplicas
```

The exact numerical limits are configuration decisions and should be defined before implementation.

### Risk

```text
MEDIUM
```

### Approval

Required according to Phase 1 policy.

### Result

```json
{
  "success": true,
  "target": "svc-orders",
  "requestedReplicas": 3
}
```

---

# 23. Tool Execution Boundary

The actual execution path must be:

```text
AI Recommendation
       ↓
Spring Boot
       ↓
Validate
       ↓
Risk Classification
       ↓
Policy
       ↓
Approval
       ↓
Tool Executor
       ↓
Kubernetes API
```

Never:

```text
AI
 ↓
Arbitrary kubectl
 ↓
Cluster
```

---

# 24. Verification Contract

Every remediation action must define what success means.

Example:

```json
{
  "actionId": "action-001",
  "target": "svc-orders",
  "checks": [
    "kubernetes_health",
    "deployment_available",
    "application_health",
    "relevant_metrics"
  ]
}
```

The verification system returns:

```json
{
  "status": "SUCCESS",
  "checks": {
    "kubernetes_health": "PASS",
    "deployment_available": "PASS",
    "application_health": "PASS",
    "relevant_metrics": "PASS"
  }
}
```

---

# 25. State Machine

The incident/action lifecycle should follow a controlled state transition.

```text
INCIDENT
   ↓
INVESTIGATING
   ↓
DIAGNOSED
   ↓
RECOMMENDED
   ↓
PENDING_APPROVAL
   ↓
APPROVED
   ↓
EXECUTING
   ↓
EXECUTED
   ↓
VERIFYING
   ↓
 ┌───────────────┬───────────────┐
 ▼               ▼               ▼
SUCCESS         FAILED       INCONCLUSIVE
```

A rejected action follows:

```text
PENDING_APPROVAL
       ↓
REJECTED
       ↓
STOP / RE-DIAGNOSE
```

---

# 26. Error Handling

The system should distinguish between:

### Validation failure

```text
INVALID_REQUEST
```

### Authorization failure

```text
FORBIDDEN
```

### Policy failure

```text
ACTION_NOT_ALLOWED
```

### Approval failure

```text
APPROVAL_REQUIRED
```

### Execution failure

```text
EXECUTION_FAILED
```

### Verification failure

```text
VERIFICATION_FAILED
```

### Verification uncertainty

```text
VERIFICATION_INCONCLUSIVE
```

Errors should be recorded in the relevant audit history.

---

# 27. Idempotency and Duplicate Actions

The execution layer should prevent accidental duplicate remediation where practical.

Before executing an action, the backend should verify:

- Current action state.
- Existing execution record.
- Approval state.
- Whether the action has already completed.

An already executed action should not silently execute again because of a duplicate frontend request.

---

# 28. API Security Rules

The following are mandatory boundaries:

```text
Frontend
   ✕
   │
   └── Direct Kubernetes access

Frontend
   ✕
   │
   └── Direct PostgreSQL access

AI
   ✕
   │
   └── Unrestricted Kubernetes access

AI
   ✕
   │
   └── Unrestricted shell execution
```

Only authorized backend/tool components communicate with operational infrastructure.

---

# 29. Contract Freeze

The Phase 1 contract is frozen at the **resource and workflow level**.

Implementation may refine:

- Exact DTO field names.
- Pagination.
- Additional response metadata.
- Error-code enumeration.
- Authentication implementation.
- Internal AI endpoint naming.
- Kubernetes adapter details.

Such refinements must not remove:

- Policy checks.
- Approval boundaries.
- Controlled tools.
- Verification.
- Auditability.

---

# 30. Phase 1 API/Tool Contract Summary

| Area | Contract |
|---|---|
| Frontend | REST/JSON |
| Backend | Spring Boot |
| AI service | Python/FastAPI |
| API version | `/api/v1` |
| Diagnosis | Structured evidence → structured diagnosis |
| Recommendation | Structured action proposal |
| Execution | Allow-listed tools only |
| Core tools | Restart, rollback, bounded scaling |
| Policy | Before execution |
| Approval | Required for impactful actions |
| Kubernetes | Controlled tool access |
| Verification | Fresh post-action evidence |
| Audit | Complete workflow history |
| Direct AI cluster access | No |
| Arbitrary shell | No |

---

# 31. Final Contract Principle

> **An API request may request an operation, an AI response may recommend an operation, but only the controlled execution layer—after validation, policy evaluation, and required approval—may change Kubernetes state.**

This is the central contract boundary for ORBIT Phase 1.
