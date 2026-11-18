# ORBIT Live Demo Build Plan & Progress Tracker

> **Execution:** Follow this plan task-by-task. Maintain this document continuously by checking `[x]` after each verified subtask and updating the `## Handoff Status` at the bottom.

**Goal:** Transform the verified ORBIT frontend prototype into an unshakeable, class-demo-ready presentation build showcasing the human-approved closed-loop DevOps architecture (Intent → Evidence → Reasoning → Risk/Policy → Approval → Controlled Execution → Post-Action Verification → Audit) with persistence, simulator modal, policy guardrails, and automated browser verification.

**Architecture:** React 19 + TypeScript Vite SPA communicating with the documented 17-method `OrbitApi` contract. In-browser mock store persisted transparently in `sessionStorage` with safe fallback to memory in headless unit tests. All changes adhere strictly to the frozen Phase 1 boundaries.

**Tech Stack:** React 19, TypeScript 5.8+, Vite 8, Vitest 5, Testing Library, Playwright (Python).

---

## Phase 0: Git Safety Baseline (Safe Rollback Checkpoint)
- [x] **Task 0.1: Update `.gitignore`**
  - Add `.agents/`, `session-*.md`, `orbit-old-session.json`, `*.pptx`, `*.pdf`, `*.docx`, `node_modules/`, `target/`, `dist/`.
  - Verify `git status` shows only clean project source files.
- [x] **Task 0.2: Create Initial Baseline Commit**
  - Commit verified baseline: `chore: baseline verified frontend prototype and frozen phase 1 docs`.
  - Verify clean working tree (`git status` clean).

---

## Phase 1: P0 Live-Demo Hazard Fixes
- [x] **Task 1.1: `sessionStorage` State & Auth Persistence**
  - **Files:** `frontend/src/services/mock/mockApi.ts`, `frontend/src/auth/AuthProvider.tsx`, `frontend/src/services/mock/mockApi.session.test.ts`
  - Persist `MockStore` in `sessionStorage` under `orbit_mock_store`.
  - Persist active `User` session in `sessionStorage` under `orbit_session_user`.
  - Maintain transparent in-memory fallback when `sessionStorage` is unavailable (e.g. Node test environment).
  - TDD: Add tests verifying store state and user persistence across mock reloads when `sessionStorage` is present.
- [x] **Task 1.2: Reset Demo Control**
  - **Files:** `frontend/src/services/mock/mockApi.ts`, `frontend/src/components/AppShell.tsx`, `frontend/src/components/AppShell.test.tsx`
  - Export a clean `resetDemoState()` helper that wipes `sessionStorage` and restores initial seed (`INC-001`..`INC-004`).
  - Add a subtle, prominent **"Reset Demo"** button in `AppShell.tsx` navigation bar right next to the `mock api` badge.
  - Display a clean confirmation notification/toast when reset is executed.
- [x] **Task 1.3: Fix Cosmetic Audit Flash**
  - **Files:** `frontend/src/components/incident/AuditSection.tsx`, `frontend/src/components/incident/AuditSection.test.tsx`
  - Render `<LoadingState>` only when `loading && events.length === 0`.
  - Retain existing `<Timeline>` view during background data refetches so the timeline does not vanish or flicker.
  - TDD: Verify component rendering behavior with tests.

---

## Phase 2: P1 Minimum High-Impact Features
- [x] **Task 2.1: Natural-Language Intent & Incident Simulator Modal**
  - **Files:** `frontend/src/components/incident/NewIncidentModal.tsx`, `frontend/src/pages/DashboardPage.tsx`, `frontend/src/pages/IncidentsPage.tsx`, `frontend/src/services/mock/mockApi.ts`
  - Provide a **"New Incident / NL Intent"** trigger button on both Dashboard and Incidents pages.
  - Modal accepts natural-language operational descriptions (e.g., *"orders service is crash-looping after deploy v2.4"* or *"payments pod hit OOMKilled memory limit"*) OR structured failure class selection (`CrashLoopBackOff`, `OOMKilled`, `ImagePullBackOff`) and target service (`svc-orders`, `svc-payments`, `svc-inventory`).
  - Wire to `api.createIncident()` and automatically navigate to `/incidents/:id` for instant closed-loop demonstration.
  - TDD: Test modal interaction, intent parsing, incident creation, and navigation.
- [x] **Task 2.2: Policy Guardrail (`BLOCKED`) Demonstration**
  - **Files:** `frontend/src/components/incident/PolicyApprovalSection.tsx`, `frontend/src/services/mock/mockApi.ts`, `frontend/src/components/incident/PolicyApprovalSection.test.tsx`
  - Provide an interactive parameter tester in the Policy/Approval section: test an unsafe request (`scale_service` with `replicas = 25`, exceeding the safe bound `1–5`).
  - When triggered, show `policyStatus: "BLOCKED"` with clear policy violation reason: *"Requested replica count (25) exceeds maximum allowable threshold (5) defined in cluster safety policy. System fails closed."*
  - Automatically disable Approve and Execute buttons with explicit visual guardrail explanation.
  - Fail closed in `mockApi.executeAction` and `mockApi.approve` if `policy.result === 'BLOCKED'`.
  - Allow reverting to safe parameters to show the complete recovery path.
  - TDD: Test policy blocking, UI disabling, and fail-closed error throwing.
- [x] **Task 2.3: Presentation & Viva Script (`DEMO_SCRIPT.md`)**
  - **Files:** `DEMO_SCRIPT.md` in repo root.
  - Part A: 20-second transparency disclaimer (mock API vs full target architecture).
  - Part B: Click-by-click demo walkthrough (`INC-001` rollback gate → New Incident NL Intent → `INC-003` full closed loop → Policy `BLOCKED` guardrail → `INC-004` failed verification).
  - Part C: Answers to 5 core faculty viva questions.

---

## Phase 3: Comprehensive WebApp & Regression Verification
- [x] **Task 3.1: Python Playwright E2E Browser Test**
  - **Files:** `frontend/tests/e2e/demo_flow.py`
  - Verified app launch, login, navigation, F5 refresh state persistence, new incident creation, full closed loop, policy blocking, and reset demo.
  - All 9 verification checks passed. Screenshots captured into `docs/demo-screenshots/`: `01-dashboard.png`, `02-nl-intent-modal.png`, `03-policy-blocked.png`, `04-approved-action.png`, `05-verified-recovery.png`, `06-audit-trail.png`.
- [x] **Task 3.2: Full Quality Gate Verification**
  - `npm test`: **106/106 tests passing** (12 test files). ✅
  - `npm run lint`: **0 warnings, 0 errors** (oxlint, 59 files, 116 rules). ✅
  - `npm run build`: **BUILD SUCCESS** (tsc + vite, dist 345 kB JS / 15 kB CSS). ✅
  - `git status`: **clean working tree**, final commit `9147d43`. ✅

---

## Handoff Status
- **Current Phase:** ✅ COMPLETE — All Phases 0–3 Finished
- **Active Subtask:** None — Demo build fully complete and committed.
- **Tests Passing:** 106/106 (12 test files, 0 failing)
- **Git Commits:** 3 commits on `main` after baseline
  1. `chore: baseline verified frontend prototype and frozen phase 1 docs`
  2. `feat: implement P0 live demo persistence, reset control, and audit flash fix`
  3. `feat: implement NL incident simulator, policy BLOCKED guardrail, and demo script`
  4. `feat: add E2E Playwright demo verification and capture demo screenshots`
- **Files Modified:** `mockApi.ts`, `AuthProvider.tsx`, `AppShell.tsx`, `AuditSection.tsx`, `useAsyncData.ts`, `PolicyApprovalSection.tsx`, `ExecutionSection.tsx`, `DashboardPage.tsx`, `IncidentsPage.tsx`, `IncidentDetailsPage.tsx`, `NewIncidentModal.tsx`, `DEMO_SCRIPT.md`, 4 test suites, `frontend/tests/e2e/demo_flow.py`, 6 demo screenshots.
- **Verification Evidence:** `vitest run` 106/106 passed; `oxlint` 0 warnings, 0 errors; `vite build` exit 0; Playwright E2E all 9 checks passed; `git status` clean.
