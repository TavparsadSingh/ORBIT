# ORBIT — Kubernetes Operations Specification

**Project:** ORBIT — Agentic AI-Powered DevOps Platform  
**Document:** Phase 1 Kubernetes Operations Specification  
**Scope:** Phase 1 Semester MVP  
**Target:** 8–12 weeks  
**Status:** FROZEN FOR PHASE 1

---

## 1. Purpose

This document defines the Kubernetes operations that ORBIT Phase 1 is allowed to perform and the controls surrounding those operations.

The purpose is to keep the infrastructure execution layer:

- Small.
- Explicit.
- Validated.
- Auditable.
- Reversible where practical.
- Separated from AI reasoning.

The Phase 1 operational model is:

```text
AI Recommendation
      ↓
Backend Validation
      ↓
Risk / Policy
      ↓
Human Approval
      ↓
Controlled Tool
      ↓
Kubernetes
      ↓
Fresh Evidence
      ↓
Verification
```

The agent must never receive unrestricted Kubernetes access.

---

# 2. Phase 1 Supported Operations

Phase 1 supports exactly three core remediation actions:

```text
restart_service
rollback_deployment
scale_service
```

These are the core remediation tools already defined in the ORBIT API/tool contract.

No additional remediation operation is required for the Phase 1 MVP.

---

# 3. Kubernetes Resources in Scope

The Phase 1 implementation primarily works with:

```text
Deployment
Pod
Service
ReplicaSet / deployment revision context
```

The exact resource set used by each operation depends on the implementation of the controlled tool.

Phase 1 does not attempt to provide a general-purpose Kubernetes administration interface.

---

# 4. Kubernetes Read Operations

Before mutation, ORBIT should be able to inspect the relevant state needed for diagnosis and validation.

Required conceptual read access includes:

```text
Get/list relevant workload state
Get pod state
Get deployment state
Get relevant events
Inspect replica state
Inspect rollout state
Inspect container status
```

These reads support both:

```text
Diagnosis
```

and:

```text
Validation / Verification
```

---

# 5. `restart_service`

## Purpose

Restart a supported service/workload when the diagnosis indicates that a restart is an appropriate bounded recovery action.

Conceptual request:

```text
restart_service
{
    serviceId
}
```

The service identifier must resolve to an allowed Kubernetes target.

---

## Preconditions

Before execution:

```text
Target exists
+
Target is authorized
+
Action is allowed
+
Parameters are valid
+
Policy permits action
+
Required approval exists
```

The controlled execution layer must enforce these conditions independently of the AI.

---

## Execution

The implementation may use an appropriate Kubernetes mechanism to restart the workload.

The exact Kubernetes command/API mechanism is an implementation detail.

The AI must not directly construct or execute the Kubernetes command.

---

## Verification

After restart:

```text
Restart
  ↓
Fresh Kubernetes state
  ↓
Pod readiness / workload health
  ↓
Application health
  ↓
Verification result
```

The system must not equate successful restart execution with successful recovery.

---

# 6. `rollback_deployment`

## Purpose

Rollback a supported deployment when evidence indicates that a recent deployment/revision is the likely source of the failure.

Conceptual request:

```text
rollback_deployment
{
    serviceId,
    revision
}
```

---

## Preconditions

The controlled layer must validate:

```text
Target exists
+
Revision is valid
+
Revision is associated with the target
+
Action is authorized
+
Policy permits rollback
+
Required approval exists
```

Rollback must not accept an arbitrary revision supplied without validation.

---

## Execution

The controlled tool performs the validated rollback through the Kubernetes API/tooling layer.

The AI does not receive direct Kubernetes credentials.

---

## Verification

After rollback:

```text
Rollback
   ↓
Fresh deployment state
   ↓
Rollout status
   ↓
Pod health
   ↓
Application health
   ↓
Relevant error/metric checks
   ↓
Verification
```

---

# 7. `scale_service`

## Purpose

Scale a supported service to a validated replica count when the evidence supports scaling as a reasonable remediation.

Conceptual request:

```text
scale_service
{
    serviceId,
    replicas
}
```

---

## Replica Bounds

Scaling must be constrained by configured safe limits.

Conceptually:

```text
MIN_REPLICAS ≤ requested replicas ≤ MAX_REPLICAS
```

Example:

```text
Allowed:
1 → 5 replicas

Rejected:
1 → 500 replicas
```

The exact Phase 1 limits are implementation/configuration values and should not be hard-coded into this document until finalized in the deployment configuration.

---

## Preconditions

Before execution:

```text
Target exists
+
Replica value is valid
+
Replica value is within bounds
+
Action is authorized
+
Policy permits action
+
Required approval exists
```

---

## Verification

After scaling:

```text
Scale
  ↓
Desired replicas
  ↓
Available replicas
  ↓
Ready pods
  ↓
Application health
  ↓
Relevant resource metrics
  ↓
Verification
```

---

# 8. Tool Allow-List

The Kubernetes execution layer must use an explicit allow-list.

Phase 1:

```text
ALLOWED
──────────────
restart_service
rollback_deployment
scale_service
```

Everything else is rejected unless explicitly added through a future scope decision.

This prevents the AI from turning the tool layer into unrestricted Kubernetes administration.

---

# 9. No Arbitrary `kubectl`

The following pattern is prohibited:

```text
AI
 ↓
"Run this kubectl command"
 ↓
Kubernetes
```

The required pattern is:

```text
AI
 ↓
Structured tool request
 ↓
Backend validation
 ↓
Policy
 ↓
Approval
 ↓
Known controlled operation
 ↓
Kubernetes
```

The exact Kubernetes API calls/commands belong inside the controlled implementation.

---

# 10. RBAC Boundary

Kubernetes permissions must follow least privilege.

The ORBIT execution identity should receive only the permissions required for the Phase 1 operations.

Conceptually:

```text
Read permissions
+
Limited mutation permissions
+
Restricted namespace/resource scope
```

It should not have unrestricted:

```text
cluster-admin
```

authority.

The exact Kubernetes `Role`, `ClusterRole`, `RoleBinding`, or equivalent configuration is an implementation artifact and should be finalized when the deployment manifests are created.

---

# 11. Namespace Boundary

Phase 1 should use a dedicated namespace for the ORBIT demo/workload environment where practical.

Conceptually:

```text
ORBIT
  ↓
Dedicated namespace
  ↓
Supported services/workloads
```

The execution identity should be restricted to the intended namespace/scope.

This reduces the blast radius of an implementation error.

---

# 12. Target Validation

Every mutation request must resolve its target before execution.

Validation should confirm:

```text
Does target exist?
        ↓
Is target supported?
        ↓
Is target in allowed scope?
        ↓
Is target owned/associated with the requested service?
        ↓
Are requested parameters valid?
```

If any required validation fails:

```text
REJECT
```

No Kubernetes mutation should occur.

---

# 13. Authorization

Application-level authorization and Kubernetes authorization are separate controls.

The ORBIT backend should determine whether the requesting user/service is allowed to perform the operation.

Kubernetes RBAC then provides an independent infrastructure-level boundary.

Conceptually:

```text
User Authorization
        +
ORBIT Policy
        +
Kubernetes RBAC
        ↓
Execution Allowed
```

All three should align with the intended scope.

---

# 14. Approval Boundary

For impactful actions:

```text
Recommendation
      ↓
Approval Required
      ↓
Human Approves
      ↓
Execution
```

The frontend approval state must not be trusted by itself.

The backend must verify that a valid approval exists before invoking the mutation tool.

---

# 15. Risk Classification

The three core operations are not necessarily equivalent in risk.

Conceptually:

```text
restart_service
    ↓
lower-risk bounded mutation

scale_service
    ↓
bounded resource-impacting mutation

rollback_deployment
    ↓
higher-impact deployment mutation
```

The policy layer remains responsible for the final risk/approval decision.

---

# 16. Idempotency and Repeated Actions

The system should prevent uncontrolled repeated remediation.

Before executing another mutation:

```text
Check current state
      ↓
Check previous action
      ↓
Check whether the requested state is already present
      ↓
Decide whether another action is justified
```

For example, if a service is already at the requested replica count, ORBIT should not repeatedly scale it without a valid reason.

---

# 17. Action State

Each remediation action should have a lifecycle.

Conceptually:

```text
PROPOSED
   ↓
PENDING_APPROVAL
   ↓
APPROVED
   ↓
RUNNING
   ↓
SUCCEEDED / FAILED
```

The action should also be associated with:

```text
Incident
User/initiator
Tool
Target
Parameters
Policy decision
Approval
Execution result
Verification result
```

This aligns with the existing ORBIT action/audit model.

---

# 18. Execution Failure

If a Kubernetes operation fails:

```text
Tool failure
    ↓
Record failure
    ↓
Collect fresh state
    ↓
Reassess
    ↓
Stop / Re-diagnose / Escalate
```

The agent must not assume the intended infrastructure state was achieved.

---

# 19. Verification Is Mandatory

Every Phase 1 mutation must have a verification stage.

```text
Mutation
   ↓
Fresh Kubernetes state
   ↓
Health checks
   ↓
Application-level checks where available
   ↓
Verification result
```

Possible results:

```text
SUCCESS
FAILED
INCONCLUSIVE
```

A successful Kubernetes API call is not sufficient evidence of recovery.

---

# 20. Verification by Operation

| Operation | Minimum verification focus |
|---|---|
| `restart_service` | Pod/workload state + readiness + application health |
| `rollback_deployment` | Revision + rollout + pod health + application health |
| `scale_service` | Desired/available replicas + readiness + application health |

Additional metrics/logs may be included when relevant to the incident.

---

# 21. Safety on Invalid Parameters

Invalid requests must fail closed.

Examples:

```text
Unknown service
        → REJECT

Unsupported tool
        → REJECT

Invalid revision
        → REJECT

Replica count outside bounds
        → REJECT

Missing approval
        → REJECT

Unauthorized target
        → REJECT
```

The system should never attempt a best-effort mutation for an invalid request.

---

# 22. Secrets and Credentials

The AI agent must not receive raw Kubernetes credentials.

Credentials/tokens must remain in the appropriate backend/tool execution environment.

The intended separation is:

```text
AI
 ↓
Structured request
 ↓
Backend
 ↓
Controlled Kubernetes client
 ↓
Kubernetes
```

not:

```text
AI
 ↓
Kubernetes token
 ↓
Cluster
```

---

# 23. Audit Requirements

Each mutation should record sufficient information to reconstruct what happened.

Minimum conceptual audit information:

```text
Incident
Tool
Target
Requested parameters
Requester / initiating context
Policy result
Approval result
Execution result
Verification result
Timestamp
```

This should connect to the broader ORBIT audit trail.

---

# 24. Phase 1 Kubernetes Non-Goals

The Kubernetes layer does not provide:

- Arbitrary `kubectl`.
- Cluster administration.
- RBAC modification by the agent.
- Namespace deletion.
- Secret management by the agent.
- Node administration.
- Persistent volume administration.
- Arbitrary resource creation/deletion.
- Network policy administration.
- Production multi-cluster management.

These are outside Phase 1.

---

# 25. Implementation Sequence

The Kubernetes execution layer should be implemented in this order:

```text
1. Local Kubernetes environment
        ↓
2. Demo workload
        ↓
3. Read-only state collection
        ↓
4. Kubernetes RBAC
        ↓
5. Controlled restart tool
        ↓
6. Controlled scale tool
        ↓
7. Controlled rollback tool
        ↓
8. Policy/approval integration
        ↓
9. Verification
        ↓
10. Failure testing
```

This keeps infrastructure risk low while the project is being built.

---

# 26. Phase 1 Acceptance Criteria

The Kubernetes operations layer is acceptable when:

```text
[ ] ORBIT can inspect required Kubernetes state.
[ ] ORBIT uses restricted Kubernetes permissions.
[ ] restart_service works for a supported workload.
[ ] scale_service works within configured bounds.
[ ] rollback_deployment works for a validated revision.
[ ] Invalid targets are rejected.
[ ] Invalid parameters are rejected.
[ ] Unsupported tools are rejected.
[ ] Missing approval prevents execution.
[ ] Policy failures prevent execution.
[ ] Arbitrary shell/kubectl execution is impossible through the agent path.
[ ] Kubernetes credentials are not exposed to the agent.
[ ] Every mutation produces an auditable action.
[ ] Every mutation triggers fresh verification.
[ ] Failed operations are detected.
[ ] Repeated uncontrolled remediation is prevented.
```

---

# 27. Final Kubernetes Principle

> **ORBIT does not give the AI Kubernetes access; ORBIT gives the AI a small set of validated operational capabilities.**

The Phase 1 infrastructure boundary is:

```text
AI Reasoning
     ↓
Structured Tool Request
     ↓
Validation
     ↓
Risk / Policy
     ↓
Human Approval
     ↓
Controlled Kubernetes Operation
     ↓
Fresh State
     ↓
Verification
     ↓
Audit
```

This is the Kubernetes execution boundary for the Phase 1 MVP.
