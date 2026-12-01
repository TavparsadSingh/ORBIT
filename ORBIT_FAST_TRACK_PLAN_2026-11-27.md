# ORBIT Fast Track — Real Workload, Safe Recovery

**Date:** 2026-11-27 (Asia/Kolkata)  
**Branch:** `agent/deepseek-phase1`  
**Baseline:** `c28ab96a24b33269db9e32138c9f7d2b9da634c6`  
**EGM source brief:** [concepts_brief.md](concepts_brief.md)  
**Long-term plan:** [ORBIT_WHOLE_SYSTEM_EGM_PLAN_2026-11-26.md](ORBIT_WHOLE_SYSTEM_EGM_PLAN_2026-11-26.md)

## Goal

Deliver a system people can point at a supported Kubernetes `Deployment` and use to inspect real state, ask a conversational AI agent about that evidence, review a safe recommendation, explicitly approve it, and verify the real result. Local Kind is the first complete acceptance environment. The target/credential contract remains suitable for compatible kubeconfig-based clusters, but no cloud environment is called verified until it passes the same live workflow.

The live workflow must never display simulator state, browser mock data, guessed health, synthetic evidence, or a model-generated action as if it were observed or executed. Tests may use mocks. Live mode fails visibly when its configured service, cluster, evidence, or model provider is unavailable.

## Execution status — 2026-11-27 23:32 IST

- **Gate 1:** Phase 1 source/test work is present on the current worktree. Target/profile work passed the 136-test backend suite and earlier authenticated Kind target/health smoke, but remains a release gate until the current branch is reconciled and the full supported profile workflow is rerun.
- **Gate 2:** Backend regression work now detects incomplete Deployment rollouts, disables shadow-only live fault injection, requires fresh observed Kubernetes failure state for incident creation, and rejects missing AI recommendations without inventing an action. Focused 45/45 and full backend 136 tests passed (2 existing Windows permission skips). Kind nodes and baseline Deployments are currently Ready. Real failure, incident evidence, and approved recovery are still unverified.
- **Gate 3:** Open. Separate AI-provider implementation work is assigned to an isolated DeepSeek worktree; the frontend provider/agent surface is assigned to an isolated OpenCode worktree. The configured interface must be agreed before integration.
- **Gate 4:** Open. Do not claim fast-track completion until the end-to-end acceptance sequence below is run and recorded.
- **Next implementation:** Add Ollama/OpenAI-compatible provider selection and bounded conversational investigation, set the application to live mode by default, show source/freshness, then run the isolated real Kind failure → live investigation → human-approved rollback → fresh verification workflow.
- **Repository boundary:** `docs/` remains read-only. Record each subsequent change and verification in `ORBIT_IMPLEMENTATION_LOG_2026-11-27.md`.

## Scope kept in this release

- Project-scoped Kubernetes target with operator-managed, read-only kubeconfig, exact context and namespace allowlist.
- Generic `Deployment` registration with exact selector validation; no image, replica count, or health values invented.
- Fresh Kubernetes Deployment/Pod/Event/log evidence with source, observation time, stale/pending state, and an honest unavailable reason. Prometheus is optional; absent metrics stay absent.
- A user-triggered investigation that creates an incident only after live evidence confirms a failure. Healthy, stale, unknown, or unreachable workloads create no incident.
- A conversational agent with one provider interface and a user-selectable configured provider: local Ollama or an OpenAI-compatible API. Provider/model/errors are visible. API keys stay on the server. Evidence sent to an external API is disclosed.
- Bounded read-only agent tools; the model cannot access kubeconfig/credentials or execute actions. The backend validates typed proposals and owns policy, approval, execution, fresh verification, and audit.
- One first-run guide and reproducible local Kind workflow using real microservice and Kubernetes observations. Live failure is triggered against an isolated Kind demo Deployment (for example, a bad image revision) and recovered through ORBIT’s approved rollback path.

## Implementation status — 2026-11-28

- Gate 2 code changes and their backend/frontend regression tests are in place. Kind currently reports all nodes Ready and demo Deployments available, but the live failure-to-recovery acceptance sequence has not been run.
- Gate 3 has provider routing (Ollama and OpenAI-compatible API), a read-only evidence-grounded chat endpoint, configured-provider UI selection, external-evidence consent, and fail-closed provider errors. AI unit suite passes. No external API credentials/provider are configured, and the full running backend-to-AI-to-model path has not been verified.
- **Local context tuning in progress:** the local default is being aligned to the installed `qwen3.5:4b-q4_K_M`, with configurable `OLLAMA_NUM_CTX=16384`, bounded generation, and an aggregate 32 KiB prompt budget. The earlier 8,192-token setting returned a live answer from actual Kind health evidence. The 16,384-token request has not yet passed a complete live inference check; retain this as unverified until final testing.
- Latest local checks: backend 141 tests passed with 2 existing Windows-specific skips; frontend 135 tests passed, production build passed, lint exits 0 with one existing warning; AI 18 tests passed; Compose configuration parses.
- Gate 4 remains open. The currently running containers do not include the ORBIT backend, AI service, or frontend. Do not claim a live end-to-end recovery or cloud qualification until performed and logged.

## Deferred until this loop passes

Multi-cloud live qualification, non-Deployment resources, background cluster-wide detection, autonomous model actions, automatic provisioning, encrypted multi-user provider-key storage, Prometheus/Grafana expansion, backup/restore, benchmark expansion, broad onboarding, and frontend redesign. The source design keeps target configuration provider-neutral; these deferred features are not represented as completed.

## Execution gates

### Gate 1 — Close target and profile integration

Finish the existing Phase 1 work on this branch. Keep the single `/api/v1` route prefix under `postgres,k8s`; verify target CRUD, membership boundaries, credential resolution, selector-bound registration, target-aware rehydration, and fingerprint v2. Do not merge or claim Phase 1 completion from unit tests alone.

**Pass evidence:** full backend suite, frontend contract suite/build, Compose config; V5 fresh and upgrade migration checks; authenticated live target creation and Deployment registration against Kind; fresh Kubernetes snapshot; namespace escape rejected before a Kubernetes command. Record cloud as unverified.

### Gate 2 — Make live health and incident intake truthful

Treat the live adapter as the only source for live status. Change health evaluation to detect an incomplete or stalled Deployment rollout even when old Pods are still serving. Expose `source`, `observedAt`/age, stale/pending/unknown, and reason in the operator UI. Default the app to HTTP/live mode (`VITE_USE_MOCK=false`); any explicit mock/developer mode must be visibly labeled and cannot be used for live acceptance.

Replace the live use of `POST /services/{serviceId}/inject-fault` and free-text failure presets with a user-triggered investigation endpoint. It gathers current target-scoped evidence, derives the failure only from that evidence, and saves nothing if the workload is healthy, stale, unknown, or unavailable. A real local failure scenario must modify only a disposable Kind Deployment and be cleaned up safely.

**Pass evidence:** real failure is visible in kubectl state/events (not only in process memory), health changes out of HEALTHY, evidence references the same target/workload and timestamp, and an investigation creates no incident on healthy/unavailable state. The bad-image rollout is recovered by an ORBIT-approved rollback, and new live evidence proves the recovered revision.

### Gate 3 — Add the usable agent and selectable providers

Use a server-side provider setting for Ollama or one OpenAI-compatible API. The UI can select only providers the operator configured; it never stores or returns keys. Reuse the existing structured diagnosis/recommendation schema and add a bounded incident conversation with explicit read-only tools (health and recent events). Keep session/project/service identity bound on the backend. The provider may explain evidence and propose one typed allowed action; it cannot call a mutation endpoint.

Remove actionable fallback behavior when the provider is missing, unavailable, returns invalid schema, or lacks evidence. Return a clear no-safe-recommendation state. A deterministic explanation may be shown only when plainly labeled as a rule-based result and it must not create an action or approval without evidence and backend policy validation.

**Pass evidence:** application-level requests pass with the selected local provider and a configured API provider; tests cover provider timeout/unavailability, invalid output, injection in telemetry, bounded tools, and no mutation authority. Local direct-model screening alone does not pass this gate.

### Gate 4 — Prove and package the vertical workflow

Run the supported sequence on local Kind: configure target → register real Deployment → show live health → cause real failure → investigate → converse with agent → validate recommendation → approve/reject → execute only the approved operation → read new evidence → verify/audit. Rejection, stale approval, wrong target/namespace, missing provider, and inconclusive verification must not mutate or report recovery success. Publish a short root-level install/demo guide based only on commands that pass. `docs/` remains read-only.

**Release claim:** “Verified with local Kind and Kubernetes Deployments.” Say cloud is contract-compatible/live-unverified unless an actual cloud target has passed Gate 4.

## Parallel work boundaries

The Codex worktree owns backend live behavior, evidence, authorization, API contracts, migration integration, and Kind end-to-end verification. Separate agents may work concurrently only in these disjoint scopes:

1. **AI provider workstream — `ai-service/**` only:** Ollama + OpenAI-compatible provider selection, typed outputs, safe no-recommendation behavior, tests. Do not edit backend/frontend, global plan, `STATUS.md`, implementation log, or `docs/`.
2. **Frontend workstream — `frontend/**` only:** live-by-default API selection, visible source/freshness/unavailable states, configured-provider selection, conversation UI against the exact API contract in this plan. Do not edit backend/AI service, global plan, `STATUS.md`, implementation log, or `docs/`.

Agents use separate worktrees/branches rooted at the Phase 1 checkpoint after it is committed or delivered as a patch. They first report their actual base commit and clean/dirty state; they must not cherry-pick, reset, clean, or change branches in the shared Phase 1 worktree. Use EGM Lite checklist/exec/review and relevant code/testing skills. Every change must be listed in `ORBIT_IMPLEMENTATION_LOG_2026-11-27.md` before integration.

## Current known blockers from source review

- Kubernetes `injectFault` mutates an adapter shadow object, not the Kind workload; the live controller persists an incident from that shadow result.
- The frontend previously defaulted to mocks and omitted source/freshness from main service views.
- AI recommendation extraction has a category-based rollback/scale fallback, including a default rollback when no valid AI result is present.
- The agent path is Ollama-centered; direct model screening is not application integration, and the model may not fit this machine's VRAM/latency target without quantization/settings.
- A real event may be missed as HEALTHY while old replicas serve during a failed rollout; rollout health must include updated/available replica state and conditions.
- Current live evidence has no guaranteed Prometheus metrics. Missing metrics are a valid unavailable state, not made-up values.

## Definition of done

- All four gates pass with dated commands/results, local target identity, branch/revision, and measured limitations in the verification snapshot and append-only implementation log.
- No `docs/` file changes; no credentials or raw kubeconfig in API, browser, AI prompt, or logs.
- No live mode path silently selects mock/simulator or fabricates incidents/recommendations.
- All approved live mutations are target/identity/policy checked and followed by a fresh observation newer than execution; inconclusive verification remains inconclusive.
- The root quickstart can be followed on a fresh local Kind setup without editing source or manually inventing DB rows.
- Cloud compatibility is stated as a contract, not proven live support.
