# PHASE 3 FINAL CHECKLIST

**Scope:** Final integration, pluggable Kubernetes runtime, live Evaluation Lab, launcher hardening, and
demo/viva readiness.
**Rule:** an item is checked only after the stated verification actually passed.

---

## Workstream 3A — Git Hygiene & Documentation Reconciliation

- [x] **3A.1** Inspect `git status` and `STATUS.md`; no stray untracked artifacts from Phases 1–2.
  - Verified: `git status --short` lists only the Phase 3 deliverables below. Session exports
    (`session-*.md`, `orbit-old-session.json`) and presentation files are intentionally git-ignored.
  - No conflicting Phase 1/Phase 2 status notes remain; `STATUS.md` now carries a single unified
    Phase 1 + Phase 2 + Phase 3 snapshot.
- [x] **3A.2** Reconcile `STATUS.md` to the unified Phase 3 state.
  - Includes: 163 automated tests (8 pytest + 31 JUnit + 124 Vitest), dark-mode live telemetry UI,
    real LangGraph/Ollama AI wire trace, K8s RBAC/observability/CI artifacts, 150-trial Baseline
    A/B/C evaluation results, pluggable `ClusterRuntime`, Evaluation Lab, hardened launcher.

---

## Workstream 3B — Pluggable `ClusterRuntime` (`Simulated` ↔ `Kubernetes`)

- [x] **3B.1** Define `com.orbit.backend.service.ClusterRuntime` with the core runtime operations.
  - `getAllWorkloads`, `getWorkload`, `registerWorkload`, `injectFault`, `executeRestart`,
    `executeRollback`, `executeScale`, `gatherEvidenceBundle`, `verifyAction` (+ verifyMode overload).
- [x] **3B.2** Existing stateful runtime implements the interface.
  - `ClusterRuntimeService implements ClusterRuntime`, annotated `@Primary` + `@Profile("!k8s")`.
  - Controllers (`Action`, `Incident`, `Service`), `DataInitializer`, and tests now inject the
    `ClusterRuntime` interface instead of the concrete class.
- [x] **3B.3** Add `KubernetesClusterAdapter` (`@Component`, `@Profile("k8s")`).
  - Bounded `kubectl` argv calls only, namespace `orbit-demo`, allow-listed tools only
    (`rollout restart`, `rollout undo`, `scale`), replicas hard-bounded 1–5, no shell, 8 s timeout.
  - Fails closed: unavailable cluster → `503 KUBERNETES_UNAVAILABLE` for mutations and
    `INCONCLUSIVE` verification (never a fabricated `SUCCESS`). Evidence reports
    `adapter.clusterReachable` and the raw pod JSON / diagnostic.
  - Unit-tested through a stubbed `kubectl` seam, so tests run without a cluster.
- [x] **3B.4** `mvn test` passes cleanly with the interface in place.
  - Result: **31/31 JUnit tests passed**, including 7 `KubernetesClusterAdapterTest` cases.

---

## Workstream 3C — Live “Evaluation Lab” API & Dark-Mode UI

- [x] **3C.1** `EvaluationController` with `GET /api/v1/evaluation/results` and
  `POST /api/v1/evaluation/run`.
  - Reads `tests/evaluation/results/latest_benchmark.json` with path fallbacks; embeds a verified
    N=50-trial fallback snapshot (incl. per-scenario breakdown) when the file is unavailable.
  - Decorates responses with `scenario_breakdown` and `total_evaluated_trials` (= 150).
  - `POST /run` is OPERATOR/ADMIN only (401 unauthenticated, 403 viewer), executes the standalone
    benchmark with `ai-service/.venv/Scripts/python.exe` when present, and reloads the fresh JSON.
  - Fixed during verification: the benchmark printed `✓` and crashed under Windows cp1252; the script
    now reconfigures stdout/stderr to UTF-8 and the controller sets `PYTHONIOENCODING=utf-8`.
    Confirmed `run_benchmark.py --trials 10 --mode standalone` exits `0` and rewrites both artifacts.
- [x] **3C.2** Backend tests for the Evaluation API.
  - `EvaluationControllerTest`: results shape (`summary`, `metadata`, 5 scenario rows, 150 trials),
    401 unauthenticated run, 403 viewer run. Included in the 31 passing JUnit tests.
- [x] **3C.3** Extend `OrbitApi`, `httpApi.ts`, `mockApi.ts`, and shared types.
  - Added `EvaluationResults`, `SystemEvaluationMetrics`, `ScenarioEvaluationBreakdown`.
  - `getEvaluationResults()` / `runEvaluationBenchmark()` implemented in HTTP and mock APIs; the mock
    fails closed without a session and returns a fresh timestamp on re-run.
- [x] **3C.4** Implement `frontend/src/pages/EvaluationPage.tsx`.
  - Four ORBIT-vs-baseline callout cards (RCA 100% vs 48%, Unsafe Blocked 100% vs 0%, Recovery 100% vs
    36%, MTTR 28.1s vs 404.0s), eight side-by-side metric bars across A/B/C, five-row
    scenario-by-scenario table, and a loading-state “Re-Run Live Benchmark (N=150 Trials)” button.
  - Dark-mode-compatible styling added with existing theme tokens.
- [x] **3C.5** Navigation + route.
  - `AppShell.tsx` now has an **Evaluation Lab** tab; `App.tsx` maps `/evaluation` to the page.
- [x] **3C.6** Frontend tests green.
  - `EvaluationPage.test.tsx`: callouts, all eight metrics/bars, scenario table, re-run loading +
    timestamp update, error notice. `mockApi.evaluation.test.ts`: fail-closed session, snapshot shape,
    fresh timestamp. AppShell test asserts the new tab.
  - Result: **124/124 Vitest tests passed**, `npm run lint` clean, `npm run build` clean.

---

## Workstream 3D — Launcher Reliability

- [x] **3D.1** `start-orbit.ps1` prefers `ai-service\.venv\Scripts\python.exe`.
  - Python preflight and the AI-service `Start-Job` both use the resolved interpreter; falls back to
    system `python`; prints which interpreter was selected.
- [x] **3D.2** Launcher syntax/prerequisite checks verified.
  - PowerShell parser check passes; the venv path exists in this repository and is reported on start.

---

## Workstream 3E — Presenter Demo Script & Faculty Viva Guide

- [x] **3E.1** `TOMORROW_DEMO_AND_VIVA_GUIDE.md` authored.
  - 2-minute startup checklist (`ollama ps`, `.\start-orbit.ps1`, ports 5173/8080/8000/11434),
    7-minute step-by-step click flow (rotation → live telemetry + registration → OOM/injection →
    Ollama diagnosis + AI Wire Trace → policy gate vs approved scaling → 3-valued verification +
    audit → Evaluation Lab + SEC-07 RBAC), top 8 viva questions with honest scope boundaries, and a
    troubleshooting table.

---

## Final Verification & Commit

- [x] **3F.1** `ai-service/.venv/Scripts/python.exe -m pytest -q` → **8 passed**.
- [x] **3F.2** `mvn test` (backend) → **31 tests, 0 failures/errors, BUILD SUCCESS**.
- [x] **3F.3** `npm test` → **124 passed**; `npm run lint` → **0 warnings/errors**;
  `npm run build` → **success** (TypeScript strict + Vite).
- [x] **3F.4** Commit all Phase 3 deliverables to `main` with
  `feat(phase-3): add pluggable ClusterRuntime adapter, Evaluation Lab UI, hardened launcher, and demo guide`.

---

## Verification Evidence Summary

| Suite | Command | Result |
|---|---|---|
| AI service | `.\.venv\Scripts\python.exe -m pytest -q` | 8 passed (37 s) |
| Backend | `mvn test` | 31 passed, BUILD SUCCESS |
| Frontend unit | `npm test` | 124 passed (15 files) |
| Frontend lint | `npm run lint` | 0 warnings / 0 errors |
| Frontend build | `npm run build` | tsc strict + Vite success |
| Benchmark | `python tests/evaluation/run_benchmark.py --trials 10 --mode standalone` | exit 0, JSON + report regenerated |
| **Total automated checks** | pytest + JUnit + Vitest | **163** |
