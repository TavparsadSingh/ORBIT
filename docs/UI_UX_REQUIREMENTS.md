# ORBIT — Phase 1 UI/UX Requirements

**Project:** ORBIT — Agentic AI-Powered DevOps Platform  
**Document:** Frontend and Operator Experience Reference  
**Scope:** Phase 1 Semester MVP  
**Target:** 8–12 weeks  
**Status:** FROZEN FOR PHASE 1

---

## 1. Purpose

This document defines what the ORBIT frontend must allow an operator to **see, understand, review, approve, and verify** during the Phase 1 workflow.

The UI is not intended to become a large enterprise dashboard.

Its purpose is to make the core ORBIT workflow clearly demonstrable:

```text
Incident
   ↓
Evidence
   ↓
Diagnosis
   ↓
Recommendation
   ↓
Risk / Policy
   ↓
Approval
   ↓
Execution
   ↓
Verification
   ↓
Recovery
```

This follows the project reference architecture, where the operator should be able to see the evidence-grounded reasoning and controlled action boundary rather than simply receiving an unexplained AI answer. fileciteturn32file2L394-L406

---

# 2. UI Design Principle

The Phase 1 interface should answer five questions quickly:

1. **What is wrong?**
2. **What evidence do we have?**
3. **What does ORBIT think is wrong?**
4. **What does ORBIT want to do, and is it safe?**
5. **Did the action actually recover the service?**

The UI should prioritize operational clarity over visual complexity.

---

# 3. Phase 1 Screens

The minimum Phase 1 interface consists of:

```text
1. Login
2. Dashboard
3. Services
4. Service Details
5. Incidents
6. Incident Details
7. Approval / Action Review
8. Verification Result
9. Audit History
```

These screens may be implemented as routes, tabs, or combined views as long as the required workflow remains clear.

---

# 4. Login

## Purpose

Provide authenticated access to ORBIT.

## Required elements

- Username/email field.
- Password field.
- Login button.
- Authentication error state.

## Success

After authentication, the user enters the ORBIT dashboard.

---

# 5. Dashboard

## Purpose

Provide an operational overview.

The dashboard should show:

- Number of services.
- Healthy/degraded/unhealthy services.
- Active incidents.
- Pending approvals.
- Recent actions.
- Recent verification outcomes.

Example:

```text
ORBIT
─────────────────────────────────────
Services       Incidents      Approvals
   3              1              1

Services
─────────────────────────────────────
orders          HEALTHY
payments        DEGRADED
inventory       HEALTHY

Active Incident
─────────────────────────────────────
payments
ImagePullBackOff
Pending diagnosis
```

The dashboard should link the operator directly to the affected incident.

---

# 6. Services Screen

## Purpose

Show the applications/services managed or observed by ORBIT.

Each service should show:

- Service name.
- Namespace.
- Current status.
- Current deployment/version where available.
- Active incident indicator.

Example:

```text
Service       Status       Incident
orders        Healthy      -
payments      Degraded     ImagePullBackOff
inventory     Healthy      -
```

---

# 7. Service Details

## Purpose

Give the operator contextual information about a service before investigating an incident.

Required information:

- Service name.
- Namespace.
- Workload.
- Current status.
- Deployment information.
- Relevant health information.
- Related incidents.

The UI should provide a clear path to:

```text
Investigate
```

when an operational problem is present.

---

# 8. Incidents Screen

## Purpose

Provide a list of current and historical incidents.

Each incident should show:

- Incident ID.
- Service.
- Failure/status.
- Source.
- Current workflow state.
- Created/detected time.
- Final outcome where available.

Example:

```text
Incident       Service       Status
INC-001        payments      PENDING_APPROVAL
INC-002        orders        RESOLVED
INC-003        inventory     INVESTIGATING
```

---

# 9. Incident Details — Primary Screen

The incident details screen is the most important Phase 1 screen.

It should present the complete operational workflow in one understandable view.

Recommended structure:

```text
┌──────────────────────────────────────────┐
│ Incident: INC-001                        │
│ Service: payments                        │
│ Status: Pending Approval                 │
├──────────────────────────────────────────┤
│ 1. INCIDENT                              │
│ What happened?                           │
├──────────────────────────────────────────┤
│ 2. EVIDENCE                              │
│ Kubernetes │ Events │ Logs │ Metrics     │
├──────────────────────────────────────────┤
│ 3. DIAGNOSIS                             │
│ Likely cause + confidence + evidence     │
├──────────────────────────────────────────┤
│ 4. RECOMMENDATION                        │
│ Proposed action + reason + risk          │
├──────────────────────────────────────────┤
│ 5. POLICY / APPROVAL                     │
│ Policy result + approval controls        │
├──────────────────────────────────────────┤
│ 6. EXECUTION                             │
│ Action + status                          │
├──────────────────────────────────────────┤
│ 7. VERIFICATION                          │
│ Health + rollout + metrics + outcome     │
└──────────────────────────────────────────┘
```

This screen should make the complete closed-loop workflow visible.

---

# 10. Incident Summary

At the top of the incident screen show:

- Incident ID.
- Service.
- Namespace.
- Failure type.
- Current state.
- Created time.
- Current workflow stage.

Example:

```text
INC-001
payments
ImagePullBackOff

Workflow:
Evidence → Diagnosis → Approval
```

---

# 11. Evidence View

The evidence section must make the AI's inputs inspectable.

## Evidence categories

```text
Kubernetes State
Kubernetes Events
Application Logs
Prometheus Metrics
Deployment Information
```

The project reference explicitly identifies Kubernetes API state, events, Prometheus metrics, logs, and deployment history as evidence sources. fileciteturn32file1L308-L319

## UI behavior

The operator should be able to:

- Expand/collapse evidence.
- View relevant events.
- View relevant logs.
- View metric summaries/charts.
- View deployment information.
- See which evidence supports the diagnosis.

The UI does not need to reproduce a complete Grafana experience.

---

# 12. Diagnosis View

The diagnosis section should show:

```text
Likely Cause
Confidence
Supporting Evidence
Explanation
```

Example:

```text
Likely Cause
ImagePullBackOff caused by unavailable container image.

Confidence
92%

Supporting Evidence
✓ Kubernetes event
✓ Deployment image
✓ Pod state

Explanation
The requested image could not be pulled successfully.
```

The objective is evidence-grounded explanation rather than displaying only a generated conclusion.

---

# 13. Recommendation View

The recommendation section should show:

- Proposed action.
- Target.
- Reason.
- Risk level.
- Approval requirement.
- Expected verification.

Example:

```text
Recommended Action
Rollback Deployment

Target
payments

Risk
HIGH

Approval
Required

Reason
Current deployment references an unavailable image.

Expected verification
Deployment becomes available and application health recovers.
```

---

# 14. Policy / Safety View

Before approval, the operator should be able to see:

```text
Action
Risk
Policy Result
Approval Requirement
```

Example:

```text
Action: Rollback Deployment
Risk: HIGH

Policy Check: PASSED

Approval: REQUIRED

Reason:
Action changes deployment state.
```

The interface must not imply that an AI recommendation is automatically authorized.

The project reference explicitly defines allow-listed tools, schema validation, RBAC, risk classification, policy checks, dry-run, human approval, and audit logging as safety controls. fileciteturn32file1L230-L243

---

# 15. Approval Screen

## Purpose

Allow a human operator to make the final decision before an impactful action.

Required controls:

```text
[ Approve ]
[ Reject ]
```

Optional:

```text
Comment
```

The operator should see the action and supporting information before approving.

Approval must be an explicit user action.

---

# 16. Execution View

After approval, the interface should show:

- Approved action.
- Target.
- Execution state.
- Execution result.
- Timestamp.

Example:

```text
Action
Restart Service

Status
EXECUTING

Target
payments
```

After completion:

```text
Execution
SUCCESS
```

or:

```text
Execution
FAILED
```

The UI must distinguish execution success from actual recovery.

---

# 17. Verification View

Verification must be visually separate from execution.

The project architecture requires mandatory post-mutation verification. fileciteturn32file2L423-L431

The UI should show checks such as:

```text
Kubernetes Health       ✓
Deployment Available    ✓
Application Health      ✓
Relevant Metrics        ✓
```

Final result:

```text
RECOVERY VERIFIED
```

or:

```text
RECOVERY FAILED
```

or:

```text
VERIFICATION INCONCLUSIVE
```

---

# 18. Failed Recovery UI

If verification fails, the interface should clearly communicate:

```text
Action completed
        ↓
Verification failed
        ↓
Recovery not confirmed
```

Available next step:

```text
Re-diagnose
```

or:

```text
Escalate
```

The UI must not encourage repeated uncontrolled remediation.

---

# 19. Audit History

The audit view should provide a chronological timeline.

Example:

```text
14:02  Incident created
14:02  Evidence collected
14:03  Diagnosis generated
14:03  Recommendation generated
14:03  Policy check passed
14:04  Approval requested
14:05  Action approved
14:05  Action executed
14:06  Verification started
14:06  Recovery verified
```

This demonstrates that ORBIT can reconstruct what happened.

---

# 20. UI States

The frontend must clearly distinguish:

```text
LOADING
SUCCESS
WARNING
ERROR
EMPTY
PENDING
```

For workflow operations, use the actual domain states rather than vague messages such as:

```text
"Something went wrong"
```

Prefer:

```text
"Verification failed: deployment is still unavailable."
```

where the backend provides sufficient information.

---

# 21. Notifications

Phase 1 does not require a complex notification system.

Simple in-application feedback is sufficient for:

- Action approved.
- Action rejected.
- Action started.
- Action completed.
- Verification completed.
- Verification failed.

---

# 22. Responsive Design

The Phase 1 interface should be usable on:

- Desktop.
- Laptop.

Mobile optimization is not a Phase 1 priority.

The project is intended primarily for technical demonstrations and operator workflows.

---

# 23. Visualization Requirements

Prometheus/Grafana remain the observability visualization layer.

ORBIT's UI only needs to present the relevant operational evidence required for the incident workflow.

The master reference explicitly states that ORBIT should focus engineering effort on interpreting and acting on telemetry rather than reinventing telemetry storage. fileciteturn32file3L493-L499

Therefore:

```text
Grafana
  → detailed observability

ORBIT UI
  → incident-focused evidence and decisions
```

---

# 24. Frontend Technology

The frozen Phase 1 frontend stack is:

```text
React
TypeScript
```

Tailwind CSS may be used for implementation convenience but is not a functional requirement. fileciteturn32file4L700-L704

---

# 25. UI Security Rules

The frontend must never contain:

- Kubernetes credentials.
- Database credentials.
- LLM provider secrets.
- Arbitrary shell execution.
- Direct Kubernetes API credentials.

The frontend communicates with the Spring Boot backend.

```text
React
  ↓
Spring Boot API
  ↓
Operational systems
```

---

# 26. Phase 1 UX Acceptance Criteria

The UI is acceptable when an operator can:

### UX-01

Log into ORBIT.

### UX-02

See registered services.

### UX-03

See an active incident.

### UX-04

Open the incident and understand what failed.

### UX-05

Inspect the relevant evidence.

### UX-06

See the AI diagnosis and its supporting evidence.

### UX-07

See the proposed remediation and risk.

### UX-08

Review policy/approval information.

### UX-09

Approve or reject an action.

### UX-10

See execution status.

### UX-11

See post-action verification.

### UX-12

Determine whether recovery succeeded.

### UX-13

Inspect the audit timeline.

---

# 27. Phase 1 UI Scope Rule

Do not add UI pages merely because they may look impressive.

A page should be included in Phase 1 only when it directly supports:

```text
Deploy / Operate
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

Everything else should be considered Phase 2 or future work unless it becomes necessary for the MVP.

---

# 28. Final UI Principle

> **The ORBIT interface should make the AI operational workflow understandable and auditable—not hide it behind a chatbot.**

The operator should be able to see:

```text
What happened?
      ↓
What evidence supports the diagnosis?
      ↓
What does ORBIT recommend?
      ↓
What is the risk?
      ↓
Who approved it?
      ↓
What happened after execution?
      ↓
Was recovery actually verified?
```

That is the core Phase 1 user experience.
