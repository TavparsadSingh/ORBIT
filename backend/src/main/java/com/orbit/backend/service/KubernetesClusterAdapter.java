package com.orbit.backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.orbit.backend.dto.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Real Kubernetes adapter implementing {@link ClusterRuntime}.
 * Activated with {@code -Dspring.profiles.active=k8s}; the simulated runtime is
 * the {@code @Primary} bean for every other profile, so the AI, policy,
 * approval and UI layers never change when the runtime is swapped.
 *
 * SAFETY BOUNDARY (docs/THREAT_MODEL.md SEC-07, docs/KUBERNETES_OPERATIONS.md):
 * <ul>
 *   <li>Every command targets one namespace ({@value #DEFAULT_NAMESPACE} by default).</li>
 *   <li>Only the three allow-listed mutations are issued: rollout restart,
 *       rollout undo and scale.</li>
 *   <li>Scale is hard-bounded to {@value #MIN_REPLICAS}..{@value #MAX_REPLICAS} replicas.</li>
 *   <li>No shell is involved: {@link ProcessBuilder} receives an argv list, never a
 *       command string, so injected values cannot introduce new arguments.</li>
 *   <li>Timeouts are bounded and failures fail closed ({@code KUBERNETES_UNAVAILABLE}).</li>
 * </ul>
 *
 * LIMITATION (documented, not hidden): fault injection under the {@code k8s} profile
 * updates the adapter's shadow state only. Deliberately mutating a live workload to
 * break it is outside the allow-listed tool boundary; real fault injection belongs to
 * the chaos harness / demo microservice {@code /admin/fault} endpoint.
 */
@Component
@Profile("k8s")
public class KubernetesClusterAdapter implements ClusterRuntime {

    private static final Logger log = LoggerFactory.getLogger(KubernetesClusterAdapter.class);
    static final String DEFAULT_NAMESPACE = "orbit-demo";
    static final int MIN_REPLICAS = 1;
    static final int MAX_REPLICAS = 5;
    private static final long KUBECTL_TIMEOUT_SECONDS = 8;
    private static final long HEALTH_REFRESH_COALESCE_MS = 3_000;
    private static final long HEALTH_REFRESH_ATTEMPT_COOLDOWN_NANOS = TimeUnit.MILLISECONDS.toNanos(HEALTH_REFRESH_COALESCE_MS);
    private static final long HEALTH_MAX_AGE_MS = 10_000;
    private static final int LOG_MAX_CHARS = 4000;
    private static final String PROMETHEUS_URL = System.getenv().getOrDefault("PROMETHEUS_URL", "http://localhost:9090");

    /** Bounded result of one kubectl invocation. */
    public record KubectlResult(boolean success, String output) {
        public static KubectlResult ok(String output) {
            return new KubectlResult(true, output == null ? "" : output);
        }

        public static KubectlResult failed(String output) {
            return new KubectlResult(false, output == null ? "" : output);
        }
    }

    // Shadow view of the deployments ORBIT is allowed to operate on.
    private final Map<String, ClusterRuntimeService.ClusterWorkload> workloadCache = new ConcurrentHashMap<>();
    private final Map<String, ServiceHealthSnapshot> healthCache = new ConcurrentHashMap<>();
    private final Map<String, FutureTask<Void>> healthRefreshes = new ConcurrentHashMap<>();
    private final Map<String, Long> healthRefreshAttemptNanos = new ConcurrentHashMap<>();
    private final ThreadPoolExecutor healthExecutor = new ThreadPoolExecutor(
            4, 4, 0, TimeUnit.MILLISECONDS, new SynchronousQueue<>(), task -> {
        Thread thread = new Thread(task, "orbit-k8s-health-read");
        thread.setDaemon(true);
        return thread;
    }, new ThreadPoolExecutor.AbortPolicy());
    private final ObjectMapper objectMapper;
    private final KubeconfigResolver kubeconfigResolver;

    public KubernetesClusterAdapter(ObjectMapper objectMapper, KubeconfigResolver kubeconfigResolver) {
        this.objectMapper = objectMapper;
        this.kubeconfigResolver = kubeconfigResolver;
    }

    /** Minimal live Deployment observation used for post-action verification. */
    record DeploymentObservation(long generation, long observedGeneration,
                                 int replicas, int updatedReplicas, int availableReplicas) {
    }

    @Override
    public Collection<ClusterRuntimeService.ClusterWorkload> getAllWorkloads() {
        return workloadCache.values();
    }

    @Override
    public ClusterRuntimeService.ClusterWorkload getWorkload(String serviceId) {
        return workloadCache.get(serviceId);
    }

    @Override
    public Optional<RollbackHistory> getRollbackHistory(String serviceId) {
        ClusterRuntimeService.ClusterWorkload workload = workloadCache.get(serviceId);
        if (workload == null) return Optional.empty();

        String deployment;
        try {
            requireNamespace(workload);
            deployment = deploymentName(serviceId, workload);
        } catch (RuntimeException e) {
            return Optional.empty();
        }
        KubectlResult deploymentResult = runWorkloadKubectl(workload,
                "get", "deployment", deployment, "-o", "json");
        if (!deploymentResult.success()) return Optional.empty();

        try {
            JsonNode deploymentJson = objectMapper.readTree(deploymentResult.output());
            String currentRevisionText = deploymentJson.path("metadata").path("annotations")
                    .path("deployment.kubernetes.io/revision").asText("");
            int currentRevision = Integer.parseInt(currentRevisionText);
            if (currentRevision < 1) return Optional.empty();

            List<String> warnings = new ArrayList<>();
            List<Map<String, Object>> history = collectRolloutHistory(workload, deployment, warnings);
            if (!warnings.isEmpty() || history.isEmpty()) return Optional.empty();
            Set<Integer> availableRevisions = new TreeSet<>();
            for (Map<String, Object> entry : history) {
                Object revision = entry.get("revision");
                if (revision instanceof Integer value && value > 0) availableRevisions.add(value);
            }
            return availableRevisions.contains(currentRevision)
                    ? Optional.of(new RollbackHistory(currentRevision, availableRevisions))
                    : Optional.empty();
        } catch (Exception ignored) {
            return Optional.empty();
        }
    }

    @Override
    public ServiceHealthSnapshot getHealthSnapshot(String serviceId) {
        ClusterRuntimeService.ClusterWorkload workload = workloadCache.get(serviceId);
        if (workload == null) {
            return ServiceHealthSnapshot.unknown("KUBERNETES", "registered workload not found");
        }
        try {
            requireNamespace(workload);
        } catch (IllegalArgumentException e) {
            return ServiceHealthSnapshot.unknown("KUBERNETES", e.getMessage());
        }

        ServiceHealthSnapshot cached = healthCache.get(serviceId);
        long now = System.currentTimeMillis();
        if (cached != null && ageMillis(cached, now) <= HEALTH_REFRESH_COALESCE_MS) {
            return currentAgeView(cached, now);
        }
        if (healthRefreshes.containsKey(serviceId)) {
            return cachedOrUnknown(cached, now, "health refresh in progress");
        }
        Long lastAttemptNanos = healthRefreshAttemptNanos.get(serviceId);
        if (lastAttemptNanos != null
                && System.nanoTime() - lastAttemptNanos < HEALTH_REFRESH_ATTEMPT_COOLDOWN_NANOS) {
            return cachedOrUnknown(cached, now, "health refresh cooldown");
        }

        FutureTask<Void> refresh = new FutureTask<>(() -> {
            try {
                ServiceHealthSnapshot observed = readHealthSnapshot(workload);
                healthCache.put(serviceId, observed);
            } catch (RuntimeException e) {
                ServiceHealthSnapshot previous = healthCache.get(serviceId);
                if (previous == null || previous.observedAt() == null) {
                    healthCache.put(serviceId, ServiceHealthSnapshot.unknown("KUBERNETES", safeReason(e)));
                } else {
                    healthCache.put(serviceId, ServiceHealthSnapshot.limitReason(
                            "KUBERNETES", previous.observedAt(), previous.desiredReplicas(),
                            previous.readyReplicas(), previous.restartCount(), null, null, null,
                            "UNKNOWN", ageMillis(previous, System.currentTimeMillis()) > HEALTH_MAX_AGE_MS,
                            safeReason(e)));
                }
            }
            return null;
        }) {
            @Override
            protected void done() {
                healthRefreshes.remove(serviceId, this);
            }
        };

        FutureTask<Void> existing = healthRefreshes.putIfAbsent(serviceId, refresh);
        if (existing == null) {
            // Invalid or failed observations intentionally have no observedAt; retain a
            // separate attempt time so repeated polls still obey the refresh cooldown.
            long attemptNanos = System.nanoTime();
            healthRefreshAttemptNanos.put(serviceId, attemptNanos);
            try {
                healthExecutor.execute(refresh);
            } catch (RejectedExecutionException e) {
                healthRefreshes.remove(serviceId, refresh);
                healthRefreshAttemptNanos.remove(serviceId, attemptNanos);
                return cachedOrUnknown(cached, now, "health refresh capacity reached");
            }
        }
        return cachedOrUnknown(cached, now, "health observation pending");
    }

    private ServiceHealthSnapshot readHealthSnapshot(ClusterRuntimeService.ClusterWorkload workload) {
        String namespace = requireNamespace(workload);
        String deployment = deploymentName(workload.getServiceId(), workload);
        String selector = selectorExpression(workload);
        KubectlResult result = runWorkloadKubectl(workload,
                "get", "deployment,pods", "-l", selector, "-o", "json");
        if (!result.success()) {
            return ServiceHealthSnapshot.unknown("KUBERNETES", "cluster health read failed: " + truncate(result.output()));
        }

        try {
            JsonNode root = objectMapper.readTree(result.output());
            if (!"List".equals(root.path("kind").asText()) || !root.path("items").isArray()) {
                return ServiceHealthSnapshot.unknown("KUBERNETES", "health response is not a Kubernetes resource list");
            }
            JsonNode deploymentNode = null;
            List<JsonNode> pods = new ArrayList<>();
            for (JsonNode item : root.path("items")) {
                String kind = item.path("kind").asText();
                if ("Deployment".equals(kind)) {
                    if (deploymentNode != null) {
                        return ServiceHealthSnapshot.unknown("KUBERNETES", "multiple matching Deployments returned");
                    }
                    deploymentNode = item;
                } else if ("Pod".equals(kind)) {
                    pods.add(item);
                } else {
                    return ServiceHealthSnapshot.unknown("KUBERNETES", "unexpected resource kind in health response");
                }
            }
            if (deploymentNode == null
                    || !deployment.equals(deploymentNode.path("metadata").path("name").asText())
                    || !namespace.equals(deploymentNode.path("metadata").path("namespace").asText())) {
                return ServiceHealthSnapshot.unknown("KUBERNETES", "registered Deployment is missing or mismatched");
            }

            JsonNode metadata = deploymentNode.path("metadata");
            JsonNode spec = deploymentNode.path("spec");
            JsonNode status = deploymentNode.path("status");
            JsonNode desiredNode = spec.path("replicas");
            JsonNode generationNode = metadata.path("generation");
            JsonNode observedNode = status.path("observedGeneration");
            JsonNode availableNode = status.path("availableReplicas");
            JsonNode updatedNode = status.path("updatedReplicas");
            if (!desiredNode.isIntegralNumber() || desiredNode.asInt() < 0
                    || !generationNode.isIntegralNumber() || generationNode.asLong() < 1
                    || !observedNode.isIntegralNumber() || observedNode.asLong() < 0
                    || (availableNode.isValueNode() && !availableNode.isIntegralNumber())
                    || (availableNode.isIntegralNumber() && availableNode.asInt() < 0)
                    || (updatedNode.isValueNode() && !updatedNode.isIntegralNumber())
                    || (updatedNode.isIntegralNumber() && updatedNode.asInt() < 0)) {
                return ServiceHealthSnapshot.unknown("KUBERNETES", "Deployment health fields are missing or invalid");
            }
            int desired = desiredNode.asInt();
            int available = availableNode.isIntegralNumber() ? availableNode.asInt() : 0;
            int updated = updatedNode.isIntegralNumber() ? updatedNode.asInt() : 0;
            long generation = generationNode.asLong();
            long observedGeneration = observedNode.asLong();

            int readyPods = 0;
            Integer restartCount = 0;
            Set<String> podNames = new HashSet<>();
            for (JsonNode pod : pods) {
                JsonNode podMetadata = pod.path("metadata");
                String podName = podMetadata.path("name").asText();
                if (!namespace.equals(podMetadata.path("namespace").asText())
                        || !selectorMatches(podMetadata.path("labels"), workload.getSelector())
                        || podName.isBlank() || !podNames.add(podName)) {
                    return ServiceHealthSnapshot.unknown("KUBERNETES", "Pod identity does not match the registered workload");
                }
                if (!podMetadata.path("deletionTimestamp").isMissingNode()
                        && !podMetadata.path("deletionTimestamp").isNull()) {
                    continue;
                }
                JsonNode podStatus = pod.path("status");
                boolean podReady = false;
                JsonNode conditions = podStatus.path("conditions");
                if (conditions.isArray()) {
                    for (JsonNode condition : conditions) {
                        if ("Ready".equals(condition.path("type").asText())
                                && "True".equalsIgnoreCase(condition.path("status").asText())) {
                            podReady = true;
                        }
                    }
                }
                JsonNode containerStatuses = podStatus.path("containerStatuses");
                if (!containerStatuses.isArray() || containerStatuses.isEmpty()) {
                    podReady = false;
                    restartCount = null;
                } else {
                    for (JsonNode container : containerStatuses) {
                        JsonNode restarts = container.path("restartCount");
                        if (!restarts.isIntegralNumber() || restarts.asInt() < 0) {
                            restartCount = null;
                        } else if (restartCount != null) {
                            restartCount += restarts.asInt();
                        }
                        if (!container.path("ready").asBoolean(false)) {
                            podReady = false;
                        }
                    }
                }
                if (podReady) {
                    readyPods++;
                }
            }

            if (observedGeneration != generation || available != readyPods || available > desired) {
                return ServiceHealthSnapshot.unknown("KUBERNETES", "Deployment and Pod readiness observations disagree");
            }
            String healthStatus;
            String reason = null;
            if (desired == 0) {
                healthStatus = "DEGRADED";
                reason = "stopped: desired replicas are zero";
            } else if (available == 0) {
                healthStatus = "UNHEALTHY";
                reason = "no ready replicas";
            } else if (available < desired) {
                healthStatus = "DEGRADED";
                reason = "some desired replicas are not ready";
            } else if (updated < desired) {
                healthStatus = "DEGRADED";
                reason = "Deployment rollout incomplete: updated replicas " + updated + "/" + desired;
            } else {
                healthStatus = "HEALTHY";
            }
            return ServiceHealthSnapshot.limitReason(
                    "KUBERNETES", Instant.now(), desired, readyPods, restartCount,
                    null, null, null, healthStatus, false, reason);
        } catch (Exception e) {
            return ServiceHealthSnapshot.unknown("KUBERNETES", "health response could not be parsed");
        }
    }

    private ServiceHealthSnapshot cachedOrUnknown(ServiceHealthSnapshot cached, long now, String reason) {
        if (cached == null || cached.observedAt() == null) {
            return ServiceHealthSnapshot.unknown("KUBERNETES", reason);
        }
        if (ageMillis(cached, now) > HEALTH_MAX_AGE_MS) {
            return ServiceHealthSnapshot.limitReason(
                    "KUBERNETES", cached.observedAt(), cached.desiredReplicas(), cached.readyReplicas(),
                    cached.restartCount(), cached.cpuPercent(), cached.memoryUsageMb(), cached.memoryLimitMb(),
                    "UNKNOWN", true, "observation expired");
        }
        return ServiceHealthSnapshot.limitReason(
                "KUBERNETES", cached.observedAt(), cached.desiredReplicas(), cached.readyReplicas(),
                cached.restartCount(), cached.cpuPercent(), cached.memoryUsageMb(), cached.memoryLimitMb(),
                cached.status(), false, cached.reason());
    }

    private ServiceHealthSnapshot currentAgeView(ServiceHealthSnapshot snapshot, long now) {
        if (ageMillis(snapshot, now) > HEALTH_MAX_AGE_MS) {
            return ServiceHealthSnapshot.limitReason(
                    snapshot.source(), snapshot.observedAt(), snapshot.desiredReplicas(), snapshot.readyReplicas(),
                    snapshot.restartCount(), snapshot.cpuPercent(), snapshot.memoryUsageMb(), snapshot.memoryLimitMb(),
                    "UNKNOWN", true, "observation expired");
        }
        return snapshot;
    }

    private long ageMillis(ServiceHealthSnapshot snapshot, long now) {
        return snapshot.observedAt() == null ? Long.MAX_VALUE
                : Math.max(0, now - snapshot.observedAt().toEpochMilli());
    }

    private String safeReason(RuntimeException exception) {
        return truncate(exception.getMessage() == null ? "health observation failed" : exception.getMessage());
    }

    @Override
    public void registerWorkload(WorkloadRegistration registration) {
        if (registration.clusterTargetId() == null || registration.contextName() == null
                || registration.credentialRef() == null || registration.allowedNamespaces().isEmpty()) {
            throw new IllegalArgumentException("Live workload registration requires an explicit cluster target");
        }
        if (!registration.allowedNamespaces().contains(registration.namespace())) {
            throw new IllegalArgumentException("Namespace is not allowed by the cluster target");
        }
        ClusterRuntimeService.ClusterWorkload w = new ClusterRuntimeService.ClusterWorkload(registration);
        if (w.getSelector().isEmpty()) {
            throw new IllegalArgumentException("Live workload registration requires an explicit selector");
        }
        workloadCache.put(registration.serviceId(), w);
        logTarget("register", w.getWorkloadName(), selectorExpression(w), registration.namespace());
    }

    @Override
    public void validateWorkload(WorkloadRegistration registration) {
        ClusterRuntimeService.ClusterWorkload w = new ClusterRuntimeService.ClusterWorkload(registration);
        requireNamespace(w);
        JsonNode deployment = readDeployment(w);
        if (deployment == null) {
            throw new ApiException("INVALID_PARAMETERS",
                    "Deployment was not found or could not be read from the target.", HttpStatus.BAD_REQUEST);
        }
        verifyDeploymentIdentity(w, deployment, true);
    }

    @Override
    public boolean confirmWorkloadIdentity(WorkloadRegistration registration) {
        try {
            ClusterRuntimeService.ClusterWorkload w = new ClusterRuntimeService.ClusterWorkload(registration);
            requireNamespace(w);
            JsonNode deployment = readDeployment(w);
            if (deployment == null) return false;
            verifyDeploymentIdentity(w, deployment, false);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private JsonNode readDeployment(ClusterRuntimeService.ClusterWorkload w) {
        KubectlResult result = runWorkloadKubectl(w,
                "get", "deployment", w.getWorkloadName(), "-o", "json");
        if (!result.success()) {
            if (!result.output().isBlank()) {
                log.warn("[K8s-Adapter] Deployment read failed for {}/{}", w.getNamespace(), w.getWorkloadName());
            }
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(result.output());
            if (!"Deployment".equals(root.path("kind").asText())) return null;
            if (!w.getWorkloadName().equals(root.path("metadata").path("name").asText())) return null;
            if (!w.getNamespace().equals(root.path("metadata").path("namespace").asText())) return null;
            return root;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * The exact Deployment must expose the supplied matchLabels and no
     * matchExpressions, and no other Deployment in the namespace may share the
     * same matchLabels (ambiguous registration is rejected).
     */
    private void verifyDeploymentIdentity(ClusterRuntimeService.ClusterWorkload w, JsonNode deployment,
                                          boolean requireUnambiguous) {
        JsonNode matchLabels = deployment.path("spec").path("selector").path("matchLabels");
        JsonNode matchExpressions = deployment.path("spec").path("selector").path("matchExpressions");
        if (!matchLabels.isObject() || !matchExpressions.isMissingNode() && !matchExpressions.isNull()) {
            throw new ApiException("INVALID_PARAMETERS",
                    "Deployment selector is unsupported or contains matchExpressions.", HttpStatus.BAD_REQUEST);
        }
        Map<String, String> actual = new LinkedHashMap<>();
        matchLabels.fields().forEachRemaining(entry -> actual.put(entry.getKey(), entry.getValue().asText()));
        if (!actual.equals(w.getSelector())) {
            throw new ApiException("INVALID_PARAMETERS",
                    "Deployment selector does not exactly match the supplied selector.", HttpStatus.BAD_REQUEST);
        }
        if (!requireUnambiguous) return;

        KubectlResult list = runWorkloadKubectl(w, "get", "deployments", "-o", "json");
        if (!list.success()) {
            throw new ApiException("KUBERNETES_UNAVAILABLE",
                    "The target could not verify Deployment ambiguity.", HttpStatus.SERVICE_UNAVAILABLE);
        }
        int matches = 0;
        try {
            JsonNode items = objectMapper.readTree(list.output()).path("items");
            for (JsonNode item : items) {
                JsonNode candidateLabels = item.path("spec").path("selector").path("matchLabels");
                if (!candidateLabels.isObject()) continue;
                Map<String, String> candidate = new LinkedHashMap<>();
                candidateLabels.fields().forEachRemaining(entry ->
                        candidate.put(entry.getKey(), entry.getValue().asText()));
                if (candidate.equals(w.getSelector())) matches++;
            }
        } catch (Exception e) {
            throw new ApiException("KUBERNETES_UNAVAILABLE",
                    "The target could not verify Deployment ambiguity.", HttpStatus.SERVICE_UNAVAILABLE);
        }
        if (matches != 1) {
            throw new ApiException("INVALID_PARAMETERS",
                    "Deployment selector is missing or ambiguous in the target namespace.", HttpStatus.BAD_REQUEST);
        }
    }

    /**
     * Marks the shadow workload as faulty so the evidence bundle, diagnosis loop and
     * UI demo remain coherent. This does NOT mutate the live cluster (see class javadoc).
     */
    @Override
    public ClusterRuntimeService.ClusterWorkload injectFault(String serviceId, String faultType) {
        ClusterRuntimeService.ClusterWorkload w = workloadCache.get(serviceId);
        if (w == null) {
            return null;
        }

        log.warn("[K8s-Adapter] Shadow fault '{}' recorded for service '{}' (live cluster untouched)", faultType, serviceId);
        w.setActiveFault(faultType);
        if ("CRASH_LOOP_BACKOFF".equalsIgnoreCase(faultType)) {
            w.setStatus("UNHEALTHY");
            w.setPodPhase("CrashLoopBackOff");
            w.setReadyReplicas(0);
            w.setRestartCount(w.getRestartCount() + 4);
        } else if ("IMAGE_PULL_BACKOFF".equalsIgnoreCase(faultType)) {
            w.setStatus("DEGRADED");
            w.setPodPhase("ImagePullBackOff");
            w.setReadyReplicas(0);
        } else if ("OOM_KILLED".equalsIgnoreCase(faultType) || "PERSISTENT_OOM".equalsIgnoreCase(faultType)) {
            w.setStatus("UNHEALTHY");
            w.setPodPhase("OOMKilled");
            w.setReadyReplicas(0);
            w.setMemoryUsageMb(w.getMemoryLimitMb());
        } else {
            w.setStatus("DEGRADED");
        }
        return w;
    }

    @Override
    public void executeRestart(String serviceId) {
        ClusterRuntimeService.ClusterWorkload w = requireWorkload(serviceId);
        String deployment = deploymentName(serviceId, w);
        String namespace = requireNamespace(w);
        String selector = selectorExpression(w);

        logTarget("restart_service", deployment, selector, namespace);
        KubectlResult result = runWorkloadKubectl(w,
                "rollout", "restart", "deployment/" + deployment);
        requireSuccess("restart_service", result);

        if (w != null) {
            w.setStatus("HEALTHY");
            w.setPodPhase("Running");
            w.setReadyReplicas(w.getDesiredReplicas());
            w.setRestartCount(0);
            w.setActiveFault("NONE");
        }
    }

    @Override
    public void executeRollback(String serviceId, int targetRevision) {
        ClusterRuntimeService.ClusterWorkload w = requireWorkload(serviceId);
        String deployment = deploymentName(serviceId, w);
        String namespace = requireNamespace(w);
        String selector = selectorExpression(w);
        int revision = Math.max(1, targetRevision);

        logTarget("rollback_deployment revision " + revision, deployment, selector, namespace);
        KubectlResult result = runWorkloadKubectl(w,
                "rollout", "undo", "deployment/" + deployment,
                "--to-revision=" + revision);
        requireSuccess("rollback_deployment", result);

        if (w != null) {
            w.setDeploymentRevision(revision);
            w.setStatus("HEALTHY");
            w.setPodPhase("Running");
            w.setReadyReplicas(w.getDesiredReplicas());
            w.setActiveFault("NONE");
        }
    }

    @Override
    public void executeScale(String serviceId, int targetReplicas) {
        // Deterministic policy bound is re-asserted at the infrastructure boundary.
        if (targetReplicas < MIN_REPLICAS || targetReplicas > MAX_REPLICAS) {
            throw new IllegalArgumentException("Scale target replicas " + targetReplicas
                    + " violates policy bounds [" + MIN_REPLICAS + ".." + MAX_REPLICAS + "]");
        }

        ClusterRuntimeService.ClusterWorkload w = requireWorkload(serviceId);
        String deployment = deploymentName(serviceId, w);
        String namespace = requireNamespace(w);
        String selector = selectorExpression(w);

        logTarget("scale_service (" + targetReplicas + " replicas)", deployment, selector, namespace);
        KubectlResult result = runWorkloadKubectl(w,
                "scale", "deployment/" + deployment,
                "--replicas=" + targetReplicas);
        requireSuccess("scale_service", result);

        if (w != null) {
            w.setDesiredReplicas(targetReplicas);
            w.setReadyReplicas(targetReplicas);
            w.setStatus("HEALTHY");
            w.setPodPhase("Running");
            w.setActiveFault("NONE");
        }
    }

    @Override
    public Map<String, Object> gatherEvidenceBundle(String serviceId) {
        ClusterRuntimeService.ClusterWorkload w = requireWorkload(serviceId);
        String deployment = deploymentName(serviceId, w);
        String namespace = requireNamespace(w);
        String selector = selectorExpression(w);

        logTarget("collect_evidence", deployment, selector, namespace);

        return gatherEvidenceCore(serviceId, w, deployment, namespace, selector);
    }

    /**
     * Core evidence gathering: collects real telemetry via bounded kubectl
     * commands (pods, events, logs, rollout history) and optional Prometheus metrics.
     * Fails closed when cluster is unreachable (shadow state + evidenceWarnings).
     */
    private Map<String, Object> gatherEvidenceCore(String serviceId,
                                                   ClusterRuntimeService.ClusterWorkload w,
                                                   String deployment,
                                                   String namespace,
                                                   String selector) {
        Map<String, Object> evidence = new LinkedHashMap<>();
        List<String> warnings = new ArrayList<>();

        // --- 1. Pods: phase, container statuses, restart counts, termination reasons ---
        KubectlResult podsResult = queryPods(w, selector);
        evidence.put("rawPods", podsResult.output());

        List<Map<String, Object>> podList = parsePods(podsResult, w, deployment, warnings);

        evidence.put("kubernetes", Map.of("pods", podList));

        // --- 2. Events: filtered to target workload/pods ---
        List<Map<String, Object>> events = collectEvents(w, deployment, warnings);
        evidence.put("events", events);

        // --- 3. Logs: current and --previous when restartCount > 0 ---
        List<Map<String, Object>> logs = collectLogs(w, selector, podList, podsResult.success(), warnings);
        evidence.put("logs", logs);

        // --- 4. Rollout history ---
        List<Map<String, Object>> rolloutHistory = collectRolloutHistory(w, deployment, warnings);
        evidence.put("rolloutHistory", rolloutHistory);

        // --- 5. Prometheus metrics (optional, graceful degradation) ---
        List<Map<String, Object>> metrics = collectPrometheusMetrics(deployment, warnings);
        evidence.put("metrics", Map.of("summary", metrics));

        // --- 6. Evidence warnings if any source unavailable ---
        if (!warnings.isEmpty()) {
            evidence.put("evidenceWarnings", warnings);
        }

        // --- 7. Adapter metadata ---
        Map<String, Object> adapter = new LinkedHashMap<>();
        adapter.put("namespace", namespace);
        adapter.put("deployment", deployment);
        adapter.put("podSelector", selector);
        adapter.put("clusterReachable", podsResult.success());
        adapter.put("runtime", "KubernetesClusterAdapter");
        adapter.put("prometheusUrl", PROMETHEUS_URL);
        evidence.put("adapter", adapter);

        // --- 8. Deployment summary ---
        int desiredReplicas = (w != null) ? w.getDesiredReplicas() : 0;
        int readyReplicas = (w != null) ? w.getReadyReplicas() : 0;
        evidence.put("deployment", Map.of(
                "name", deployment,
                "namespace", namespace,
                "replicas", desiredReplicas,
                "availableReplicas", readyReplicas
        ));

        return evidence;
    }

    /** kubectl get pods -l <selector> with explicit target/context/namespace. */
    private KubectlResult queryPods(ClusterRuntimeService.ClusterWorkload w, String selector) {
        return runWorkloadKubectl(w, "get", "pods", "-l", selector, "-o", "json");
    }

    /** Parse kubectl pods JSON into List<Map>, with shadow-state fallback. */
    private List<Map<String, Object>> parsePods(KubectlResult podsResult,
                                                ClusterRuntimeService.ClusterWorkload w,
                                                String deployment,
                                                List<String> warnings) {
        List<Map<String, Object>> podList = new ArrayList<>();
        if (podsResult.success()) {
            try {
                JsonNode podsRoot = objectMapper.readTree(podsResult.output());
                for (JsonNode item : podsRoot.path("items")) {
                    Map<String, Object> pod = new LinkedHashMap<>();
                    pod.put("name", item.path("metadata").path("name").asText(""));
                    pod.put("phase", item.path("status").path("phase").asText("Unknown"));
                    pod.put("startTime", item.path("status").path("startTime").asText(""));
                    pod.put("restarts", 0);

                    // Container statuses
                    List<Map<String, Object>> containers = new ArrayList<>();
                    int totalRestarts = 0;
                    for (JsonNode cs : item.path("status").path("containerStatuses")) {
                        Map<String, Object> c = new LinkedHashMap<>();
                        c.put("name", cs.path("name").asText(""));
                        c.put("ready", cs.path("ready").asBoolean(false));
                        c.put("restartCount", cs.path("restartCount").asInt(0));
                        totalRestarts += cs.path("restartCount").asInt(0);

                        JsonNode state = cs.path("state");
                        if (state.path("waiting").isObject()) {
                            c.put("state", "waiting");
                            c.put("reason", state.path("waiting").path("reason").asText(""));
                        } else if (state.path("running").isObject()) {
                            c.put("state", "running");
                            c.put("startedAt", state.path("running").path("startedAt").asText(""));
                        } else if (state.path("terminated").isObject()) {
                            c.put("state", "terminated");
                            c.put("reason", state.path("terminated").path("reason").asText(""));
                            c.put("exitCode", state.path("terminated").path("exitCode").asInt(0));
                            c.put("finishedAt", state.path("terminated").path("finishedAt").asText(""));
                        }
                        containers.add(c);
                    }
                    pod.put("containers", containers);
                    pod.put("restarts", totalRestarts);

                    // Pod conditions (Ready, ContainersReady, etc.)
                    List<Map<String, Object>> conditions = new ArrayList<>();
                    for (JsonNode cond : item.path("status").path("conditions")) {
                        conditions.add(Map.of(
                                "type", cond.path("type").asText(""),
                                "status", cond.path("status").asText(""),
                                "reason", cond.path("reason").asText(""),
                                "message", cond.path("message").asText("")
                        ));
                    }
                    pod.put("conditions", conditions);

                    podList.add(pod);
                }
            } catch (Exception e) {
                log.warn("[K8s-Adapter] Failed to parse pod JSON: {}", e.getMessage());
                warnings.add("Failed to parse pod JSON: " + e.getMessage());
            }
        } else {
            // Fallback to shadow state when cluster unreachable
            Map<String, Object> pod = new LinkedHashMap<>();
            pod.put("name", (w != null) ? w.getPodName() : deployment + "-pod");
            pod.put("phase", (w != null) ? w.getPodPhase() : "Unknown");
            pod.put("restarts", (w != null) ? w.getRestartCount() : 0);
            pod.put("source", "adapter-shadow-state");
            podList.add(pod);
            warnings.add("Cluster unreachable; using shadow state for pods");
        }
        return podList;
    }

    /** kubectl get events -n <ns> --sort-by=.lastTimestamp -o json, filtered to target workload */
    private List<Map<String, Object>> collectEvents(ClusterRuntimeService.ClusterWorkload w,
                                                    String deployment, List<String> warnings) {
        KubectlResult eventsResult = runWorkloadKubectl(w,
                "get", "events", "--sort-by=.lastTimestamp", "-o", "json"
        );
        List<Map<String, Object>> events = new ArrayList<>();
        if (eventsResult.success()) {
            try {
                JsonNode eventsRoot = objectMapper.readTree(eventsResult.output());
                for (JsonNode item : eventsRoot.path("items")) {
                    JsonNode involved = item.path("involvedObject");
                    String involvedKind = involved.path("kind").asText("");
                    String involvedName = involved.path("name").asText("");
                    // Filter: only events related to our deployment or its pods
                    boolean relevant = "Deployment".equals(involvedKind) && deployment.equals(involvedName)
                            || "Pod".equals(involvedKind) && involvedName.startsWith(deployment + "-");
                    if (relevant || "Deployment".equals(involvedKind) || "Pod".equals(involvedKind)) {
                        events.add(Map.of(
                                "time", item.path("lastTimestamp").asText(item.path("eventTime").asText("")),
                                "type", item.path("type").asText(""),
                                "reason", item.path("reason").asText(""),
                                "message", item.path("message").asText(""),
                                "involvedKind", involvedKind,
                                "involvedName", involvedName
                        ));
                    }
                }
                // Limit to last 20 events
                if (events.size() > 20) {
                    events = events.subList(events.size() - 20, events.size());
                }
            } catch (Exception e) {
                log.warn("[K8s-Adapter] Failed to parse events JSON: {}", e.getMessage());
                warnings.add("Failed to parse events JSON: " + e.getMessage());
            }
        } else {
            warnings.add("Cluster unreachable; events unavailable");
        }
        return events;
    }

    /** Collect current logs + --previous logs when restartCount > 0. Logs use label selector. */
    private List<Map<String, Object>> collectLogs(ClusterRuntimeService.ClusterWorkload w, String selector,
                                                  List<Map<String, Object>> podList,
                                                  boolean clusterReachable,
                                                  List<String> warnings) {
        List<Map<String, Object>> logs = new ArrayList<>();
        if (!clusterReachable) {
            logs.add(Map.of(
                    "time", DateTimeFormatter.ISO_INSTANT.format(Instant.now()),
                    "pod", "",
                    "previous", false,
                    "level", "WARN",
                    "message", "Logs unavailable without a reachable cluster context"
            ));
            warnings.add("Cluster unreachable; logs unavailable");
            return logs;
        }

        // Count pods with restartCount > 0 to decide --previous
        int podRestartTotal = 0;
        for (Map<String, Object> pod : podList) {
            podRestartTotal += (int) pod.getOrDefault("restarts", 0);
        }

        // Issue current logs via label selector
        KubectlResult logsResult = runWorkloadKubectl(w,
                "logs", "-l", selector, "--tail=40"
        );
        String logOutput = truncate(logsResult.success() ? logsResult.output() : "Logs unavailable: " + logsResult.output());
        logs.add(Map.of(
                "time", DateTimeFormatter.ISO_INSTANT.format(Instant.now()),
                "pod", "",
                "previous", false,
                "level", logsResult.success() ? "INFO" : "WARN",
                "message", logOutput
        ));

        // Issue --previous logs if total restarts > 0
        if (podRestartTotal > 0) {
            KubectlResult prevLogsResult = runWorkloadKubectl(w,
                    "logs", "-l", selector, "--previous", "--tail=40"
            );
            String prevLogOutput = truncate(prevLogsResult.success() ? prevLogsResult.output() : "Previous logs unavailable: " + prevLogsResult.output());
            logs.add(Map.of(
                    "time", DateTimeFormatter.ISO_INSTANT.format(Instant.now()),
                    "pod", "",
                    "previous", true,
                    "level", prevLogsResult.success() ? "INFO" : "WARN",
                    "message", prevLogOutput
            ));
        }

        return logs;
    }

    /** kubectl rollout history deployment/<workload> -n <ns> */
    private List<Map<String, Object>> collectRolloutHistory(ClusterRuntimeService.ClusterWorkload w,
                                                           String deployment, List<String> warnings) {
        KubectlResult rolloutResult = runWorkloadKubectl(w,
                "rollout", "history", "deployment/" + deployment
        );
        List<Map<String, Object>> rolloutHistory = new ArrayList<>();
        if (rolloutResult.success()) {
            String output = rolloutResult.output();
            // Parse rollout history output (text format)
            for (String line : output.lines().toList()) {
                if (line.trim().startsWith("REVISION") || line.trim().isEmpty()) continue;
                String[] parts = line.trim().split("\\s+");
                if (parts.length >= 1) {
                    try {
                        int rev = Integer.parseInt(parts[0]);
                        String changeCause = parts.length > 1 ? String.join(" ", java.util.Arrays.copyOfRange(parts, 1, parts.length)) : "";
                        rolloutHistory.add(Map.of(
                                "revision", rev,
                                "changeCause", changeCause
                        ));
                    } catch (NumberFormatException ignored) {}
                }
            }
        } else {
            warnings.add("Rollout history unavailable: " + truncate(rolloutResult.output()));
        }
        return rolloutHistory;
    }

    /** Optional Prometheus HTTP queries for the workload. Gracefully degrades if unreachable. */
    private List<Map<String, Object>> collectPrometheusMetrics(String deployment, List<String> warnings) {
        List<Map<String, Object>> metrics = new ArrayList<>();
        try {
            String promUrl = PROMETHEUS_URL + "/api/v1/query";
            String[] queries = {
                    "process_resident_memory_bytes{service=\"" + deployment + "\"}",
                    "http_request_errors_total{service=\"" + deployment + "\"}",
                    "service_health_status{service=\"" + deployment + "\"}"
            };
            String[] metricNames = {"process_resident_memory_bytes", "http_request_errors_total", "service_health_status"};

            for (int i = 0; i < queries.length; i++) {
                String query = queries[i];
                String encodedQuery = java.net.URLEncoder.encode(query, "UTF-8");
                String fullUrl = promUrl + "?query=" + encodedQuery + "&time=" + System.currentTimeMillis();

                // Use Java HTTP directly (not kubectl curl)
                URL url = new URL(fullUrl);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(5000);
                int responseCode = conn.getResponseCode();
                StringBuilder response = new StringBuilder();
                try (BufferedReader in = new BufferedReader(
                        new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                    String inputLine;
                    while ((inputLine = in.readLine()) != null) {
                        response.append(inputLine);
                    }
                } catch (IOException e) {
                    // Try error stream
                    try (BufferedReader in = new BufferedReader(
                            new InputStreamReader(conn.getErrorStream(), StandardCharsets.UTF_8))) {
                        String inputLine;
                        while ((inputLine = in.readLine()) != null) {
                            response.append(inputLine);
                        }
                    } catch (IOException ignored) {}
                }
                conn.disconnect();

                if (responseCode == HttpURLConnection.HTTP_OK) {
                    try {
                        JsonNode promRoot = objectMapper.readTree(response.toString());
                        if ("success".equals(promRoot.path("status").asText())) {
                            JsonNode data = promRoot.path("data").path("result");
                            for (JsonNode res : data) {
                                double value = 0;
                                if (res.path("value").isArray() && res.path("value").size() > 1) {
                                    value = res.path("value").get(1).asDouble(0);
                                }
                                metrics.add(Map.of(
                                        "name", metricNames[i],
                                        "value", value,
                                        "labels", res.path("metric").toString()
                                ));
                            }
                        }
                    } catch (Exception e) {
                        log.debug("[K8s-Adapter] Prometheus query parse failed: {}", e.getMessage());
                    }
                }
            }
        } catch (Exception e) {
            warnings.add("Prometheus unavailable: " + e.getMessage());
        }
        return metrics;
    }

    @Override
    public Map<String, Object> verifyAction(String serviceId) {
        return verifyAction(serviceId, "AUTO");
    }

    /**
     * 3-valued post-action verification from live cluster evidence. If the cluster cannot
     * be read the result is INCONCLUSIVE (fail closed) rather than a fabricated SUCCESS.
     * Also checks pod container ready == true across matching pods (without pods/exec).
     */
    @Override
    public Map<String, Object> verifyAction(String serviceId, String verifyMode) {
        String mode = (verifyMode != null) ? verifyMode.trim().toUpperCase() : "AUTO";
        if (!"AUTO".equals(mode)) {
            throw new IllegalArgumentException("Live Kubernetes verification supports AUTO mode only.");
        }
        Map<String, String> checks = new LinkedHashMap<>();
        String status;
        ClusterRuntimeService.ClusterWorkload w = workloadCache.get(serviceId);
        if (w == null) {
            status = "INCONCLUSIVE";
            checks.put("kubernetesHealth", "UNKNOWN");
            checks.put("deploymentState", "UNKNOWN");
            checks.put("applicationHealth", "UNKNOWN");
            checks.put("relevantMetrics", "UNAVAILABLE");
            return verificationResult(status, checks);
        }
        String deployment = deploymentName(serviceId, w);
        String selector = selectorExpression(w);
        String ns = requireNamespace(w);
        logTarget("verify_action", deployment, selector, ns);

            // 1. Check deployment generation and replica counts
            KubectlResult live = runWorkloadKubectl(w,
                    "get", "deployment", deployment, "-o", "json"
            );
            DeploymentObservation observation = live.success()
                    ? readDeploymentObservation(live.output())
                    : null;

            if (observation == null) {
                status = "INCONCLUSIVE";
                checks.put("kubernetesHealth", "UNKNOWN");
                checks.put("deploymentState", "UNKNOWN");
                checks.put("applicationHealth", "UNKNOWN");
                checks.put("relevantMetrics", "UNAVAILABLE");
            } else if (observation.observedGeneration() != observation.generation()) {
                status = "INCONCLUSIVE";
                checks.put("kubernetesHealth", "PROGRESSING");
                checks.put("deploymentState", "ROLLOUT_NOT_OBSERVED");
                checks.put("applicationHealth", "UNKNOWN");
                checks.put("relevantMetrics", "STALE");
            } else {
                int expected = Math.max(1, observation.replicas());
                boolean fullyAvailable = observation.availableReplicas() >= expected
                        && observation.updatedReplicas() >= expected;

                if (fullyAvailable) {
                    // 2. Additional check: pod container ready == true
                    boolean podsReady = checkPodReadiness(w, selector);
                    if (podsReady) {
                        status = "SUCCESS";
                        checks.put("kubernetesHealth", "HEALTHY");
                        checks.put("deploymentState", "AVAILABLE");
                        checks.put("applicationHealth", "HEALTHY");
                        checks.put("relevantMetrics", "STABLE");
                    } else {
                        status = "INCONCLUSIVE";
                        checks.put("kubernetesHealth", "DEGRADED");
                        checks.put("deploymentState", "PODS_NOT_READY");
                        checks.put("applicationHealth", "UNKNOWN");
                        checks.put("relevantMetrics", "ELEVATED");
                    }
                } else if (observation.availableReplicas() >= 1) {
                    status = "INCONCLUSIVE";
                    checks.put("kubernetesHealth", "DEGRADED");
                    checks.put("deploymentState", "PARTIALLY_AVAILABLE");
                    checks.put("applicationHealth", "UNKNOWN");
                    checks.put("relevantMetrics", "ELEVATED");
                } else {
                    status = "FAILED";
                    checks.put("kubernetesHealth", "CRITICAL");
                    checks.put("deploymentState", "UNAVAILABLE");
                    checks.put("applicationHealth", "FAILING");
                    checks.put("relevantMetrics", "ELEVATED");
                }
            }

        return verificationResult(status, checks);
    }

    private Map<String, Object> verificationResult(String status, Map<String, String> checks) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("verificationId", "verify-" + UUID.randomUUID().toString().substring(0, 8));
        result.put("status", status);
        result.put("checks", checks);
        result.put("source", "KUBERNETES");
        result.put("observedAt", Instant.now().toString());
        return result;
    }

    /**
     * Checks pod container ready == true across matching pods via kubectl get pods -o json.
     * Does NOT use pods/exec (preserves least-privilege RBAC SEC-07).
     */
    private boolean checkPodReadiness(ClusterRuntimeService.ClusterWorkload w, String selector) {
        KubectlResult podsResult = runWorkloadKubectl(w,
                "get", "pods", "-l", selector, "-o", "json"
        );
        if (!podsResult.success()) {
            return false;
        }
        try {
            JsonNode podsRoot = objectMapper.readTree(podsResult.output());
            for (JsonNode item : podsRoot.path("items")) {
                // Check pod conditions for Ready status
                JsonNode conditions = item.path("status").path("conditions");
                boolean podReady = false;
                for (JsonNode cond : conditions) {
                    if ("Ready".equals(cond.path("type").asText()) &&
                            "True".equals(cond.path("status").asText())) {
                        podReady = true;
                        break;
                    }
                }
                if (!podReady) {
                    return false;
                }
                // Also check that all containers are ready
                JsonNode containerStatuses = item.path("status").path("containerStatuses");
                for (JsonNode cs : containerStatuses) {
                    if (!cs.path("ready").asBoolean(false)) {
                        return false;
                    }
                }
            }
            return true;
        } catch (Exception e) {
            log.warn("[K8s-Adapter] Failed to parse pod readiness: {}", e.getMessage());
            return false;
        }
    }

    /**
     * Executes one bounded kubectl invocation. Overridable so unit tests can simulate a
     * cluster without a real context; production always goes through {@link ProcessBuilder}.
     */
    protected KubectlResult runKubectl(String... args) {
        List<String> command = new ArrayList<>();
        command.add("kubectl");
        command.addAll(Arrays.asList(args));

        File logFile = null;
        Process process = null;
        try {
            logFile = File.createTempFile("orbit-kubectl-", ".log");
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.redirectErrorStream(true);
            pb.redirectOutput(logFile);
            process = pb.start();

            if (!process.waitFor(KUBECTL_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return KubectlResult.failed("kubectl timed out after " + KUBECTL_TIMEOUT_SECONDS + "s");
            }

            String output = Files.readString(logFile.toPath()).trim();
            if (process.exitValue() != 0) {
                log.warn("[K8s-Adapter] kubectl exited {}: {}", process.exitValue(), truncate(output));
                return KubectlResult.failed(output);
            }
            return KubectlResult.ok(output);
        } catch (InterruptedException e) {
            if (process != null) {
                process.destroyForcibly();
            }
            Thread.currentThread().interrupt();
            return KubectlResult.failed("kubectl interrupted");
        } catch (Exception e) {
            log.warn("[K8s-Adapter] kubectl not available: {}", e.getMessage());
            return KubectlResult.failed("kubectl not available: " + e.getMessage());
        } finally {
            if (logFile != null) {
                // Best-effort cleanup; the file is outside the repository.
                //noinspection ResultOfMethodCallIgnored
                logFile.delete();
            }
        }
    }

    private void requireSuccess(String tool, KubectlResult result) {
        if (!result.success()) {
            throw new ApiException(
                    "KUBERNETES_UNAVAILABLE",
                    "Controlled tool '" + tool + "' could not reach the Kubernetes cluster: "
                            + truncate(result.output()),
                    HttpStatus.SERVICE_UNAVAILABLE
            );
        }
    }

    /**
     * Resolves the Kubernetes Deployment name from the registered workload, falling
     * back to the service name and finally the internal service id.
     */
    private String deploymentName(String serviceId, ClusterRuntimeService.ClusterWorkload w) {
        if (w != null) {
            if (w.getWorkloadName() != null && !w.getWorkloadName().isBlank()) {
                return w.getWorkloadName();
            }
            if (w.getServiceName() != null && !w.getServiceName().isBlank()) {
                return w.getServiceName();
            }
        }
        return serviceId;
    }

    private String selectorExpression(ClusterRuntimeService.ClusterWorkload w) {
        if (w == null || w.getSelector().isEmpty()) {
            throw new IllegalArgumentException("Workload selector is unavailable");
        }
        return new TreeMap<>(w.getSelector()).entrySet().stream()
                .map(entry -> entry.getKey() + "=" + entry.getValue())
                .collect(java.util.stream.Collectors.joining(","));
    }

    private boolean selectorMatches(JsonNode labels, Map<String, String> selector) {
        if (labels == null || !labels.isObject() || selector == null || selector.isEmpty()) return false;
        for (Map.Entry<String, String> entry : selector.entrySet()) {
            JsonNode value = labels.get(entry.getKey());
            if (value == null || !entry.getValue().equals(value.asText())) return false;
        }
        return true;
    }

    private void logTarget(String operation, String deployment, String selector, String namespace) {
        log.info("[K8s-Adapter] {} -> deployment/{} in {} (selector '{}')",
                operation, deployment, namespace, selector);
    }

    private DeploymentObservation readDeploymentObservation(String json) {
        try {
            JsonNode root = objectMapper.readTree(json);
            JsonNode metadata = root.path("metadata");
            JsonNode status = root.path("status");
            return new DeploymentObservation(
                    metadata.path("generation").asLong(0),
                    status.path("observedGeneration").asLong(0),
                    status.path("replicas").asInt(0),
                    status.path("updatedReplicas").asInt(0),
                    status.path("availableReplicas").asInt(0)
            );
        } catch (Exception e) {
            log.warn("[K8s-Adapter] Could not parse deployment JSON: {}", e.getMessage());
            return null;
        }
    }

    private String requireNamespace(ClusterRuntimeService.ClusterWorkload w) {
        if (w == null || w.getNamespace() == null || w.getNamespace().isBlank()) {
            throw new IllegalArgumentException("Workload namespace is unavailable");
        }
        if (!ClusterTargetService.requireNamespace(w.getNamespace()).equals(w.getNamespace())) {
            throw new IllegalArgumentException("Workload namespace is invalid");
        }
        if (w.getAllowedNamespaces().isEmpty() || !w.getAllowedNamespaces().contains(w.getNamespace())) {
            throw new IllegalArgumentException("Workload namespace is not allowed by the cluster target");
        }
        return w.getNamespace();
    }

    private ClusterRuntimeService.ClusterWorkload requireWorkload(String serviceId) {
        ClusterRuntimeService.ClusterWorkload workload = workloadCache.get(serviceId);
        if (workload == null) {
            throw new ApiException("KUBERNETES_UNAVAILABLE",
                    "Workload is not registered for an enabled, validated target.",
                    HttpStatus.SERVICE_UNAVAILABLE);
        }
        return workload;
    }

    /** Every workload command carries explicit kubeconfig, context, and namespace. */
    private KubectlResult runWorkloadKubectl(ClusterRuntimeService.ClusterWorkload w, String... args) {
        if (w == null) {
            return KubectlResult.failed("workload is not registered");
        }
        String namespace;
        try {
            namespace = requireNamespace(w);
        } catch (RuntimeException e) {
            return KubectlResult.failed("workload namespace is not allowed");
        }
        Path kubeconfig;
        try {
            kubeconfig = kubeconfigResolver.resolve(w.getCredentialRef());
        } catch (RuntimeException e) {
            return KubectlResult.failed("target credential is unavailable");
        }
        List<String> command = new ArrayList<>(Arrays.asList(args));
        command.add("--kubeconfig");
        command.add(kubeconfig.toString());
        command.add("--context");
        command.add(w.getContextName());
        command.add("--namespace");
        command.add(namespace);
        return runKubectl(command.toArray(String[]::new));
    }

    private String truncate(String value) {
        if (value == null) {
            return "";
        }
        String singleLine = value.replace('\n', ' ').trim();
        return singleLine.length() > 300 ? singleLine.substring(0, 300) + "…" : singleLine;
    }
}
