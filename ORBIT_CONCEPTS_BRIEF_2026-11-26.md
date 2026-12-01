# ORBIT Phase 1 Completion — Concepts Brief

**Author:** Tavpa / ORBIT team  
**Date:** 2026-11-26

## Overview

ORBIT is a Kubernetes-focused DevOps research prototype. The Phase 1 goal is one safe, evidence-based workflow from incident intake through AI diagnosis, policy and human approval, a bounded recovery action, and fresh verification. The presentation is 2026-11-27, so the plan separates a demonstrable critical slice from work that needs more than one day.

## Current Evidence and Main Risk

The source contains the frontend, Spring Boot control plane, Python diagnosis service, simulated and Kubernetes runtimes, three allow-listed actions, evidence gathering, verification, deployment assets, and evaluation code. The default backend still selects the simulator and H2; Kubernetes and PostgreSQL are opt-in. The service list can report persisted HEALTHY or cached shadow state as current health, while missing metrics are rendered like numeric values. The live evaluation harness catches live-mode exceptions and silently runs standalone evaluation, and its live path attempts action execution without a real operator approval. The Kubernetes adapter uses orbit-demo as a default but accepts a workload-supplied namespace. The saved benchmark is standalone. Previous test totals are not current verification.

These findings are recorded in `IMPLEMENTATION_VS_SPEC.md`; source and runtime behavior are factual, and `docs/` is the read-only product specification. The current runtime configuration and demo environment have not yet been verified in this session.

## Goals

- Make the presentation path explicit about simulation versus live Kubernetes and PostgreSQL.
- Make registered workload health come from fresh runtime observations; represent unavailable or ambiguous observations as UNKNOWN.
- Preserve bounded Kubernetes operations, allow-listed targets, namespace limits, policy, approval, audit, and post-action verification.
- Prevent requested live evaluation from silently reporting simulated results.
- Verify each change with focused tests, existing suite/build commands, and a live local-cluster check when the environment supports it.
- Keep the plan and review artifacts outside `docs/`; update only source/configuration, tests, and the required root `STATUS.md` after implementation.

## Non-Goals

- Replacing Phase 1 with the broader Phase 2 or long-term roadmap.
- Broad frontend redesign; only display changes needed to communicate real, simulated, stale, or unknown health are in scope.
- Automatic cluster-wide workload discovery or new infrastructure permissions.
- New observability products or technologies.
- Claiming production readiness or live operation without measured verification.

## Decisions to Carry Forward

1. Use the existing runtime abstraction and explicit registered workload inventory; do not expand target authorization through discovery.
2. A simulator may support development and fallback demonstrations only when the UI/API label it as simulated.
3. In Kubernetes mode, only the orbit-demo namespace is allowed; failed, malformed, expired, or contradictory reads must not yield HEALTHY.
4. Avoid invented CPU/memory values when telemetry is absent; return/display unavailable data explicitly.
5. Live evaluation is read-only and errors remain errors. Standalone evaluation must be requested explicitly and marked standalone. The live evaluator must never call an infrastructure action endpoint because a benchmark has no human approval.
6. Implement the highest-value verified slice first; PostgreSQL/default deployment alignment and broader end-to-end closure follow only after checking the actual launch path and migrations.

## Alternatives Considered

- **Keep simulator health as the dashboard default:** rejected because it cannot support a claim of real microservice health.
- **Discover every workload in the cluster:** rejected because it broadens the security boundary and lacks explicit workload ownership/registration.
- **Make every remaining Phase 1 gap a presentation blocker:** rejected because the remaining time is one day; it increases the chance of an unstable demo. Defer noncritical closure to the post-presentation phase and state limits accurately.
- **Redesign the dashboard now:** rejected because the requested priority is behavior and verified evidence; only status clarity needed by the health contract belongs in the first slice.
