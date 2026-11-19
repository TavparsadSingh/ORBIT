# Book 4 — Kubernetes and Kind

> **Purpose.** Kubernetes from first principles to the exact manifests in this repo. By the end you
> should be able to explain every YAML field ORBIT ships, and defend the RBAC file as the system's
> hardest safety boundary.

---

## 1. Kubernetes in one page

Kubernetes is a **declarative reconciliation engine**. You write the desired state; controllers
compare it with observed state and act to close the gap, forever.

```
you: kubectl apply -f x.yaml
        │  (desired state → API server → etcd)
        ▼
   ┌─────────────┐   watch    ┌──────────────────┐
   │ API server  │───────────►│ controller-manager│  "3 replicas wanted, 2 exist"
   └──────┬──────┘            └────────┬─────────┘
          │                            │ create pod
          ▼                            ▼
   ┌─────────────┐            ┌──────────────────┐
   │  scheduler  │───────────►│ kubelet (node)    │──► container runtime
   └─────────────┘            └──────────────────┘
                                       │ probes, restarts, logs
                                       ▼
                              status back into the API
```

Three consequences that matter for ORBIT:

1. **`kubectl apply` is not the interesting part** — the interesting part is that the cluster will
   undo manual drift. A rollback that "works" because someone edited a pod will be reverted.
2. **Restart ≠ fix.** Restarting a CrashLooping pod restarts the loop. That is exactly why ORBIT
   verifies after acting.
3. **RBAC is real.** If the credential lacks `delete`, no code path can delete, regardless of what
   the code intends.

---

## 2. Object model, in the order you meet it

| Object | What it is | ORBIT usage |
|---|---|---|
| **Namespace** | A name scope for objects and RBAC | `orbit-demo` |
| **Pod** | One or more containers scheduled together; the atomic unit | Created by Deployments, never by ORBIT directly |
| **ReplicaSet** | Maintains N identical pods for one template hash | Created by Deployments; a new RS appears on every template change |
| **Deployment** | Declarative rollout + revision history over ReplicaSets | 4 of them; the unit ORBIT reads and mutates |
| **Service** | Stable virtual IP + DNS + load balancing over pods | ClusterIP `:80` → pod `:8000` |
| **ConfigMap** | Non-secret configuration | `prometheus-config` |
| **Secret** | Sensitive configuration (base64, not encrypted at rest by default) | **Not used** — RBAC explicitly omits `secrets` |
| **ServiceAccount** | Identity for a pod/process | `orbit-controller-sa` |
| **Role / RoleBinding** | Namespace-scoped permissions and their grant | `orbit-bounded-operator` |
| **ClusterRole / ClusterRoleBinding** | Cluster-wide permissions | **Deliberately absent** |
| **Event** | A recorded occurrence (`Scheduled`, `BackOff`, `FailedMount`, …) | Evidence source |
| **ConfigMap (dashboard)** | — | Grafana dashboard ships as JSON, applied separately |

**The ownership chain you must be able to draw:**

```
Deployment orders-service
   └── ReplicaSet orders-service-6c8d5f4b7        (one per pod-template hash)
         ├── Pod orders-service-6c8d5f4b7-t8wq2
         └── Pod orders-service-6c8d5f4b7-x9m3p
Service orders-service  ──selector app=orders-service──►  those pods
```

---

## 3. The four failure modes ORBIT targets

| Failure | Signature in the cluster | Where ORBIT sees it |
|---|---|---|
| **CrashLoopBackOff** | `restartCount` climbing, `containerStatuses.state.waiting.reason = CrashLoopBackOff`, backoff doubling, `BackOff` events | pods, events, logs, `*_container_restarts` metric |
| **OOMKilled** | `lastState.terminated.reason = OOMKilled`, `exitCode 137`, memory working set at limit | pods, events, memory metric |
| **ImagePullBackOff** | `waiting.reason = ImagePullBackOff` / `ErrImagePull`, `Failed` events with `Failed to pull image` | pods, events, deployment image field |
| **Latency degradation** (probe-adjacent) | readiness failures, p95 climb, request rate collapse | Prometheus metrics, logs |

**What ORBIT does *not* target (and should say so):** node failures, DNS/CoreDNS, storage, network
policy, RBAC misconfiguration, control-plane outages. The scope is deliberately narrow: three failure
classes, three tools.

---

## 4. Probes, resources, and why they are in the manifests

### 4.1 Probes

```yaml
livenessProbe:                 # "is this container wedged?" → restart it
  httpGet: { path: /health, port: 8000 }
  initialDelaySeconds: 10
  periodSeconds: 10
  failureThreshold: 3
readinessProbe:                # "should traffic reach it?" → remove from Service endpoints
  httpGet: { path: /health, port: 8000 }
  initialDelaySeconds: 5
  periodSeconds: 5
  failureThreshold: 2
```

| Probe | Failure consequence | Wrong configuration consequence |
|---|---|---|
| **Liveness** | kubelet kills and restarts the container | Too aggressive ⇒ restart storms; too lax ⇒ a wedged pod serves forever |
| **Readiness** | Pod removed from Service endpoints, no restart | Too aggressive ⇒ flapping traffic; too lax ⇒ 503s to users |
| **Startup** (not used) | Delays liveness until the app is up | Needed for slow boot; ORBIT uses `initialDelaySeconds` instead |

**Design note:** both probes hit `/health`, and the demo services return **503** when
`FAIL_MODE != healthy`. That is intentional: a `crash` fault must actually produce restarts, so the
liveness probe must fail. A health endpoint that returns 200 no matter what would make the whole
evaluation theatre.

### 4.2 Resource requests and limits

```yaml
resources:
  requests: { cpu: "100m", memory: "64Mi" }
  limits:   { cpu: "500m", memory: "128Mi" }
```

| Field | Meaning | Why it matters here |
|---|---|---|
| `requests` | Guaranteed/scheduling reservation | The scheduler only places a pod where 100m CPU and 64Mi are available |
| `limits.cpu` | Throttled above this | Burstable, no OOM risk from CPU |
| `limits.memory` | **Exceeded ⇒ OOMKill** | This is the mechanism that makes the `oom` fault produce a real `OOMKilled` |

**The memory limit is the experiment.** `services/*/app.py` `oom` mode allocates 64 MB chunks; with a
128Mi limit, the container is killed by the kernel, and Kubernetes records `OOMKilled` with exit code
137. That is a genuine cluster signal, not a simulated string.

### 4.3 `revisionHistoryLimit: 5`

Keeps the last five ReplicaSets. `kubectl rollout undo` needs at least one previous ReplicaSet, which
is why `setup-kind.ps1` deliberately seeds a second revision on `orders-service`:

```
ReplicaSet orders-service-<hash1>   revision 1
ReplicaSet orders-service-<hash2>   revision 2   ← new template (e.g. changed env/annotation)
```

Without that second revision, `rollback_deployment` has nothing to roll back to and policy would
(correctly) block it.

---

## 5. `infrastructure/k8s/` annotated

### 5.1 `namespace.yaml`

```yaml
apiVersion: v1
kind: Namespace
metadata:
  name: orbit-demo
  labels:
    name: orbit-demo
    orbit.io/managed-by: orbit
    orbit.io/environment: local-prototype
```

Every ORBIT object carries `orbit.io/managed-by: orbit`, so you can select the whole system with
`-l orbit.io/managed-by=orbit`. The environment label prevents confusion with anything else on the
machine.

### 5.2 `deployments.yaml` — 4 Deployments + 4 Services

| Workload | Replicas | Image | Container port | Service |
|---|---:|---|---:|---|
| `orders-service` | 2 | `orbit/orders-service:v1.0.0` | 8000 | ClusterIP `:80` |
| `payments-service` | 2 | `orbit/payments-service:v1.0.0` | 8000 | ClusterIP `:80` |
| `inventory-service` | 2 | `orbit/inventory-service:v1.0.0` | 8000 | ClusterIP `:80` |
| `weather-service` | 1 | `orbit/weather-service:v1.0.0` | 8000 | ClusterIP `:80` |

Shared pod template features:

```yaml
labels:      { app: <name>, orbit.io/managed-by: orbit }
annotations:
  prometheus.io/scrape: "true"
  prometheus.io/port: "8000"
  prometheus.io/path: "/metrics"
imagePullPolicy: IfNotPresent
env: [{ name: SERVICE_VERSION, value: "v1.0.0" }]
```

| Field | Reason |
|---|---|
| `app: <name>` | The Service selector. Break this and the Service silently has zero endpoints |
| `imagePullPolicy: IfNotPresent` | Images are side-loaded by Kind; a pull attempt would fail (no registry) |
| Prometheus annotations | Pod-discovery scraping: the annotations are the contract, not a static target list |

`revisionHistoryLimit: 5` is set on each Deployment.

**Consistent-label rule:** pod labels must include `app`, because both the Service selector and the
adapter's `kubectl get pods -l app=<name>` depend on it. Change one, break both.

### 5.3 `rbac.yaml` — the safety centrepiece

```yaml
ServiceAccount orbit-controller-sa            (namespace orbit-demo)

Role orbit-bounded-operator  (namespace-scoped — NOT a ClusterRole)
  apiGroups [""]:
    resources: pods, pods/log, events, services
    verbs:     get, list, watch
  apiGroups ["apps"]:
    resources: deployments, replicasets
    verbs:     get, list, watch, patch

RoleBinding orbit-bounded-operator-binding
  subject: ServiceAccount orbit-controller-sa
  roleRef: Role orbit-bounded-operator
```

**What is granted and why**

| Grant | Needed by |
|---|---|
| `get/list/watch pods` | `collectEvidence` (pod phases, restarts, reasons) |
| `get pods/log` | Log evidence |
| `get/list/watch events` | Event evidence |
| `get/list/watch services` | Service/endpoint context |
| `get/list/watch deployments` | Current revision, replicas, image |
| `patch deployments` | The three controlled tools (restart = annotation patch, scale = `spec.replicas`, rollback = template patch) |
| `patch/get replicasets` | Rollback source and revision inspection |

**What is deliberately absent — memorise this list**

| Absent | Attack it prevents |
|---|---|
| `delete` on anything | Destructive removal of workloads |
| `pods/exec`, `pods/attach` | Arbitrary shell inside a pod = arbitrary cluster access |
| `secrets` | Credential exfiltration |
| `nodes`, `namespaces`, `clusterroles`, `clusterrolebindings` | Privilege escalation beyond `orbit-demo` |
| `create` on pods/deployments | Preventing the agent from creating new workloads |
| Any `ClusterRole` | Cross-namespace reach |

**The sentence to say:** *"The agent's authority is not limited by a prompt; it is limited by an RBAC
Role that has no `delete`, no `exec`, and no `secrets`."*

### 5.4 `prometheus-config.yaml` — pod-discovery scraping

```yaml
- job_name: "orbit-microservices"
  kubernetes_sd_configs:
    - role: pod
      namespaces: { names: [orbit-demo] }
  relabel_configs:
    - source_labels: [__meta_kubernetes_pod_annotation_prometheus_io_scrape]
      action: keep
      regex: true
    - source_labels: [__meta_kubernetes_pod_annotation_prometheus_io_path]
      action: replace
      target_label: __metrics_path__
      regex: (.+)
    # … pod IP + annotated port
```

| Concept | Meaning |
|---|---|
| `role: pod` | Discover every pod in the namespace as a scrape target |
| `keep` + `regex: true` | Only pods that opted in via the annotation |
| `__metrics_path__` replacement | Honour the annotated path |
| Pod IP + annotated port | Scrape `http://<podIP>:8000/metrics` |

**Why pod discovery instead of static targets:** pod IPs change on every restart. Discovery keeps
scraping correct across the restarts ORBIT itself causes — which is a prerequisite for post-action
verification to mean anything.

---

## 6. Kind

Kind = **K**ubernetes **in** **D**ocker: each cluster node is a container running `kubeadm`-bootstrapped
Kubernetes.

### 6.1 `infrastructure/kind/kind-config.yaml`

```yaml
kind: Cluster
apiVersion: kind.x-k8s.io/v1alpha4
name: orbit-cluster
nodes:
  - role: control-plane
  - role: worker
    labels: { orbit.io/workload: user-services }
  - role: worker
    labels: { orbit.io/workload: observability }
```

| Choice | Rationale (stated in the file's own comments) |
|---|---|
| 3 nodes | Demonstrates that pods are scheduled, not just run; `kubectl get pods -o wide` shows real node placement |
| Node labels | Allow future `nodeSelector`/affinity rules to separate workloads from observability |
| **No `extraPortMappings`** | Demo workloads are ClusterIP-only, so host ports stay free for the Compose stack (5173, 8080, 9090, 3000) |

**Naming precision for the viva:** cluster = `orbit-cluster`, namespace = `orbit-demo`. There is no
"orbit-demo cluster".

### 6.2 `kind load docker-image`

Kind nodes cannot see the host's Docker image store. `setup-kind.ps1` therefore runs:

```
docker build -t orbit/orders-service:v1.0.0 services/orders-service
kind load docker-image orbit/orders-service:v1.0.0 --name orbit-cluster
```

Combined with `imagePullPolicy: IfNotPresent`, the pod starts from the side-loaded image without any
registry.

### 6.3 What `setup-kind.ps1` does

1. `kind get clusters` → create from `kind-config.yaml` if absent (idempotent).
2. Build the four demo images (skippable with `-SkipBuild`).
3. `kind load docker-image` each one.
4. `kubectl apply` namespace → RBAC → workloads.
5. Seed a **second revision** on `orders-service` so `kubectl rollout history` has ≥ 2 entries.
6. `$ErrorActionPreference = "Stop"` — any step failing aborts instead of half-deploying.

---

## 7. Rollout, rollback, restart, scale — the four verbs ORBIT uses

### 7.1 Restart (`restart_service`)

Idiomatic restart = patch the pod template with a timestamp annotation, forcing a new ReplicaSet:

```
kubectl -n orbit-demo patch deployment orders-service \
  -p '{"spec":{"template":{"metadata":{"annotations":{"kubectl.kubernetes.io/restartedAt":"2026-11-19T09:15:00Z"}}}}}'
```

A rolling restart, not a delete. RBAC grants `patch` on deployments, so this is legal; `delete` is
not.

### 7.2 Rollback (`rollback_deployment`)

```
kubectl -n orbit-demo rollout undo deployment/orders-service --to-revision=<n>
```

Requires `previousRevision >= 1` — enforced by `PolicyEngine`. It needs the ReplicaSet history that
`revisionHistoryLimit: 5` and the seeded second revision provide.

### 7.3 Scale (`scale_service`)

```
kubectl -n orbit-demo scale deployment orders-service --replicas=<n>
```

`PolicyEngine` enforces the lower bound `1` and documents an upper bound of `5`. **Honest gap:** the
upper bound is an explicit `TODO` in `PolicyEngine`; see Book 5 §8 and Book 10 §8.

### 7.4 Verify

Fresh reads only:

```
kubectl -n orbit-demo get deployment orders-service -o json
kubectl -n orbit-demo get pods -l app=orders-service -o json
kubectl -n orbit-demo get events --field-selector involvedObject.name=orders-service
```

`KubernetesClusterAdapter` parses the JSON and produces `SUCCESS`/`FAILED`/`INCONCLUSIVE`. It never
reuses pre-action data.

---

## 8. kubectl commands you should be fluent in

```bash
# Context
kind get clusters
kubectl config current-context
kubectl cluster-info --context kind-orbit-cluster

# Inventory
kubectl -n orbit-demo get all
kubectl -n orbit-demo get pods -o wide
kubectl -n orbit-demo get deployments,replicasets,services

# Diagnosis
kubectl -n orbit-demo describe pod <pod>
kubectl -n orbit-demo logs <pod> --tail=100
kubectl -n orbit-demo logs <pod> -p            # previous container (post-crash)
kubectl -n orbit-demo get events --sort-by=.lastTimestamp
kubectl -n orbit-demo get pod <pod> -o jsonpath='{.status.containerStatuses[0].restartCount}'

# History / rollback
kubectl -n orbit-demo rollout history deployment/orders-service
kubectl -n orbit-demo rollout undo deployment/orders-service --to-revision=1
kubectl -n orbit-demo rollout status deployment/orders-service --timeout=60s

# Scale / restart
kubectl -n orbit-demo scale deployment/orders-service --replicas=3
kubectl -n orbit-demo rollout restart deployment/orders-service

# Access without NodePort
kubectl -n orbit-demo port-forward svc/orders-service 8000:80
curl http://localhost:8000/health

# RBAC self-check (the money shot)
kubectl auth can-i delete pods -n orbit-demo \
  --as=system:serviceaccount:orbit-demo:orbit-controller-sa      # → no
kubectl auth can-i create pods/exec -n orbit-demo \
  --as=system:serviceaccount:orbit-demo:orbit-controller-sa      # → no
kubectl auth can-i patch deployments -n orbit-demo \
  --as=system:serviceaccount:orbit-demo:orbit-controller-sa      # → yes
```

That three-line `auth can-i` sequence is the most persuasive demo in the repository. Run it if you
get the chance.

---

## 9. Failure catalogue (Kubernetes-specific)

| Symptom | Cause | Diagnosis | Fix |
|---|---|---|---|
| `ImagePullBackOff` | image absent from the Kind node | `kubectl describe pod` → `Failed to pull image` | `kind load docker-image orbit/orders-service:v1.0.0 --name orbit-cluster` |
| `ErrImagePull` | wrong tag or registry auth | same | correct the tag; never rely on `latest` |
| `CrashLoopBackOff` | app exits or liveness fails | `kubectl logs -p`, `describe` → `Last State: Terminated` | fix the app; a restart alone will loop again |
| `OOMKilled` (137) | memory limit exceeded | `describe` → `Last State: Terminated, Reason: OOMKilled` | raise limit or fix the leak |
| `Pending` forever | insufficient resources / no matching node | `describe pod` → `FailedScheduling` | lower requests or add capacity |
| `0/1 Ready`, Service has no endpoints | readiness probe failing | `kubectl get endpoints <svc>` | fix `/health`; check probe port/path |
| `RunContainerError` | bad command/entrypoint | `describe` | fix args |
| `CreateContainerConfigError` | missing ConfigMap/Secret key | `describe` | create the referent |
| Rollback says "no rollout history" | only one revision exists | `rollout history` | seed a second revision (as `setup-kind.ps1` does) |
| `forbidden` from the backend | RBAC denial | check the ServiceAccount and Role | grant only the specific verb/resource needed |
| Port-forward dies | pod restarted | — | re-run `port-forward`; consider a Service target |
| Namespace stuck `Terminating` | finalizers | `kubectl get ns orbit-demo -o json` | remove the finalizer as a last resort |

---

## 10. Ten questions with answers

1. **Why Kind and not Minikube?** Nodes are containers, multi-node is a list, images side-load, and
   it coexists with Compose on the same Docker engine.
2. **Why no `extraPortMappings`?** ClusterIP-only workloads; host ports belong to the Compose stack.
3. **Why `revisionHistoryLimit: 5`?** Rollback needs history; five is enough for a demo without
   accumulating ReplicaSets.
4. **Why both probes?** Liveness drives restarts (the CrashLoop experiment); readiness drives
   endpoints (the availability story).
5. **Why is the memory limit the key field?** It is what turns the `oom` fault into a real
   `OOMKilled`.
6. **Why is RBAC a `Role` and not a `ClusterRole`?** Namespace confinement: a compromised control
   plane still cannot see the rest of the cluster.
7. **What can the agent *not* do?** No delete, no exec, no attach, no secrets, no nodes, no
   namespaces.
8. **How does rollback actually work?** `rollout undo --to-revision=n` restores a previous
   ReplicaSet's pod template.
9. **Why pod-discovery scraping?** Pod IPs change on restart, and ORBIT causes restarts.
10. **What is out of scope?** Node, network, storage, DNS, and control-plane failures.
