# ORBIT Live Workload Health — Design Draft

**Status:** Draft for independent review; implementation has not started.  
**Date:** 2026-11-26  
**Concept:** `ORBIT_LIVE_HEALTH_CONCEPT_2026-11-26.md`  
**Plan:** `ORBIT_IMPLEMENTATION_PLAN_2026-11-26.md`

## Goal and scope

Make the existing dashboard's registered workload status reflect a fresh snapshot from the selected `ClusterRuntime`. In the Kubernetes profile, derive status from live Deployment and Pod readiness. In the simulator profile, label the returned data as simulated. If the Kubernetes API cannot provide a trustworthy snapshot, return `UNKNOWN`; never fall back to the shadow cache or persisted `HEALTHY` value for display.

This is a demo-critical increment, not a claim that all project deployment gaps are solved. PostgreSQL/Flyway activation, live-evaluation fallback behavior, and full Kubernetes workload discovery remain separate follow-up work.

## Current behavior

- `DashboardPage` initially loads services and polls `api.getServices(projectId)` every three seconds.
- `ServiceController.listServices` reads `ClusterRuntime.getWorkload()`. It uses simulator/cache status when present and falls back to `ServiceEntity.status` when absent.
- `ClusterRuntimeService` is the default profile and stores generated simulator health values.
- `KubernetesClusterAdapter` is selected only with the `k8s` profile. It already uses bounded `kubectl` argv calls, but service listing does not currently refresh workload status from Kubernetes.
- The demo workloads expose `/health`, and Kubernetes readiness probes target that endpoint. The existing RBAC is namespace-scoped and read-only for pods; no new permission is needed for health observation.
- The dashboard currently substitutes zero/default limits for missing CPU and memory fields, which can make missing measurements look like real measurements.

## Proposed API and runtime behavior

1. Add a small immutable health snapshot to `ClusterRuntime` containing status (`HEALTHY`, `DEGRADED`, `UNHEALTHY`, `UNKNOWN`), ready and desired replica counts, restart count, source (`KUBERNETES` or `SIMULATED`), observation timestamp, and an operator-readable detail.
2. The default simulator implementation returns its existing state with source `SIMULATED`. If no runtime workload is registered, it returns `UNKNOWN`; it does not adopt the entity's default status as observed health.
3. The Kubernetes implementation performs bounded fresh reads of the registered Deployment and matching Pods:
   - `HEALTHY`: deployment generation is observed and all desired replicas are available; all matching pods and containers are ready.
   - `DEGRADED`: at least one replica is ready, but desired readiness/generation is not fully satisfied.
   - `UNHEALTHY`: deployment is observed, desired replicas are greater than zero, and no replicas are available/ready.
   - `UNKNOWN`: cluster/API read fails, response is malformed, or the service has no registered workload mapping.
4. Kubernetes errors and malformed data must never be converted into success or shadow-state fallback. Capture a concise reason without leaking credentials.
5. `ServiceController` returns the runtime snapshot for each service. Kubernetes snapshots omit CPU/memory until backed by a real measurement; simulated runtime may continue returning its existing synthetic values but marks them `SIMULATED`.
6. The existing frontend API abstraction carries source, observed time, detail, and nullable measurements. The dashboard shows a badge, source, observation time, and ready/desired counts. It renders CPU/memory only when present. `UNKNOWN` remains neutral and is included in the status totals.

## Safety and performance

- Reuse only existing namespace-scoped workload mappings and read permissions.
- No `pods/exec`, arbitrary command input, broadened RBAC, or workload auto-discovery.
- Bound each `kubectl` invocation using the adapter's existing timeout. The service endpoint is polled every three seconds; therefore keep each observation to the minimum live Deployment and Pod reads, avoid evidence bundle calls (which gather logs/events/metrics), and ensure requests do not overlap.
- A failed health read changes the response to `UNKNOWN`; it must not trigger any mutation or change approval state.
- Keep UI stale data understandable by showing the observation timestamp; if the API request fails, do not relabel the last response as a new observation.

## Files expected to change

- `backend/src/main/java/com/orbit/backend/service/ClusterRuntime.java`
- `backend/src/main/java/com/orbit/backend/service/ClusterRuntimeService.java`
- `backend/src/main/java/com/orbit/backend/service/KubernetesClusterAdapter.java`
- `backend/src/main/java/com/orbit/backend/controller/ServiceController.java`
- `backend/src/main/java/com/orbit/backend/dto/ProjectServiceDto.java`
- `backend/src/test/java/com/orbit/backend/KubernetesClusterAdapterTest.java`
- `backend/src/test/java/com/orbit/backend/ClusterRuntimeServiceTest.java`
- `frontend/src/services/api/types.ts`
- `frontend/src/pages/DashboardPage.tsx`
- A focused frontend test for source/status rendering.
- `STATUS.md` after implementation and actual verification.

## Acceptance checks

1. A healthy fake Kubernetes response yields `HEALTHY`, `KUBERNETES`, fresh observation time, actual ready/desired counts, and actual restarts.
2. Partial readiness yields `DEGRADED`; zero available replicas yields `UNHEALTHY`.
3. Failed Kubernetes calls and malformed responses yield `UNKNOWN` with an explanatory detail and do not return cached `HEALTHY` state.
4. A registered simulated workload is tagged `SIMULATED`; an absent workload is `UNKNOWN`, not the entity's stored status.
5. Dashboard shows source, observed time, and replica readiness; it does not draw CPU/memory values when absent.
6. Existing authentication and approval/action paths are unchanged.
7. Relevant backend/frontend checks pass. A real Kind/Minikube check is reported only if executed successfully.

## Risks and open questions for reviewers

- A Pod can be ready while an external dependency is broken if its readiness probe is weak; the selected workload probes currently call `/health`. The design should not call Kubernetes readiness full business-level health.
- A service record may not have a valid registered Deployment mapping. The expected result is `UNKNOWN` until registration is corrected.
- Calling Kubernetes twice per service per polling tick adds load. Is this sufficiently bounded for the four demo workloads, or should a small cache/aggregate endpoint be introduced now?
- Is `UNHEALTHY` for zero available replicas clearer than `DEGRADED`? Reviewers should assess the proposed 3-state threshold.
- The UI can display status freshness, but a slow or failed polling request must not imply it refreshed successfully.

## Human approval gate

This draft requires independent fresh-context review and then operator approval before implementation, following the requested EGM process.
