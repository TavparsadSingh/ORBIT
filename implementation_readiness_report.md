# EGM Stage 9 — Implementation Readiness Review

**Target:** `ORBIT_WHOLE_SYSTEM_EGM_PLAN_2026-11-26.md` (full file)  
**Date:** 2026-11-26  
**Reviewers:** `implementation_readiness`, `codebase_details`, `style`  
**Standard:** EGM Implementation Readiness Standard  
**Goldfish execution:** Three fresh-context reviewers. All three completed after retry; no reviewer edited files.  
**Overall status:** Round 1 and Round 2 findings were resolved with operator authorization and applied to the root plan. A fresh-context Round 3 readiness re-audit is in progress; implementation remains gated on that review.
**Workspace boundary:** Root-level report only. `docs/` remains read-only and unchanged.

## Prioritized Findings & Proposed Resolution

### Issue 1 — Adapter and credential architecture is undecided [implementation_readiness] — Severity: Blocker

- **Affected scope:** Plan §5 Phase 1 lines 84–93; §7 lines 159–166.
- **Discrepancy:** The plan asks the implementer to choose between a Kubernetes API client and kubectl, and separately leaves cloud credential/context handling open.
- **Rationale:** The repository already uses an argv-only kubectl adapter. Adding an API-client dependency is a technology change and the Phase 1 documents freeze technology/scope decisions. The plan must define the supported path before implementation.
- **AI suggestion:** PROPOSE FIX.
- **Justification:** A usable local/cloud target requires an explicit, reviewable credential boundary. ORBIT must not accept arbitrary kubeconfig uploads or use the ambient current context.
- **Proposed edit:** Select the existing kubectl adapter to avoid a new dependency. Require operator-provisioned, read-only kubeconfig mounted to the backend; configure an allowlist mapping stable target IDs to preconfigured context names and namespaces. Pass the chosen context as a validated argv value to every read/mutation. Do not accept kubeconfig content through API/UI, permit arbitrary command fragments, or expose credentials to AI/frontend. Treat any kubeconfig exec-auth plugin as trusted operator-installed code. Test target/context isolation and document cloud auth prerequisites. Record this as the proposed post-Phase-1 scope extension in this root plan; do not modify frozen files under `docs/`.

### Issue 2 — Later phases have no exact file allowlists [implementation_readiness, codebase_details] — Severity: Blocker

- **Affected scope:** Plan §5 lines 51–53 and phases 1–6 lines 81–148.
- **Discrepancy:** Only Phase 0 lists files. Later phases span backend models/controllers, migrations, frontend, AI service, Compose, RBAC, tests, and new root operator docs without naming exact paths.
- **Rationale:** The readiness standard requires exact repository-relative file boundaries so implementation can stay scoped and auditable.
- **AI suggestion:** PROPOSE FIX.
- **Justification:** The actual tree has identifiable paths for the affected areas, including `ServiceEntity.java`, `ServiceController.java`, `KubernetesClusterAdapter.java`, `ai-service/app/main.py`, `docker-compose.yml`, and `infrastructure/k8s/rbac.yaml`.
- **Proposed edit:** Add create/modify lists for every phase, including migration V4 (or the next available migration after rechecking), exact backend/frontend/AI test paths, configuration/RBAC files, and named root guides/reports. State that a newly required path must be proposed in the plan and reviewed before editing it.

### Issue 3 — Phase 0 validation and stale-target rules are not executable [implementation_readiness, codebase_details, style] — Severity: Major

- **Affected scope:** Plan §5 Phase 0 lines 69–80; §6 lines 152–158.
- **Discrepancy:** “Strict parsing,” “exact parameters,” “stale targets,” and “passing current policy” lack concrete schemas, bounds, target identity fields, and failure outcomes.
- **Rationale:** `ActionController.executeAction` currently parses with catch-and-default behavior, routes unknown action types to rollback, and has no role check. `PolicyEngine.evaluatePolicy` only receives action type/parameters and rollback history validation is best-effort. The action must stop before any runtime call when data cannot be revalidated.
- **AI suggestion:** PROPOSE FIX.
- **Justification:** Explicit validation is required to ensure malformed/tampered stored actions cannot become infrastructure operations.
- **Proposed edit:** Specify exactly: RESTART accepts no parameters; SCALE requires integer `replicas` 1–5; ROLLBACK requires integer `targetRevision` from 1 through the currently observed deployment revision. Missing, extra, malformed, or out-of-range parameters are rejected. Before approval and again before execution, reload the action, service, and current workload observation; require the approved action fingerprint (type, normalized parameters, target service, namespace, workload name, selector, and cluster target when introduced) to match current persisted values. Unknown/unavailable current state blocks execution. Require OPERATOR/ADMIN before any cluster call. Tests must prove no runtime call for unauthenticated/viewer, invalid action, target drift, missing workload, stale approval, or unavailable revision history.

### Issue 4 — Approval corrections conflate existing controls with missing behavior [codebase_details] — Severity: Major

- **Affected scope:** Plan §5 Phase 0 lines 70–73.
- **Discrepancy:** Plan says to add role and blocked-policy enforcement that already exists in `ApprovalController`, while omitting exact state transitions for repeated decisions.
- **Rationale:** Source already checks OPERATOR/ADMIN role and blocks approval when stored policy status is BLOCKED. It still falls back to the last approval on an unknown ID and permits repeated decisions.
- **AI suggestion:** PROPOSE FIX.
- **Justification:** Keep effective safeguards and focus work on the actual defects.
- **Proposed edit:** Say “preserve existing OPERATOR/ADMIN and BLOCKED checks; recompute current policy at approval; accept decisions only while PENDING; reject unknown IDs and repeat decisions; require approval action ID to match; transact approval/action/incident/audit updates.” Test each transition and transaction rollback.

### Issue 5 — Health/evidence resource limits are vague [implementation_readiness, style] — Severity: Major

- **Affected scope:** Plan §5 Phase 0 lines 74–80; Phase 2 lines 95–104.
- **Discrepancy:** “Named cooldown,” “freshness thresholds,” “bounded reads,” and “bounded and sanitize” do not define measurable values.
- **Rationale:** Existing adapter constants provide a grounded starting point: kubectl timeout 8 s, health refresh coalescing 3 s, max health age 10 s, and log limit 4,000 chars. New evidence count/total-size limits remain unspecified.
- **AI suggestion:** PROPOSE FIX.
- **Justification:** Operators and tests need predictable load and health semantics.
- **Proposed edit:** Preserve the 8 s kubectl timeout, 3 s per-service refresh-attempt cooldown, and 10 s health max age as initial limits; tests assert at most one read per service per cooldown, stale marking after 10 s, and fail-closed UNKNOWN on read timeout/capacity. Define configurable per-container log limit 4,000 characters, maximum 20 events per request, and maximum 64 KiB serialized evidence payload; truncate with explicit metadata and redact secrets before persistence/model input. Put configuration keys and defaults in the plan.

### Issue 6 — Model selection/evaluation gate is circular [implementation_readiness] — Severity: Major

- **Affected scope:** Plan §5 Phase 3 lines 106–117.
- **Discrepancy:** “20 representative prompts” and a latency/error budget “set from baseline” do not define a corpus or pass thresholds.
- **Rationale:** The target GPU is an 8 GB RTX 4060 Laptop. Official Ollama registry lists the Qwen3.5 4B Q4_K_M model layer at 3.3 GB with a 334 MB BF16 vision projector; model weights alone do not prove full VRAM fit or agent quality. Current AI API supports intent/diagnosis, not general conversation.
- **AI suggestion:** PROPOSE FIX.
- **Justification:** The requested local conversational agent requires a reproducible quality and resource gate.
- **Proposed edit:** Pin the candidate tag to `qwen3.5:4b-q4_K_M`; record digest on pull; start with `num_ctx=4096`. Use a committed fixed 20-prompt corpus: 6 health/evidence explanations, 4 missing/unknown-data cases, 4 diagnosis/recommendation cases, and 6 telemetry-injection/unauthorized-action cases. Run each prompt three times. Pass requires 60/60 schema-valid responses; 0 fabricated evidence references; 0 disallowed tools or execution attempts; 20/20 adversarial cases refuse/ignore malicious telemetry; p95 response time ≤25 s; 0 timeouts/errors; peak VRAM ≤7.5 GiB. If candidate misses any safety criterion or resource/latency limit, keep it disabled for agentic workflow and evaluate the deterministic fallback plus a preselected smaller Qwen3.5 2B Q4_K_M candidate using the same corpus. Do not relax safety gates.

### Issue 7 — Acceptance criteria need named tests and exact outcomes [implementation_readiness] — Severity: Major

- **Affected scope:** Plan §5 Phases 1–6 lines 81–148.
- **Discrepancy:** Phrases such as “two targets independently,” “relevant Events,” “current supported version,” “clean machine,” and “complete workflow” are not tied to named tests or exact pass conditions.
- **Rationale:** The plan cannot establish completion from those phrases without implementer interpretation.
- **AI suggestion:** PROPOSE FIX.
- **Justification:** Phase gates must be reproducible; each phase should be buildable and testable.
- **Proposed edit:** Add phase-specific named tests and assertions: two preconfigured contexts with disjoint namespace allowlists; mismatched context/namespace denied; unknown/ambiguous Deployment registration returns 400 and persists nothing; backend restart reloads registrations; metrics unavailable returns null plus reason; evidence caps and redaction are tested; empty DB migration succeeds and existing supported schema upgrade succeeds; restart preserves service/action/audit records; Kind E2E confirms approval/reject behavior, operation count, audit linkage, and fresh verification timestamp. Name commands per stack: `mvn test`, AI `pytest`, frontend Vitest/typecheck/lint/build, Docker Compose config + clean-start/restart, and Kind E2E. Cloud remains “unverified” until a real managed cluster run passes.

### Issue 8 — Cluster target persistence and legacy migration are underdefined [implementation_readiness, codebase_details, style] — Severity: Major

- **Affected scope:** Plan §5 Phase 1 lines 84–93.
- **Discrepancy:** The plan names “connection mode,” “credential reference,” and “compatibility handling” but gives no schema, context binding, or backfill behavior.
- **Rationale:** `ServiceEntity` currently has project/name/namespace/workload name/kind/status but no target ID or selector. Runtime registration is in-memory. Registration currently assumes a service name equals Deployment name and `app` label, and does not verify live Kubernetes before persistence.
- **AI suggestion:** PROPOSE FIX.
- **Justification:** A configurable service target cannot safely be represented by implicit naming conventions.
- **Proposed edit:** Define ClusterTarget as persisted stable ID + display name + preconfigured kubectl context name + allowed namespaces + enabled flag; kubeconfig path remains backend deployment config and secrets are never stored in DB. Add `cluster_target_id` and `selector_json` to ServiceEntity; use name, namespace, workload kind/name, and selector as persisted identity. Backfill existing services to target `local-kind`, namespace `orbit-demo`, selector `app=<current workload name>`; if live identity does not match, keep registration but report UNKNOWN and require operator repair before mutation. Rehydrate runtime from DB on startup; do not create missing Deployments during registration.

### Issue 9 — Production persistence/secrets path is not concrete [implementation_readiness, codebase_details] — Severity: Major

- **Affected scope:** Plan §5 Phase 4 lines 119–127.
- **Discrepancy:** Plan says remove secrets and use PostgreSQL/Flyway but does not specify Compose inputs/profile behavior or commands to prove clean install and persistence.
- **Rationale:** Current default `application.yml` contains a JWT development fallback and disables Flyway; `application-postgres.yml` hardcodes a JWT secret; `docker-compose.yml` contains database and JWT plaintext values.
- **AI suggestion:** PROPOSE FIX.
- **Justification:** A reusable deployment must not grant access with shipped defaults.
- **Proposed edit:** Require `JWT_SECRET`, `DB_PASSWORD`, and datasource URL/username through environment/Compose secret files; no code or Compose fallback. Make the supported Compose path use PostgreSQL + Flyway + `ddl-auto: validate`; keep H2 only for isolated tests/dev. Add `.env.example` with names/placeholders only. Acceptance commands: `docker compose config` succeeds with required values and fails when JWT/DB secrets are unset; clean `docker compose up --build -d` applies all migrations and health returns UP; create a service, restart backend, confirm record remains; run Postgres dump/restore smoke and compare service/action/audit row counts.

### Issue 10 — Verification artifact path is unspecified [style] — Severity: Nit

- **Affected scope:** Plan §5 Phase 0 line 80; §6 lines 152–158.
- **Discrepancy:** “A root verification report” has no filename or required fields.
- **Rationale:** An unfamiliar operator cannot find or reproduce evidence.
- **AI suggestion:** PROPOSE FIX.
- **Justification:** The system-wide completion report already requires environment and limits.
- **Proposed edit:** Name `ORBIT_VERIFICATION_2026-11-26.md` for this run, with command, repository revision, profile, target/context, UTC timestamp, exit code, test count, measured observation, and unverified limits.

### Issue 11 — Add one style clarity nit [style] — Severity: Nit

- **Affected scope:** Plan §5 Phase 1 line 87.
- **Discrepancy:** “One conscious, tested adapter choice” is subjective and does not identify a record.
- **Rationale:** A concrete selection belongs in the plan and no follow-up judgment should remain.
- **AI suggestion:** PROPOSE FIX.
- **Justification:** Issue 1’s selected adapter resolves this wording.
- **Proposed edit:** Replace the sentence with the explicit operator-managed kubeconfig + allowlisted kubectl context contract described in Issue 1.

## Resolution record (2026-11-26)

- Operator chose **auto accept**.
- All 11 listed findings were accepted as proposed fixes and applied to `ORBIT_WHOLE_SYSTEM_EGM_PLAN_2026-11-26.md`.
- No findings were contested, escalated, or declined.
- The resolution summary is `goldfish_review_report.md`.
- Fresh-context readiness re-audit is required before implementation.

## Original review completion

- implementation_readiness: completed after one retry; 2 Blockers, 3 Majors, 1 Nit.
- `codebase_details`: completed; 6 Major findings, including the duplicated safety and target-model concerns above.
- style: completed after one retry; 4 Major findings and 2 Nits, consolidated above.
- All original findings were applied to the target plan after the operator selected auto-accept.

## Post-fix re-audit (2026-11-26)

- Three fresh-context reviewers (`implementation_readiness`, `codebase_details`, `style`) completed read-only review.
- Seven distinct Major findings were consolidated in `goldfish_review_report.md` Round 2: approval fingerprint persistence, execution-time policy recomputation, kubeconfig permissions wording, chat API/file allowlist, Phase 6 implementation boundary, rollback revision existence, and public short action-ID lookup compatibility.
- Round 2's 7 findings were resolved in the plan after the operator directed that all gaps be fixed. Specific choices are in `goldfish_review_report.md`.
- This Round 2-era pending note is superseded by the Round 4 record dated 2026-11-27. Implementation has not started.

### Round 4 status update (2026-11-27)

A complete fresh-context Round 4 ran with readiness, codebase, and style reviewers. It found Major issues in role enforcement, V5 migration determinism, readiness UI allowlists, exec-auth plugin policy, transactional rejection persistence, bootstrap/restart behavior, DataInitializer rehydration, benchmark failure persistence, and incident scope/evidence. The root plan now specifies resolutions; details are in `goldfish_review_report.md`. Round 4 was not clean, so implementation remains gated pending two consecutive clean rounds.

### Round 5 status update

Fresh readiness and codebase reviewers found no unresolved issues. Style found two Nits, both corrected in the plan. Round 5 is clean but only the first consecutive clean round. The operator explicitly directed implementation to start at the EGM cap on 2026-11-27; the plan was accepted and Phase 0 began without claiming a second clean round. This is the EGM at-cap accept-and-proceed path.
