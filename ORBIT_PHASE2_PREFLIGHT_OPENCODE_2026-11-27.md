ORBIT Phase 2 Preflight Review Report
=====================================

Date: 2026-11-27
Branch: agent/opencode-phase2-preflight
Commit: c28ab96a24b33269db9e32138c9f7d2b9da634c6
Phase state: Phase 0 checkpoint; Phase 1 NOT merged

NOTE: EGM skills are unavailable in this worktree (empty skill cache; no .agents/ or .opencode/ config). All review steps performed manually against the plan `ORBIT_WHOLE_SYSTEM_EGM_PLAN_2026-11-26.md` and source files. Plan explicitly acknowledges that at the five-round cap the operator may proceed by explicit acceptance; this report records the factual gaps so the operator can make that acceptance decision with full knowledge.

---
## 1. Executive Summary
- Phase 2 **cannot** be safely or testably started from this checkout. Three categories of blockers must be resolved first:
  1. **Compile blocker** — `ServiceHealthSnapshot.java` does not exist and must be created (listed as "modify" in Phase 2 allowlist but absent from git entirely).
  2. **Evidence-contract blast radius** — Phase 2 redefines the evidence wire format to `schemaVersion 1`, which silently breaks four classes of existing consumers that are not in the Phase 2 allowlist and would require code changes outside scope.
  3. **Prometheus infeasibility** — Required series (`container_cpu_usage_seconds_total`, `container_memory_working_set_bytes`, `kube_pod_container_resource_requests`, `kube_pod_container_resource_limits`) do not exist in any configured scrape config (Kind + Compose). Phase 2's acceptance criteria reference these as "configured by PROMETHEUS_URL and ORBIT_PROMETHEUS_TIMEOUT_MS", but neither variable is wired and the metrics are unscrapable.
- Phase 1 dependencies listed in the plan (cluster targets, V5 migrations, project authorization, workload registration contract) are **absent** from this checkout; Phase 2's allowlist references code paths that depend on them.

---
## 2. Observed Facts vs. Plan Requirements

### 2.1 Compile blocker (B1)
- **File**: `backend/src/main/java/com/orbit/backend/service/ServiceHealthSnapshot.java`
- **Status**: Not tracked in git; `git ls-files --error-unmatch` returns non-zero; `git log --all -- "*ServiceHealthSnapshot*"` returns nothing. The file is absent from this worktree entirely.
- **References from Phase 0 code**:
  - `ClusterRuntime.java:27` — `ServiceHealthSnapshot getHealthSnapshot(...)` — cannot compile
  - `ClusterRuntimeService.java:170,173,175` — `getHealthSnapshot()` calls — cannot compile
  - `KubernetesClusterAdapter.java:80,145,148,153,156,172,177,179,211,218,224,232,238,244,259,275,315,331,335,339,344,349,355,365` — 15 `cannot find symbol` errors
  - `KubernetesClusterAdapterTest.java:8,562,581,581,595,604,614,619,664,668` — test compilation depends on it
- **Build result**: `mvn -B -DskipTests compile` exits 1 with 15 `cannot find symbol: class/service HealthSnapshot` errors across 3 files.

### 2.2 Evidence wire format breakage (B2)
- Phase 2 replaces the current evidence bundle shape with `schemaVersion 1` format:
  ```
  {schemaVersion, target:{id,namespace,workloadKind,workloadName}, capturedAt,
   health:{status,source,observedAt,stale,reason},
   deployment:{desiredReplicas,readyReplicas,updatedReplicas,availableReplicas,observedAt},
   pods:[{name,phase,ready,restartCount,observedAt}],
   events:[{id,type,reason,message,firstObservedAt,lastObservedAt,source}],
   logs:[{podName,containerName,text,observedAt,source}],
   metrics:{cpuCores,cpuPercent,memoryUsageMb,memoryLimitMb,memoryPercent,observedAt,source,unavailableReason},
   limits:{truncated,droppedEventCount,droppedLogCodePoints,serializedBytes}}
  ```
- **Consumers that break and are NOT in the Phase 2 allowlist**:
  - `frontend/src/services/mock/data.ts` — `EvidenceBundle` literals lose `kubernetes`/`metrics.summary`/`deployment.image` → `npm run build` fails
  - `frontend/src/services/mock/mockApi.ts` — returns `EvidenceBundle`
  - `frontend/src/components/incident/EvidenceSection.tsx:119,130,137,158,186,199-200` — reads `evidence.kubernetes.pods`, `evidence.metrics.summary`, `deployment.image/revision/previousRevision/updatedAt`
  - `ai-service/app/graph/workflow.py:71,72,76,77,109,136,138,163,357,358` — reads `evidence["kubernetes"]["pods"]`, `evidence["metrics"]["summary"]`, `evidence["deployment"]["previousRevision"]` → AI grounding silently degrades to zero-anomaly fallback
- Plan notes: "if a needed path is absent or new scope emerges, update this root plan and re-run review"; amendment has not been made.

### 2.3 Prometheus infeasibility (M1-M2)
- Required series (`container_cpu_usage_seconds_total`, `container_memory_working_set_bytes`, `kube_pod_container_resource_requests`, `kube_pod_container_resource_limits`) **do not exist** in either configured scrape config:
  - `infrastructure/prometheus/prometheus.yml`: Compose job for `host.docker.internal:8000-8003` only; no kubelet/cAdvisor/kube-state-metrics.
  - `infrastructure/k8s/prometheus-config.yaml`: pod-annotation SD in `orbit-demo` + 3 static endpoints; no kube-state-metrics.
- `PROMETHEUS_URL` is hardcoded to `http://localhost:9090` in `KubernetesClusterAdapter.java:65`; no env var in `docker-compose.yml` or `application.yml`; `ORBIT_PROMETHEUS_TIMEOUT_MS` read nowhere.
- `collectPrometheusMetrics` queries `process_resident_memory_bytes{service="<deployment>"}`, `http_request_errors_total{...}`, `service_health_status{...}` — wrong series + Prometheus expects seconds not millis (`&time=<epoch millis>` at `:793`).
- `frontend/types.ts:236-240` `MetricSummary` requires `state`; `EvidenceSection.tsx:191` reads `metric.state`.

### 2.4 Phase 1 dependencies absent (M3)
No `ClusterTargetEntity`, `ClusterTargetRepository`, `KubeconfigResolver`, `ProjectMembership*`, `ProjectAuthorizationService`.
- No `application-k8s.yml`; resources are only `application.yml` and `application-postgres.yml`.
- `ServiceEntity.java` has no `clusterTargetId`, no `selectorJson`.
- Migrations: only `V1`, `V2`, `V4` exist; no `V3`, no `V5`.
- `KubernetesClusterAdapter.namespace():1093-1101` throws for any namespace other than `orbit-demo`.
- `readHealthSnapshot():272` hardcodes `"orbit-demo"` literal rather than resolved `namespace` variable.
- `deploymentSelector():1066-1068` returns `"app=" + deployment`, contradicting plan's "do not assume service name equals `app` label".

### 2.5 Health fabricated in read paths (M4)
- `ServiceController` reads *shadow* `ClusterWorkload` cache instead of `getHealthSnapshot`:
  - When `w == null`: `replicas = 1`, `readyReplicas = 1`, `image` fabricated, `revision = 1`
  - `updatedAt`/`lastScannedAt` = `Instant.now()` on every read — no observation behind it
  - `restartsLastHour` populated from cumulative `restartCount`
- `ProjectServiceDto` has no `source`, `observedAt`, `stale`, or `unavailableReason` field.
- `frontend/types.ts:83` `ServiceStatus = 'HEALTHY'|'DEGRADED'|'UNHEALTHY'` has no `UNKNOWN`.

### 2.6 Evidence recomputed per read, never persisted (M5-M6)
- `IncidentController.getIncident:117` calls `gatherEvidenceBundle` on every detail GET — 4 `kubectl` calls + up to 3 Prometheus calls, multiplied by N incidents on Dashboard.
- Nothing persists an evidence ID or `capturedAt`. Plan step 4 ("Preserve source, observation timestamp, freshness, target identity, and evidence reference in incident/diagnosis records") relies on existing `diagnoses.model_metadata` / `diagnoses.evidence_references` TEXT fields — very thin foundation.
- `KubernetesClusterAdapter.gatherEvidenceCore:523` puts `rawPods = podsResult.output()` (full `kubectl get pods -o json`) into the bundle, persisted into `model_metadata` — violates Phase 2's "max 64 KiB serialized evidence bundle" and "redact credential-like values".

### 2.7 Event collection not attributed to target workload (M7)
- `collectEvents:667-669`: `boolean relevant = "Deployment".equals(involvedKind) && deployment.equals(involvedName) || "Pod".equals(involvedKind) && involvedName.startsWith(deployment + "-"); if (relevant || "Deployment".equals(involvedKind) || "Pod".equals(involvedKind))` — trailing OR is `true` for every Deployment/Pod event in the namespace; target events can be pushed out by neighbour workloads.

### 2.8 Allowlist errors — files marked "modify" absent, required-but-unlisted (M8)
**Marked "(modify)", absent (must be `create`):**
- `ServiceHealthSnapshot.java` — also B1
- `ServiceControllerTest.java` — no test exists
- `frontend/utils/serviceHealth.ts` — no such file
- `DashboardPage.test.tsx` — page exists, test does not

**Required but not listed:**
- `infrastructure/k8s/prometheus-config.yaml` — needed for required Prometheus series (M1)
- `frontend/src/services/mock/data.ts` — `EvidenceBundle` literals (B2)
- `frontend/src/services/mock/mockApi.ts` — returns `EvidenceBundle` (B2)
- `frontend/src/components/incident/EvidenceSection.tsx` — evidence renderer (B2)
- `frontend/src/pages/ServiceDetailsPage.tsx` — service view (step 6)
- `ai-service/app/graph/workflow.py` — consumes bundle Phase 2 redefines (B2)
- `.env.example` — `PROMETHEUS_URL` / `ORBIT_PROMETHEUS_TIMEOUT_MS` (Phase 4)

### 2.9 No authorization on surfaces Phase 2 extends (M9)
- `ServiceController` and `IncidentController` perform no principal lookup and no project-membership check. Phase 1 (`ProjectAuthorizationService`, V5 memberships) owns that, and none of it exists. Phase 2 adds `target:{id,namespace,...}` plus Prometheus-derived fields; until Phase 1 lands, any authenticated user can read any project's services/incidents and the new target identity.

### 2.10 Compose cannot exercise Phase 2's metrics path (M10)
- `docker-compose.yml` backend: `SPRING_PROFILES_ACTIVE: k8s` **commented**, `SPRING_JPA_HIBERNATE_DDL_AUTO: update`, no `PROMETHEUS_URL`, no `ORBIT_PROMETHEUS_TIMEOUT_MS`, no kubeconfig dir.
- Compose runs the **simulator**, not Kubernetes. Kind has no Prometheus Deployment at all.

---
## 3. Inferences

- The Phase 0 commit `c28ab96` introduced `ServiceHealthSnapshot` references without adding the type, creating a compile blocker that the Phase 2 allowlist cannot resolve because the file is absent (not merely uncommitted).
- The plan's acceptance criteria reference a `schemaVersion 1` wire format that four existing consumer subsystems depend on; changing the format without updating those consumers is a blast-radius failure, not a Phase 2 implementation oversight.
- The plan's Prometheus requirement (`container_cpu_usage_seconds_total`, etc.) is written as if a production Kind/managed cluster is the deployment target; against this repo's actual configs (Compose + bare Kind), those series are unscrapable.
- Phase 1's absence means Phase 2's new fields (`target.id`, `target.namespace`, evidence timestamps) have no source of population; they would be permanently `UNKNOWN` or fabricated.
- The operator's explicit acceptance at the EGM five-round cap (recorded in plan status) is the only thing permitting proceeding; this report makes the pre-acceptance gaps visible.

---
## 4. Prioritized Findings

### 🔴 BLOCKER (Phase 2 cannot start)
- **B1**: Missing `ServiceHealthSnapshot.java` — backend does not compile; Phase 2 allowlist lists it as "modify" but the file does not exist anywhere in git; it must be created before any Phase 2 code can run.
- **B2**: Evidence wire format `schemaVersion 1` breaks four existing consumer subsystems that are not listed in the Phase 2 allowlist and would require code changes outside this scope to fix.

### 🟠 MAJOR (Phase 2 would produce incorrect/unsafe results)
- **M1**: Required Prometheus series unscrapable in current environments (Kind + Compose). Phase 2's acceptance criteria reference `PROMETHEUS_URL` and series that do not exist in any configured scrape config.
- **M2**: `PROMETHEUS_URL` not wired; existing metric queries use wrong series + wrong time unit.
- **M3**: Phase 1 dependencies absent; Phase 2's new fields have no source of population.
- **M4**: Health fabricated in read paths; controllers use shadow cache with `Instant.now()` timestamps instead of live observation.
- **M5**: Evidence never persisted or attributed; per-read recomputation multiplies Kubernetes calls; no evidence ID or `capturedAt` persisted.
- **M6**: Full `kubectl get pods -o json` (`rawPods`) persisted into `model_metadata` — violates Phase 2's 64 KiB cap and redaction requirements.
- **M7**: Event collection's `relevant` filter is dead code — every Deployment/Pod event passes through.
- **M8**: Allowlist mismatches (4 entries marked "modify" absent; several required-but-unlisted paths).
- **M9**: No authorization on surfaces Phase 2 extends; any authenticated user can cross-project read.
- **M10**: Compose cannot exercise Phase 2's metrics path; runs simulator, not Kubernetes.

### 🟢 MINOR / NITS
- 10 items: unused `LOG_MAX_CHARS`, `--tail=40` vs `--tail=50`, unbounded `rawPods`, synthetic verification results, hardcoded defaults, field mislabels, `useMock` default, `EvidenceBundle` omission of deployment fields, missing `ready` field on pods, etc.

---
## 5. Phase 1 Dependencies — What Is Missing

| Artifact | Plan Reference | Status in this checkout |
|---|---|---|
| `application-k8s.yml` | Phase 1 config; Phase 2 references k8s profile | Absent; only `application.yml`, `application-postgres.yml` exist |
| `ClusterTargetEntity` / `ClusterTargetRepository` | V5 contract; Phase 2 `target:{id,...}` has no source | Absent |
| `KubeconfigResolver` | V5; resolves credential_ref to file path | Absent |
| `ProjectMembership*` / `ProjectAuthorizationService` | V5; gates who can register/execute | Absent |
| `V3` / `V5` DB migrations | Plan expects V1–V5; only V1, V2, V4 exist | Absent |
| `services.selector_json` / `services.cluster_target_id` | V5 adds to services table | `ServiceEntity.java` has neither |
| `infrastructure/k8s/prometheus-config.yaml` | Plan allowlists it under Phase 2; needed for series | Present as ConfigMap but no kube-state-metrics job |
| `PROMETHEUS_URL` / `ORBIT_PROMETHEUS_TIMEOUT_MS` | Plan says "configured by" these | Neither present in Compose or code |
| `frontend/src/utils/serviceHealth.ts` | Phase 2 allowlist modify entry | File does not exist |
| `frontend/src/services/mock/data.ts` | Phase 2 allowlist not listed; `EvidenceBundle` literals | File exists but would break with new wire format |
| `frontend/src/services/mock/mockApi.ts` | Phase 2 allowlist not listed | File exists; returns `EvidenceBundle` |
| `frontend/src/components/incident/EvidenceSection.tsx` | Phase 2 allowlist not listed | File reads old evidence shape |
| `STATUS.md` / `ORBIT_VERIFICATION_2026-11-26.md` | Plan says "modify"; currently reflect 92/92 test claim not reproducible from this commit | Present but contents may not match current code |

---
## 6. What Would Be Needed to Unblock Phase 2

To start Phase 2 from this checkout, the following would need to be in place **before** any Phase 2 code is written:

1. **Create `ServiceHealthSnapshot.java`** — the full type with all accessors (`unknown()`, `limitReason()`, `status()`, `source()`, `observedAt()`, `stale`, `reason()`, `desiredReplicas()`, `readyReplicas()`, `availableReplicas()`, `observedAt()`, `restartCount`, `cpuPercent`, `memoryUsageMb`, `memoryLimitMb`, `cpuCores`, `memoryPercent`, `unavailableReason`). This is a `create` not a `modify`; the allowlist entry should be changed.

2. **Amend Phase 2 plan** for the evidence wire format blast radius:
   - Either update all four breaking consumer subsystems (`mock/data.ts`, `mock/mockApi.ts`, `EvidenceSection.tsx`, `workflow.py`) to the new shape, **or**
   - Add a compatibility shim/adapter layer, **or**
   - Restate the acceptance criteria to acknowledge the breakage and plan the consumer updates separately.

3. **Add Prometheus scraping infrastructure**:
   - Either add kube-state-metrics + cAdvisor to Kind, update `infrastructure/k8s/prometheus-config.yaml` (and add it to the allowlist), **or**
   - Restate Phase 2's metrics requirement as `unavailable`-only for the current environments and add `PROMETHEUS_URL` / `ORBIT_PROMETHEUS_TIMEOUT_MS` to `docker-compose.yml`.

4. **Phase 1 must be merged first** (or its essential contract backported):
   - Cluster targets, V5 migrations, project authorization, workload registration contract.
   - Without Phase 1, `target.id` has no source, namespace is hardcoded to `orbit-demo`, and authorization holes exist.

5. **Create missing allowlisted files** or change allowlist entries:
   - `ServiceHealthSnapshot.java` → change "modify" to "create"
   - `frontend/src/utils/serviceHealth.ts` → create or change allowlist
   - `ServiceControllerTest.java` → create or change allowlist
   - `frontend/src/pages/ServicesPage.test.tsx` → create or change allowlist

---
## 7. Git State Summary

```
$ git status --short --branch
## agent/opencode-phase2-preflight...c28ab96 a/opencode-phase2-preflight (HEAD)
M  ORBIT_IMPLEMENTATION_LOG_2026-11-27.md
M  ORBIT_VERIFICATION_2026-11-26.md
?? ORBIT_PHASE2_PREFLIGHT_OPENCODE_2026-11-27.md  (this report)

$ git branch --show-current
agent/opencode-phase2-preflight

$ git rev-parse HEAD
c28ab96a24b33269db9e32138c9f7d2b9da634c6

$ git diff --cached --name-only

$ git diff --cached --check
No staged changes.

$ git diff --name-only
(no diff output — clean working tree except untracked report file)
```

Only the single new file `ORBIT_PHASE2_PREFLIGHT_OPENCODE_2026-11-27.md` is to be staged. No source files, tests, `docs/`, or plan files are to be modified.

---
## 8. Next Recommended Task

The operator should review this report and decide one of:

**(a)** Accept the plan at the EGM five-round cap and proceed to Phase 0 corrections (reproduce focused existing failure, add regression tests, implement corrections in small groups, run focused named tests, launch backend `k8s` profile against Kind, update logs). This is the path the plan already recorded as accepted on 2026-11-27.

**(b)** Amend the plan to address the three blocker/major categories identified above before proceeding: (i) create `ServiceHealthSnapshot.java`, (ii) amend the evidence wire format section for consumer blast radius, (iii) add Prometheus scraping or restate metrics as unavailable-only.

**(c)** Merge Phase 1 first, then revisit the Phase 2 preflight. Phase 1 delivers the cluster target model, V5 migrations, project authorization, and workload registration contract that Phase 2 depends on for populated `target.{id,namespace}` and authorized access.

No source changes, test changes, plan changes, or git operations (no reset/clean/stash/switch/merge/push) should be performed beyond staging and committing this single report file.