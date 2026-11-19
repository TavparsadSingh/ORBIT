# Book 9 — Prometheus and Grafana

> **Purpose.** Observability from first principles to the exact scrape configs, metric names, PromQL
> queries, and verification predicates used in ORBIT. The core claim of this book is one sentence:
> **verification is a numeric predicate over fresh telemetry, not an impression.**

---

## 1. Why observability is a *layer* in ORBIT, not a feature

The 5-layer model is:

```
Intent → Evidence → Reasoning → Control → Verification
```

Observability supplies the two ends of that chain:

| Layer | What observability contributes |
|---|---|
| **Evidence** | Pod phase, restart counts, events, logs, memory/error metrics |
| **Verification** | Fresh post-action reads: deployment generation/availability, pod readiness, metric state |

Everything in the middle (reasoning, policy, approval) is *about* the evidence and *judged by* the
verification. If either end is fabricated, the whole loop is theatre.

---

## 2. Observability fundamentals

### 2.1 The three signal types, and who owns them in ORBIT

| Signal | Nature | Owner in ORBIT | Not stored in PostgreSQL |
|---|---|---|---|
| **Metrics** | Numeric time series, cheap to aggregate | Prometheus (`:9090`) scraping `/metrics` | yes |
| **Logs** | Timestamped text lines, high volume | Kubernetes API (`kubectl logs`) | yes |
| **Events** | Discrete cluster state changes with a reason | Kubernetes API (`kubectl get events`) | yes |
| **Traces** | Request spans across services | **not implemented** — Phase 2 | — |

**The boundary decision (frozen):** PostgreSQL stores decisions (incidents, diagnoses, approvals,
audit), never telemetry. Prometheus stores metrics; Kubernetes stores state and events; the containers
store logs. Book 8 §1 argues the same point from the database side.

### 2.2 Pull vs push

```
PULL (Prometheus)                        PUSH (would be the alternative)
Prometheus ──GET /metrics──► service     service ──POST──► collector
```

ORBIT is pull-based, which has three consequences worth naming:

1. **The observer decides what to collect.** A service cannot inject arbitrary data into the
   monitoring system; it can only expose an endpoint that Prometheus chooses to scrape.
2. **Target liveness is observable.** A failed scrape is itself a signal (`up == 0`).
3. **Scrape interval bounds freshness.** With `scrape_interval: 5s`, a metric read right after an
   action can be up to 5 s stale — which is why the verification logic prefers *Kubernetes object
   state* (read live via `kubectl`) over metrics for the decisive SUCCESS/FAILED judgement.

That last point is a subtle and defensible design decision: metrics are **corroborating** evidence,
Kubernetes object status is **authoritative** evidence.

### 2.3 The four golden signals

| Signal | ORBIT metric | Where |
|---|---|---|
| **Latency** | `http_request_duration_seconds_average`, `http_request_duration_seconds_max` | `/metrics` on each demo service |
| **Traffic** | `http_requests_total` | same |
| **Errors** | `http_request_errors_total`, `orders_rejected_total` | same |
| **Saturation** | `process_resident_memory_bytes`, `http_requests_in_flight` | same |

The dashboard's panels map to these four almost 1:1, which is the reason it reads as a real
reliability dashboard rather than a demo screenshot.

---

## 3. The metric contract

### 3.1 Exposition format

Prometheus text format 0.0.4, served as `text/plain; version=0.0.4` from `GET /metrics`:

```
# HELP http_requests_total Total number of HTTP requests processed.
# TYPE http_requests_total counter
http_requests_total{service="orders-service"} 42
```

| Element | Rule | ORBIT example |
|---|---|---|
| `# HELP` | One-line description | `Total number of HTTP 5xx errors returned.` |
| `# TYPE` | `counter`, `gauge`, `histogram`, `summary` | `counter` for requests, `gauge` for health |
| Metric name | `snake_case`, unit suffix where applicable | `process_resident_memory_bytes` |
| Labels | `{key="value"}` | `{service="orders-service"}` |
| Sample | `<name>{<labels>} <value>` | 42 |

### 3.2 Every metric ORBIT emits

From `services/*/app.py` (`orders-service`, `payments-service`, `inventory-service`,
`weather-service`):

| Metric | Type | Meaning |
|---|---|---|
| `http_requests_total` | counter | Total requests through the middleware |
| `http_request_errors_total` | counter | Requests that returned ≥ 500 |
| `http_request_duration_seconds_average` | gauge | `latency_total / request_count` |
| `http_request_duration_seconds_max` | gauge | Worst observed duration |
| `http_requests_in_flight` | gauge | Concurrent requests right now |
| `orders_created_total` | counter | Business counter (orders variant) |
| `orders_rejected_total` | counter | Load-shed or fault rejections |
| `orders_revenue_total` | counter | Sum of created order value |
| `orders_recent_count` | gauge | Entries in the bounded buffer (max 100) |
| `process_resident_memory_bytes` | gauge | **Estimated** RSS: ~32 MB base + OOM buffer + buffer entries |
| `service_health_status` | gauge | `1` when `fail_mode == "healthy"`, else `0` |

**Two honest details:**

1. `process_resident_memory_bytes` is **computed**, not read from the OS
   (`32*1024*1024 + buffer_bytes + recent_count*512`). It is a modelling choice that makes the OOM
   graph legible; the *real* OOM is produced by the kernel against the 128Mi container limit.
2. `service_health_status` is a **binary projection of the fault-mode flag**, not a probe result. The
   actual probe result is the HTTP status of `/health` (503 in `crash`/`oom`), which is what Kubernetes
   acts on.

### 3.3 Naming rules you can defend

| Rule | Why |
|---|---|
| Counters end in `_total` | `rate()` on a counter is meaningful; on a gauge it is not |
| Base units (seconds, bytes) | Prevents `_ms`/`_s` confusion in queries and dashboards |
| Labels are low-cardinality | `service` has 4 values; a `pod` label would multiply series on every restart |
| Health is 0/1 | Makes `avg()` and `min()` meaningful across replicas |

**What is missing and worth naming:** no histogram. A `histogram_quantile(0.95, sum by (le) (rate(http_request_duration_seconds_bucket[5m])))` p95 would be
more correct than `average`, and adding `http_request_duration_seconds_bucket` is the obvious next
step. Saying this shows you know the difference between an average and a percentile.

---

## 4. Prometheus

### 4.1 Architecture

```
        scrape (pull, every 5s)
┌──────────────┐   ────────────────►  /metrics on 4 demo services (host:8000-8003)
│  Prometheus  │
│   :9090      │   TSDB (local block files, 15-day default retention)
└──────┬───────┘
       │ HTTP API
       ├──► /api/v1/query        (instant query — used by the Java adapter)
       ├──► /api/v1/query_range  (dashboards)
       └──► Grafana :3000
```

| Component | Function |
|---|---|
| **Scrape loop** | Fetch `/metrics` per target per interval, append samples |
| **TSDB** | Compress, index by `__name__` + label set, chunk into 2-hour blocks |
| **Rule engine** | Evaluate recording/alerting rules (`evaluation_interval: 5s`; none defined here) |
| **HTTP API** | PromQL over HTTP — the only interface ORBIT uses |
| **Service discovery** | Static (Compose) or Kubernetes pod discovery (cluster) |

### 4.2 `infrastructure/prometheus/prometheus.yml` (Compose)

```yaml
global:
  scrape_interval: 5s
  evaluation_interval: 5s

scrape_configs:
  - job_name: "prometheus"
    static_configs:
      - targets: ["localhost:9090"]        # self-scrape

  - job_name: "orbit-demo-host-services"
    metrics_path: /metrics
    static_configs:
      - targets:
          - "host.docker.internal:8000"    # orders-service
          - "host.docker.internal:8001"    # payments-service
          - "host.docker.internal:8002"    # inventory-service
          - "host.docker.internal:8003"    # weather-service
        labels:
          environment: "orbit-compose"
```

| Choice | Reason |
|---|---|
| `5s` interval | Crash/restart signals need to appear within a demo-friendly window |
| `localhost:9090` self-scrape | `up{job="prometheus"}` proves Prometheus itself is alive |
| `host.docker.internal:800x` | The demo services run **on the host**, not in Compose — so Prometheus reaches out of the container |
| Fixed ports 8000–8003 | Four services, one port each, easy to start by hand |
| `environment` label | Distinguishes the Compose stack's series from any cluster series |

**The design statement in the file's own comment:** *"Docker Compose does not run the demo
microservices. Start them on the host… and the host targets below become live automatically through
`host.docker.internal`."* That is the observer-outside-the-observed architecture expressed as
configuration.

### 4.3 `infrastructure/k8s/prometheus-config.yaml` (cluster)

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
    - source_labels: [__address__, __meta_kubernetes_pod_annotation_prometheus_io_port]
      action: replace
      regex: ([^:]+)(?::\d+)?;(\d+)
      replacement: $1:$2
      target_label: __address__
```

| Concept | Meaning |
|---|---|
| `role: pod` | Discover pods as targets via the API server |
| `keep` + `regex: true` | Opt-in scraping: only pods that carry the annotation |
| `__metrics_path__` replacement | Honour the annotated path |
| `__address__` replacement | Rewrite the target to `podIP:annotatedPort` |

The opt-in annotations live on the pod template in `deployments.yaml`:

```yaml
annotations:
  prometheus.io/scrape: "true"
  prometheus.io/port: "8000"
  prometheus.io/path: "/metrics"
```

**Why discovery instead of static targets:** pod IPs change on every restart, and ORBIT *causes*
restarts. A static target list would go stale exactly when it matters, and post-action verification
would then read silence. This is the strongest technical argument in the observability layer.

### 4.4 PromQL used in this repository

```promql
# Instant queries issued by KubernetesClusterAdapter.collectPrometheusMetrics
process_resident_memory_bytes{service="orders-service"}
http_request_errors_total{service="orders-service"}
service_health_status{service="orders-service"}

# Dashboard panels (infrastructure/k8s/grafana-dashboard.json)
process_resident_memory_bytes{service=~"orders-service|payments-service|inventory-service"}
rate(http_request_errors_total[1m])
service_health_status
http_request_errors_total
```

| Function | Meaning | Why used |
|---|---|---|
| `rate(x[1m])` | Per-second increase over 1 m | Converts a counter into an error *rate* |
| `=~` regex matcher | Label regex | One panel for three services |
| `{service="orders-service"}` equality matcher | Exact label | Per-service evidence query |

**PromQL concepts to have ready:**

| Concept | One-line explanation |
|---|---|
| **Instant vector** | One sample per matching series at a point in time |
| **Range vector** | Samples over a window (`[1m]`) — only functions like `rate`/`increase` accept it |
| **Counter reset** | A process restart resets counters to 0; `rate()` handles the reset |
| **Staleness** | A disappeared series is marked stale after ~5 min; it is not interpolated |
| **`up` metric** | Synthesised by Prometheus: 1 if the last scrape succeeded |

---

## 5. The Java side: how evidence and verification actually read metrics

`KubernetesClusterAdapter` (active only under the `k8s` profile):

```java
private static final String PROMETHEUS_URL =
    System.getenv().getOrDefault("PROMETHEUS_URL", "http://localhost:9090");
```

### 5.1 Metric evidence collection

```java
for each query in [memory, errors, health]:
    url = PROMETHEUS_URL + "/api/v1/query?query=" + URLEncoder.encode(query) + "&time=" + now
    HttpURLConnection conn   (connectTimeout 5000, readTimeout 5000)
    if HTTP 200 and body.status == "success":
        for each result: metrics.add({name, value: result.value[1], labels: result.metric})
```

| Property | Reason |
|---|---|
| Java `HttpURLConnection` rather than `kubectl curl` | No extra binary, no shell, bounded timeouts |
| Query URL-encoded | Labels contain quotes and braces |
| `metrics.summary[]` shape | Matches what the Python `analyze_evidence` node expects |
| Any failure ⇒ `evidenceWarnings` | Graceful degradation: evidence is still usable without metrics |

**`&time=` uses `System.currentTimeMillis()`** — Prometheus expects *seconds* for `time`. Passing
milliseconds is harmless in practice (Prometheus treats a far-future timestamp as "now" for instant
queries in most builds), but it is technically incorrect. A precise fix is
`Instant.now().getEpochSecond()`. Worth knowing if the examiner reads the code closely.

### 5.2 Verification: the three-valued decision

```java
kubectl get deployment <name> -n orbit-demo -o json
  ├── parse failure / kubectl failure        → INCONCLUSIVE  (kubernetesHealth UNKNOWN)
  ├── observedGeneration != generation       → INCONCLUSIVE  (ROLLOUT_NOT_OBSERVED)
  ├── availableReplicas >= expected
  │     && updatedReplicas >= expected
  │        ├── all pods Ready == True        → SUCCESS      (HEALTHY / AVAILABLE)
  │        └── any pod not Ready             → INCONCLUSIVE  (PODS_NOT_READY)
  ├── availableReplicas >= 1                 → INCONCLUSIVE  (PARTIALLY_AVAILABLE)
  └── availableReplicas == 0                 → FAILED       (UNAVAILABLE)
```

`expected = max(1, status.replicas)`.

**Why `observedGeneration` is the sharpest check in the file.** After a `rollout restart`, the
Deployment's `metadata.generation` increments immediately, but `status.observedGeneration` only
catches up once the controller has processed the new template. Comparing them is the difference
between "the API accepted my patch" and "the controller is acting on it". Without that check, a
verification issued milliseconds after the patch could read the *previous* ReplicaSet as fully
available and declare a false SUCCESS.

**Why INCONCLUSIVE is the default failure mode:** "we cannot tell" is a truthful answer, and it fails
closed. A two-valued system would be forced to guess.

### 5.3 The check fields the UI renders

```json
{
  "verificationId": "verify-3f9a1c2b",
  "status": "SUCCESS",
  "checks": {
    "kubernetesHealth": "HEALTHY",
    "deploymentState": "AVAILABLE",
    "applicationHealth": "HEALTHY",
    "relevantMetrics": "STABLE"
  }
}
```

| Field | Values |
|---|---|
| `kubernetesHealth` | `HEALTHY`, `DEGRADED`, `CRITICAL`, `PROGRESSING`, `UNKNOWN` |
| `deploymentState` | `AVAILABLE`, `PARTIALLY_AVAILABLE`, `UNAVAILABLE`, `PODS_NOT_READY`, `ROLLOUT_NOT_OBSERVED`, `DEGRADED`, `UNKNOWN` |
| `applicationHealth` | `HEALTHY`, `FAILING`, `UNKNOWN` |
| `relevantMetrics` | `STABLE`, `ELEVATED`, `CRITICAL`, `STALE`, `UNAVAILABLE` |

The `SIMULATE_FAILED` and `SIMULATE_INCONCLUSIVE` modes write these same fields with fixed values, so
the UI can be demonstrated without breaking a real workload. That is a demo affordance, and it is
clearly labelled as such in the source.

**Honest limitation:** `relevantMetrics` is *derived from the object-state branch*, not from an actual
Prometheus query at verification time. The metric queries happen during **evidence collection**. So
the four check names describe four dimensions, but only three of them are backed by fresh reads at
verification. If asked "does verification query Prometheus?", the correct answer is: *no, it reads
live Kubernetes state and pod readiness; metrics are collected for evidence and rendered by
Grafana.*

---

## 6. Grafana

### 6.1 Provisioning as code

```
infrastructure/grafana/provisioning/
  datasources/prometheus.yml     → datasource named "Prometheus" → http://prometheus:9090
  dashboards/dashboards.yml      → provider "ORBIT", path /var/lib/grafana/dashboards
infrastructure/k8s/grafana-dashboard.json   → the dashboard itself
```

```yaml
# datasources/prometheus.yml
datasources:
  - name: Prometheus          # ← must stay exactly this; panels reference it by name
    type: prometheus
    access: proxy
    url: http://prometheus:9090
    isDefault: true
    editable: false
    jsonData: { timeInterval: 5s }
```

```yaml
# dashboards/dashboards.yml
providers:
  - name: ORBIT
    orgId: 1
    folder: ORBIT
    type: file
    disableDeletion: false
    updateIntervalSeconds: 10
    allowUiUpdates: true
    options:
      path: /var/lib/grafana/dashboards
      foldersFromFilesStructure: false
```

| Field | Effect |
|---|---|
| `access: proxy` | Grafana's server queries Prometheus; the browser never needs to reach `:9090` |
| `isDefault: true` | New panels pick it automatically |
| `editable: false` | The datasource cannot be quietly repointed in the UI |
| `type: file` + `path` | Grafana scans the directory; a mounted JSON becomes a dashboard |
| `updateIntervalSeconds: 10` | A changed file appears within 10 s — no restart |
| `allowUiUpdates: true` | UI edits are allowed (a demo convenience; `false` would make git the only source) |

**The one-file-two-deployments trick:** `docker-compose.yml` mounts
`infrastructure/k8s/grafana-dashboard.json`, and the cluster applies the same file. One dashboard
artefact, two environments, no drift.

### 6.2 The dashboard

Title: **"ORBIT Microservice Reliability & Failure Telemetry"**.

| Panel | Type | Query | Reads as |
|---|---|---|---|
| Resident Memory Usage vs. OOM Limit (128Mi) | timeseries | `process_resident_memory_bytes{service=~"orders-service\|payments-service\|inventory-service"}` | The `oom` fault climbing toward 128Mi |
| HTTP 5xx Error Rate (CrashLoopBackOff Indicator) | timeseries | `rate(http_request_errors_total[1m])` | Errors per second during `crash` |
| Service Health Status (/health Probe) | stat | `service_health_status` | `1` green HEALTHY / `0` red DEGRADED |
| Cumulative Failure Events (Crash/OOM/Timeout) | timeseries | `http_request_errors_total` | Monotonic total |

**Value mapping on the stat panel:** `0 → red "DEGRADED"`, `1 → green "HEALTHY"`. That mapping is what
makes the panel readable at a glance during a live demo.

**The viva move:** start the `oom` fault from the UI, watch the memory panel climb, watch the pod
restart and `service_health_status` drop to 0, then let ORBIT diagnose, approve, execute and verify —
and point at the same graph recovering. One screen tells the whole loop.

### 6.3 Grafana vs the ORBIT UI — the division of labour

| Question | Answered by |
|---|---|
| "Is the service up right now?" | ORBIT UI (incident state, verification) |
| "What did the numbers do over the last 10 minutes?" | Grafana |
| "Who approved this and what did they say?" | ORBIT UI + audit log |
| "Did the error rate actually fall after the restart?" | Grafana |

Neither replaces the other: Grafana has no notion of approval, and the ORBIT UI should not become a
time-series database client.

---

## 7. Access and operations

```powershell
# Prometheus
start http://localhost:9090
#   /targets        → scrape health per target
#   /graph          → ad-hoc PromQL
#   /api/v1/query?query=up

# Grafana
start http://localhost:3000
#   admin / orbit   (GF_SECURITY_ADMIN_USER / GF_SECURITY_ADMIN_PASSWORD)

# Scrape a service by hand
curl http://localhost:8000/metrics

# Is the target up?
curl "http://localhost:9090/api/v1/query?query=up"

# Prometheus inside the cluster
kubectl -n orbit-demo port-forward svc/prometheus 9090:9090
```

**Health checks worth running before a demo:**

```powershell
docker compose ps                      # prometheus + grafana "Up"
curl http://localhost:9090/-/healthy   # Prometheus itself
curl http://localhost:3000/api/health  # Grafana ("database": "ok")
```

If Grafana shows "No data", the first question is always: *is Prometheus scraping, or is the
dashboard broken?* Check `:9090/targets` first — it isolates the layer in one screen.

---

## 8. Failure catalogue (observability-specific)

| Symptom | Cause | Diagnosis | Fix |
|---|---|---|---|
| Target `DOWN` in `/targets` | service not running on that port | `curl host:port/metrics` | start the service, or fix the port |
| `connection refused` to `host.docker.internal:800x` on Linux | `host.docker.internal` not mapped | `docker compose exec prometheus getent hosts host.docker.internal` | add `extra_hosts: ["host.docker.internal:host-gateway"]` |
| Panels show "No data" | datasource unreachable or wrong name | Grafana → Connections → test | datasource must be named exactly `Prometheus` |
| Dashboard missing from the list | provisioning path wrong / file not mounted | `docker compose exec grafana ls /var/lib/grafana/dashboards` | mount the JSON at that path |
| Dashboard present but empty | metric name/label mismatch | compare `/metrics` output to the query | align `service="<deployment>"` |
| Memory panel flat at ~32 MB during `oom` | fault not applied / wrong service | `curl :800x/api/info` shows `fail_mode` | POST `/admin/fault {"mode":"oom"}` |
| Error rate stays 0 during `crash` | no traffic hitting the service | Grafana shows no requests | generate load (`scripts/load_test.py`) |
| Grafana login fails | env vars changed, existing volume keeps old admin | `docker compose logs grafana` | `down -v` (destroys dashboards' state, not the JSON) |
| `prometheus.io/scrape` ignored in cluster | annotation missing after a template edit | `kubectl get pod -o jsonpath='{.metadata.annotations}'` | restore the three annotations |
| Series disappear after a restart | pod IP changed and discovery has not re-scraped | `/targets` shows new IP | expected — pod discovery handles it within one interval |
| Evidence bundle has no `metrics` | Prometheus unreachable from the backend container | `evidence.evidenceWarnings` contains "Prometheus unavailable" | set `PROMETHEUS_URL`, or start Prometheus |
| Dashboard timestamps off by hours | browser vs server timezone | Grafana time picker | use UTC in the picker; Grafana defaults to browser time |

---

## 9. Ten questions with answers

1. **Why Prometheus and not a database table of metrics?** Metrics are high-volume time series;
   Prometheus is built for exactly that, and PostgreSQL is contractually reserved for decisions.
2. **Pull or push?** Pull. The observer chooses targets, and a failed scrape is itself a signal.
3. **Why 5 s?** Fast enough that a demo shows the fault and the recovery; slow enough not to bloat the
   TSDB.
4. **Why pod-discovery in the cluster?** Pod IPs change on restart, and ORBIT restarts pods.
5. **What is `service_health_status`?** A 0/1 gauge derived from the fault-mode flag, for at-a-glance
   dashboards; the real probe result is the `/health` HTTP status.
6. **Does verification query Prometheus?** No. Verification reads live Deployment and Pod state via
   `kubectl`; Prometheus metrics are *evidence* and *dashboard* material.
7. **Why three-valued verification?** Because "cannot tell" is a real outcome, and it fails closed.
8. **What does `observedGeneration` protect against?** Declaring success from a ReplicaSet the
   controller has not yet reconciled.
9. **Why is the dashboard a JSON file in git?** So it is reviewable, diffable, and identical in
   Compose and Kubernetes.
10. **What would you add next?** A latency histogram (true p95), alerting rules for
    `service_health_status == 0`, and `up == 0` alerting on the scrape targets.
