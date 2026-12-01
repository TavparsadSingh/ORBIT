# ORBIT Live Workload Health — Concept Brief

**Date:** 2026-11-26  
**Demo date:** 2026-11-27

## Problem

The dashboard polls the Spring services endpoint, but the service endpoint currently returns values from the in-memory simulator and falls back to the database's stored status when no runtime workload exists. A healthy-looking dashboard can therefore fail to represent the current Kubernetes workload state.

## Desired outcome

An operator can look at each registered workload in the existing dashboard and tell whether its current Kubernetes pods are healthy, degraded, unhealthy, or unknown. Every status includes its source and observation time. If the cluster cannot be read, the UI must not present old or simulated state as a live healthy observation.

## User and urgency

- **User:** ORBIT operator presenting and operating the prototype.
- **Why now:** The whole-college project demonstration is tomorrow, 2026-11-27.
- **Success:** Against a running local cluster, current Deployment/Pod readiness changes the API and dashboard status; unavailable cluster state becomes `UNKNOWN`; simulator data is clearly labeled.

## Constraints and assumptions

- Keep the Phase 1 architecture and existing `ClusterRuntime` abstraction.
- Use Kubernetes Deployment status and Pod readiness already exposed by workload health probes; do not grant additional cluster permissions.
- Only registered ORBIT workloads are checked. Automatic discovery of arbitrary workloads is excluded to preserve explicit targets and authorization boundaries.
- Reuse the existing 3-second service polling and API contract.
- Do not add libraries or other technologies.
- Unavailable CPU/memory measurements must not be fabricated as zeros or reused from the simulator in Kubernetes mode.

## Non-goals

- Full dashboard redesign.
- Expanding the Kubernetes target namespace or mutation allow-list.
- Replacing Prometheus, Grafana, or the database.
- Claiming a live-cluster result without running it against a cluster.
