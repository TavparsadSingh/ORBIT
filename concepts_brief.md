# ORBIT Concepts Brief — First Proofable Release

**Mode:** BRAINSTORM  
**Author:** Tavparsad Singh  
**Date:** 2026-11-27 (Asia/Kolkata)

## Concept

Deliver one complete, operator-usable recovery loop against one local Kind cluster and one real Kubernetes Deployment. The operator registers the target, sees fresh live health and evidence with visible source and observation time, investigates an actual workload failure, receives a typed evidence-grounded recommendation, reviews and approves it, and the backend executes the approved bounded action and verifies recovery with a new live observation. Failure, stale evidence, missing approval, provider errors, or uncertain verification must stop the workflow or report an explicit non-success state.

The conversational agent is selectable between a local model and an API provider. It may use only bounded read-only backend tools and return typed recommendations. It receives no Kubernetes credentials and has no mutation authority. Approval is always a separate human decision enforced by the backend; controlled execution and post-action verification remain outside the agent.

This is the first increment toward a supported Kubernetes system, not a claim that broad workload compatibility or live cloud support is complete.

## Smallest coherent release boundary

**Include:**

- One Kind context, one namespace and one registered `Deployment` with an explicit selector.
- A reproducible, real workload failure scenario and a user-visible investigation trigger. A detected failure must be supported by current Kubernetes evidence, not an adapter shadow state or simulator record.
- Live health/evidence with source, observation timestamp, age/freshness, and a clear unavailable/UNKNOWN reason. Stale, pending or unreachable data cannot be presented as current healthy state.
- One supported path through typed diagnosis/recommendation, backend policy, human approve/reject, controlled allow-listed operation, audit linkage, and a fresh post-action observation. Recovery success is only the verification result, never the command result.
- One local and one API model-provider option behind the existing AI service boundary, with provider/model selection and failures visible. Secrets remain in server-side configuration; evidence transfer to an API provider must be disclosed to the operator.
- A short first-run path that explains target configuration and registration, how to trigger investigation, what evidence means, and how to approve or stop.

**Defer:** broad workload types, live multi-cloud validation, autonomous model actions, SaaS/onboarding, backup/restore, benchmark expansion, and frontend redesign. Preserve a small adapter boundary for future compatible Kubernetes targets, but do not build provider-specific provisioning, credential discovery, or a generalized multi-cloud management surface in this increment. Do not describe a contract test or simulator run as live cloud/Kubernetes evidence.

## Synthesis: codebase reuse and actual gaps

Reuse the existing `ClusterRuntime` seam, target/workload registration and validation, Kubernetes adapter, evidence gathering, policy/approval/action flow, and verification path. `KubernetesClusterAdapter` already reads Deployment/Pod state and verifies live rollout and pod readiness; it constrains mutations to allow-listed argv-based `kubectl` calls. The adapter also explicitly records `injectFault` as shadow state while leaving Kind untouched (`backend/src/main/java/com/orbit/backend/service/KubernetesClusterAdapter.java:48-51, 493-505`). `ServiceController.injectFault` persists an incident based on that synthetic path (`backend/src/main/java/com/orbit/backend/controller/ServiceController.java:120-128`). Therefore this endpoint cannot satisfy live failure acceptance. Existing demo microservices' real fault endpoint or a similarly bounded disposable Deployment fixture can supply the failure stimulus; the backend must independently observe and cite the resulting live state.

Current health reads are asynchronous/coalesced and can return cached, pending, cooldown, capacity-reached, or UNKNOWN states (`KubernetesClusterAdapter.java:164-216`). Keep these fail-closed semantics, but make age/source/reason understandable to operators. Verification already distinguishes SUCCESS, FAILED and INCONCLUSIVE from live deployment observations (`KubernetesClusterAdapter.java:958-1053`); acceptance must establish that its observation is newer than the executed action.

Current implementation evidence does not prove this release end to end. `STATUS.md` says Phase 0 is complete and Phase 1 is next; the full live registration → failure → approval → execution → verification loop remains an acceptance gate. The Phase 1 checklist states simulator data is not live verification and cloud remains contract-tested/live-unverified (`ORBIT_PHASE1_EGM_CHECKLIST_2026-11-27.md:150-153`). The plan also records that Compose does not currently activate the Kubernetes profile by default. The launch path must explicitly select the live adapter and label the source; simulator fallback must never look like live success.

The AI service currently centers on Ollama, and direct model screening is not proof of integrated provider support. The backend also fabricates fallback mutation recommendations when AI recommendation extraction fails, including a default rollback when diagnosis is absent (`backend/src/main/java/com/orbit/backend/controller/IncidentController.java:525-547`). Replace that user-facing ambiguity with an explicit no-recommendation/provider-failure result; never label deterministic fallback as an AI recommendation or let it imply evidence-grounded recovery.

## Acceptance evidence

1. Start the documented live profile and confirm the selected adapter/Kind context; unavailable cluster or misconfiguration fails visibly.
2. Register one Deployment only after live identity/selector validation; restart the backend and confirm the same target identity is retained.
3. Run the live proof with the frontend configured for the real backend (`VITE_USE_MOCK=false`); show health/evidence tied to that Deployment with source and `observedAt`, and display stale/unavailable states distinctly. Polling activity alone is not proof of Kubernetes provenance. Prevent stale/mock data from satisfying live acceptance.
4. Cause one real failure in the disposable workload. Confirm the backend observes the actual Kubernetes signal and the incident references that evidence. Prove the shadow `inject-fault` path is not the live-demo path.
5. Demonstrate both configured provider choices through the application path, typed-output validation, read-only bounded tool calls, and explicit behavior when a provider is unavailable or returns invalid data.
6. Prove an unapproved, altered/stale, invalid, or policy-denied action makes zero runtime mutation calls. Approve one specific action and execute only that action through the backend boundary.
7. Collect new post-action live evidence with observation time later than execution. Report SUCCESS only if the new evidence proves recovery; otherwise report FAILED or INCONCLUSIVE. Preserve action, approval, evidence and verification linkage in the audit trail.
8. Complete the flow through the documented operator entry point and clearly label the verified environment as local Kind. Cloud remains “live unverified.”

## Reviewer status

| Lens | Status | Main contribution |
| --- | --- | --- |
| `design_critic` | completed | Core-loop, AI-provider integration, host `kubectl` runtime dependency and infrastructure cost risks. |
| `codebase_details` | completed | Reuse map; live observability/freshness gaps; shadow fault and fallback-recommendation discrepancies. |
| `zoom_out` | completed | YAGNI boundary; reuse `ClusterRuntime` and existing typed AI contract; avoid generalized cloud/product surfaces. |
| `comprehension` | completed | First-run target setup, health vs liveness, failure trigger, chat/approval interaction, and provider disclosure need clarity. |
| `implementation_readiness` | completed | Ordered gates; live failure observation, provider choice and full Kind recovery loop remain key gaps. |
| `structural` | completed (limited) | Suggested brief structure and timestamp/evidence separation; source checkout unavailable to this reviewer. Its proposed “no credentials/mutation” contradiction was resolved by the confirmed scope: the conversational agent has no credentials or mutation authority, while a separate backend-controlled action may execute after human approval. |
| `inventive_catalyst` | completed (delayed report) | Identified mock-default/source visibility risk, recommendation fallback risk, and a minimal provider-selection seam. |

## Consolidated findings

### Major — Live failure detection and complete live loop are not yet demonstrated

The current Kind adapter's fault-injection route changes shadow state only. Existing live health observation and post-action verification provide reusable building blocks, but they do not establish a real failure stimulus, backend detection/incident creation from live evidence, or the complete authenticated loop. Keep the first acceptance path to one named Deployment/failure and prove it on Kind before expanding environments or workload types.

### Major — Model/provider path and fallback semantics need closure

Selectable local/API providers are required but not established by direct local-model screening or Ollama-only configuration. The current fallback can propose rollback/scale when AI output is missing. Preserve the existing typed AI boundary; make provider/model and fallback/error state explicit, reject invalid output, and produce no actionable recommendation when the provider result is absent or unusable.

### Major — Freshness and operational diagnosis must be visible

Existing health observation may be cached, pending or UNKNOWN. The frontend defaults to mock API mode (`frontend/src/config/env.ts:14`, `frontend/src/services/api/index.ts:6`), while the Services and Dashboard pages render status without source/time/stale state (`frontend/src/pages/ServicesPage.tsx:106`, `frontend/src/pages/DashboardPage.tsx:193`). Polling indicators do not establish live Kubernetes provenance. Require the proof run to select the real backend and show source, observed time/age, last refresh outcome, stale flag and human-readable reason. Keep process liveness separate from cluster/target readiness and per-workload health. Correlate workflow stages with incident/action IDs and provide sanitized failure reasons; never expose credential paths or secrets.

### Major — First-run operator path is underspecified

A first-time operator needs concrete instructions for kubeconfig/context and namespace configuration, target identity and selector discovery, registration, live health, investigation, approval and common validation errors. Define a deliberate user-triggered investigation flow for this increment rather than implying an always-running watcher.

### Nit — Keep infrastructure and feature surface minimal

Use the current adapter, evidence, approval and verification components. Treat Prometheus/Grafana enhancements, broad telemetry provider coverage, multiple workload/scenario matrices, cloud credential UX and generalized orchestration as follow-up unless one is necessary to prove the selected Kind loop. Implement local/API choice behind the existing AI service boundary and one typed contract; avoid separate agents or a generic provider registry. Keep the architecture extension seam small.

