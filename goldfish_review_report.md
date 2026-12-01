# Goldfish Annotated Review Report

**Target:** `ORBIT_WHOLE_SYSTEM_EGM_PLAN_2026-11-26.md` (full file)  
**Status:** Rounds 1–2 resolved; Round 4 findings incorporated; another EGM round remains before implementation readiness can be determined.  
**Round 1 resolution:** All proposed fixes, including the two blockers and Nits, were accepted and applied to the plan. No finding was contested, escalated, or declined.

## Prioritized Findings & AI Suggestions

| # | Finding | Severity | Suggestion | Resolution |
|---|---|---|---|---|
| 1 | Kubernetes adapter and cloud credential architecture undecided | Blocker | PROPOSE FIX | Accepted: retain argv-only kubectl; operator-provisioned kubeconfig; stable target/context/namespace allowlists; no kubeconfig upload or ambient context; provider auth tooling is operator-managed. |
| 2 | Later phases lacked exact file allowlists | Blocker | PROPOSE FIX | Accepted: per-phase create/modify path lists and an amend-before-edit rule added. |
| 3 | Mutation validation and stale target rules were not executable | Major | PROPOSE FIX | Accepted: exact schemas/bounds, role gate, current target fingerprint, current policy, and fail-closed rejection tests specified. |
| 4 | Approval plan repeated existing safeguards and missed state transitions | Major | PROPOSE FIX | Accepted: preserve existing role/BLOCKED checks; require fresh policy, exact PENDING approval/action binding, reject repeats/unknown IDs, transact related writes. |
| 5 | Health/evidence limits were vague | Major | PROPOSE FIX | Accepted: 8 s kubectl timeout, 3 s refresh cooldown, 10 s freshness age, 4,000-char logs, 20 events, 64 KiB evidence cap, truncation metadata, and redaction tests specified. |
| 6 | Model evaluation gate was circular | Major | PROPOSE FIX | Accepted: fixed 20-case corpus, three trials each, 60-trial pass criteria, pinned Qwen candidate, latency/error/safety/VRAM thresholds, smaller fallback candidate if it fails. Preliminary Qwen observations and limitations recorded. |
| 7 | Acceptance criteria were not tied to named checks | Major | PROPOSE FIX | Accepted: named commands/tests and explicit outcomes added per phase. |
| 8 | Cluster target schema and legacy migration were underdefined | Major | PROPOSE FIX | Accepted: target/service identity fields, V4 migration path, local-kind backfill, UNKNOWN-on-mismatch, and durable runtime rehydration specified. |
| 9 | Reusable deployment secrets/persistence path was not concrete | Major | PROPOSE FIX | Accepted: required secrets, PostgreSQL/Flyway behavior, clean install, restart persistence, and backup/restore commands/tests specified. |
| 10 | Verification artifact path was unspecified | Nit | PROPOSE FIX | Accepted: `ORBIT_VERIFICATION_2026-11-26.md` and required evidence fields named. |
| 11 | “One conscious, tested adapter choice” was vague | Nit | PROPOSE FIX | Accepted: replaced with the explicit operator-managed kubeconfig and allowlisted kubectl contract. |

## Post-resolution check

- Target plan was edited at the identified sections and now includes phase-specific file boundaries, acceptance criteria, explicit unresolved live-cloud limits, and the `docs/` read-only constraint.
- Existing migration versions were rechecked: V1, V2, and V3 exist; V4 is the next migration path.
- Qwen model identity and preliminary run limitations are included; model integration remains unverified.
- No files under `docs/` were edited.
- The required fresh-context re-audit ran; see Round 2 below. No implementation code was started before that gate.

## Round 2 — fresh-context readiness re-audit

**Reviewers:** `implementation_readiness`, `codebase_details`, `style` (all completed in fresh contexts; read-only).  
**Overall:** Not yet implementation-ready at Round 2. Seven distinct Major findings were identified; overlapping Phase 3 findings were consolidated below. Operator directed the agent to resolve all seven and edit the plan on 2026-11-26. Proposed fixes are recorded below; a new readiness review is in progress.

| # | Finding | Severity | Proposed fix |
|---|---|---|---|
| 1 | Phase 0 compares an approved fingerprint but defines no persistence/binding mechanism; current `ApprovalEntity` has no snapshot. | Major | **Accepted and applied:** V4 stores canonical JSON plus fingerprint version on the approval/action transaction; legacy approvals without a fingerprint fail closed and require a new diagnosis/action/approval. Phase 1 V5 adds target ID/selector to fingerprint version 2. |
| 2 | Execution-time current policy recomputation is not explicit. | Major | **Accepted and applied:** current policy is recomputed immediately before runtime using current action/target/observation; blocked/error/unavailable denies with zero runtime calls. |
| 3 | Kubeconfig is described as mounted read-only but the credential also needs mutation rights. | Major | **Accepted and applied:** one kubeconfig mounted read-only to backend filesystem; its identity has namespaced reads plus Deployment patch/update in explicitly configured namespaces; the plan notes RBAC cannot constrain patch fields and ORBIT validates exact operations. |
| 4 | Phase 3 chat contract and exact files are incomplete. | Major | **Accepted and applied:** exact backend session/chat routes, JSON shapes, auth, in-memory limits/expiry, internal AI `/chat` request/response, two bounded read-only tools, and backend/frontend test/component paths are specified. |
| 5 | Phase 6 includes onboarding checks and lifecycle/health verification without corresponding source/test paths. | Major | **Accepted and applied:** Phase 6 is documentation-only; registration checks are in Phase 1 and component health/dependency and installation lifecycle checks are in Phase 4/5. |
| 6 | Rollback revision bounds permit a positive revision absent from actual rollout history. | Major | **Accepted and applied:** only a freshly observed available revision strictly older than current is valid; unavailable history and nonexistent/current revisions block before runtime. |
| 7 | Replacing full-table action lookup with UUID lookup could break existing `action-<8 hex>` public IDs and could leave prefix collisions ambiguous. | Major | **Accepted and applied:** API response IDs and paths use prefixed canonical full UUIDs; truncated prefixes are rejected as invalid. API/UI contract tests cover the opaque string IDs. |

**Reviewer breakdown:** readiness 3 findings; style 3; codebase details 2. Phase 3 contract/allowlist overlap consolidated (7 distinct findings). No Blockers or Nits reported in this round. Round 2 fixes have been applied; no implementation code has been changed.

## Round 4 — fresh-context source-reconciliation review (2026-11-27)

**Reviewers:** `implementation_readiness`, `codebase_details`, and `style` (all completed in fresh contexts; read-only).  
**Overall:** Not clean. Findings were reviewed against the current root plan and resolutions incorporated. No application source/tests were changed.

| Finding | Severity | Resolution in plan |
|---|---|---|
| Execution path lacked explicit operator-role authorization. | Major | Phase 0 requires current authenticated user and OPERATOR/ADMIN/ADMINISTRATOR role checks with explicit 401/403 outcomes; Phase 1 adds project membership authorization. |
| V5 legacy target migration remained nondeterministic/incomplete. | Major | Phase 1 specifies deterministic target UUIDs, stable namespace ordering, conservative UNKNOWN service state, migration preflight failure conditions, and repair/update behavior. |
| Readiness UI/API implementation files were missing from exact phase allowlists. | Major | Phase 4 names frontend API types/client and dashboard/test files. |
| Target credential validation omitted cloud exec-auth plugin policy. | Major | Phase 1/4 require exact-path executable allowlisting (empty by default), bounded kubeconfig inspection, no raw plugin output/secret logging, and resolver tests. |
| Runtime exceptions could roll back persisted rejection/audit state. | Major | Phase 0 returns transition outcomes transactionally and maps failures to HTTP only after commit; uncertain mutations become `ACTION_EXECUTION_UNCERTAIN` and require fresh observation. |
| Compose bootstrap requirements conflicted with restart after bootstrap. | Major | Phase 4 makes bootstrap inputs conditional on absence of active ADMIN; restart succeeds after removing bootstrap inputs, without demo seeds. |
| Phase 1 omitted existing `DataInitializer` migration/rehydration behavior. | Major | Phase 1 includes target-aware rehydration and removal of guessed workload defaults. |
| Benchmark runner could abort without persisting a failed live trial. | Major | Phase 5 records typed failed-trial artifacts, continues trials, persists before nonzero exit, and prohibits live-to-standalone fallback. |
| Empty-project incident paths could expose unrelated incidents or fabricate verification. | Major | Phase 0 removes global fallback and synthetic verification; authorized empty projects return empty results and details use persisted verification only. |
| Reviewer reported a duplicated Phase 5 heading. | Nit | Not reproduced; a current scan finds exactly one Phase 5 heading. |

**Readiness:** Not implementation-ready. Round 4 was not clean. Two consecutive complete fresh-context clean rounds are still required. The EGM loop has reached its five-round cap; any further review round requires an explicit operator choice under the EGM workflow.

## Round 5 — fresh-context implementation-readiness, codebase, and style audit

**Reviewers:** `implementation_readiness`, `codebase_details`, and `style`; all completed against the full plan (lines 1–251), gap analysis, source/config/tests, and applicable intent docs. No files under `docs/` were edited; no tests were run.

**Findings:** No unresolved Blocker or Major findings. The codebase and readiness reviewers found no unresolved findings. The style reviewer identified two Nits:

| Finding | Severity | Resolution |
|---|---|---|
| Plan header omitted Round 4 from its revision status. | Nit | Updated the header to record incorporated Rounds 1–4 and Round 5 review status. |
| Model-quality sentence used subjective “make the model look successful” wording. | Nit | Replaced it with an objective instruction to retain acceptance thresholds and record candidate failures. |

Round 5 is clean under EGM’s rule (Nits do not block). It is the first of the two required consecutive clean rounds; Round 6 would exceed the five-round cap. On 2026-11-27, the operator explicitly directed “start implementation,” selecting EGM’s at-cap **accept and proceed** path. The plan was accepted at the cap and Phase 0 implementation was authorized to begin; the second clean round was waived by that choice. This is an operator override of the convergence recommendation, not a claim that two clean rounds occurred.

## Focused Round 6 — implementation journal plan amendment

**Reviewer:** Fresh-context implementation-readiness reviewer; full amended plan re-read (256 lines), Round 5 report and Phase 0–6 journal rules inspected.  
**Result:** No unresolved Blocker, Major, or Nit findings. The Phase 0 create path and shared Phase 1–6 modify path for `ORBIT_IMPLEMENTATION_LOG_2026-11-27.md` are explicit; append-only entry requirements are actionable and consistent with the operator's at-cap accept-and-proceed decision. This focused check validates the logging-path amendment; it does not constitute a full plan convergence round.

**Additional focused check:** After the action-ID contract also required updating `AuthControllerTest.java`, a fresh-context implementation-readiness audit confirmed this test file is now explicitly allowlisted as a Phase 0 modification and its fixture identifiers match the canonical prefixed UUID contract. No unresolved findings.
