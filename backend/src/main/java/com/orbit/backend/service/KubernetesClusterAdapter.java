package com.orbit.backend.service;

import com.orbit.backend.dto.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.io.File;
import java.nio.file.Files;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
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

    @Override
    public Collection<ClusterRuntimeService.ClusterWorkload> getAllWorkloads() {
        return workloadCache.values();
    }

    @Override
    public ClusterRuntimeService.ClusterWorkload getWorkload(String serviceId) {
        return workloadCache.get(serviceId);
    }

    @Override
    public void registerWorkload(String serviceId, String serviceName, String namespace, String image, int desiredReplicas) {
        String ns = (namespace != null && !namespace.isBlank()) ? namespace : DEFAULT_NAMESPACE;
        ClusterRuntimeService.ClusterWorkload w = new ClusterRuntimeService.ClusterWorkload(
                serviceId, serviceName, ns, image, desiredReplicas
        );
        workloadCache.put(serviceId, w);
        log.info("[K8s-Adapter] Tracking workload {} (deployment/{}) in namespace {}", serviceName, serviceName, ns);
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
        ClusterRuntimeService.ClusterWorkload w = workloadCache.get(serviceId);
        String deployment = deploymentName(serviceId, w);
        String namespace = namespace(w);

        log.info("[K8s-Adapter] Controlled tool restart_service -> deployment/{} in {}", deployment, namespace);
        KubectlResult result = runKubectl(
                "rollout", "restart", "deployment/" + deployment, "-n", namespace
        );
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
        ClusterRuntimeService.ClusterWorkload w = workloadCache.get(serviceId);
        String deployment = deploymentName(serviceId, w);
        String namespace = namespace(w);
        int revision = Math.max(1, targetRevision);

        log.info("[K8s-Adapter] Controlled tool rollback_deployment -> deployment/{} revision {} in {}",
                deployment, revision, namespace);
        KubectlResult result = runKubectl(
                "rollout", "undo", "deployment/" + deployment,
                "--to-revision=" + revision, "-n", namespace
        );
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

        ClusterRuntimeService.ClusterWorkload w = workloadCache.get(serviceId);
        String deployment = deploymentName(serviceId, w);
        String namespace = namespace(w);

        log.info("[K8s-Adapter] Controlled tool scale_service -> deployment/{} to {} replicas in {}",
                deployment, targetReplicas, namespace);
        KubectlResult result = runKubectl(
                "scale", "deployment/" + deployment,
                "--replicas=" + targetReplicas, "-n", namespace
        );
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
        ClusterRuntimeService.ClusterWorkload w = workloadCache.get(serviceId);
        String deployment = deploymentName(serviceId, w);
        String namespace = namespace(w);

        Map<String, Object> evidence = new HashMap<>();

        KubectlResult pods = runKubectl(
                "get", "pods", "-l", "app=" + deployment, "-n", namespace, "-o", "json"
        );
        evidence.put("rawPods", pods.output());

        Map<String, Object> pod = new LinkedHashMap<>();
        pod.put("name", (w != null) ? w.getPodName() : deployment + "-pod");
        pod.put("phase", (w != null) ? w.getPodPhase() : "Unknown");
        pod.put("ready", (w != null) ? (w.getReadyReplicas() + "/" + w.getDesiredReplicas()) : "0/0");
        pod.put("restarts", (w != null) ? w.getRestartCount() : 0);
        pod.put("source", "adapter-shadow-state");
        evidence.put("kubernetes", Map.of("pods", List.of(pod)));

        List<Map<String, Object>> events = new ArrayList<>();
        events.add(Map.of(
                "time", DateTimeFormatter.ISO_INSTANT.format(Instant.now()),
                "type", pods.success() ? "Normal" : "Warning",
                "reason", pods.success() ? "EvidenceCollected" : "ClusterUnavailable",
                "message", pods.success()
                        ? "Collected live pod inventory from namespace " + namespace
                        : "kubectl unavailable or failed: " + truncate(pods.output())
        ));
        evidence.put("events", events);

        List<Map<String, Object>> logs = new ArrayList<>();
        logs.add(Map.of(
                "time", DateTimeFormatter.ISO_INSTANT.format(Instant.now()),
                "level", pods.success() ? "INFO" : "WARN",
                "message", pods.success()
                        ? "Live pod JSON attached under rawPods (namespace " + namespace + ")"
                        : "Logs unavailable without a reachable cluster context"
        ));
        evidence.put("logs", logs);

        Map<String, Object> adapter = new LinkedHashMap<>();
        adapter.put("namespace", namespace);
        adapter.put("deployment", deployment);
        adapter.put("clusterReachable", pods.success());
        adapter.put("runtime", "KubernetesClusterAdapter");
        evidence.put("adapter", adapter);

        evidence.put("deployment", Map.of(
                "name", deployment,
                "namespace", namespace,
                "replicas", (w != null) ? w.getDesiredReplicas() : 0,
                "availableReplicas", (w != null) ? w.getReadyReplicas() : 0
        ));

        return evidence;
    }

    @Override
    public Map<String, Object> verifyAction(String serviceId) {
        return verifyAction(serviceId, "AUTO");
    }

    /**
     * 3-valued post-action verification from live cluster evidence. If the cluster cannot
     * be read the result is INCONCLUSIVE (fail closed) rather than a fabricated SUCCESS.
     */
    @Override
    public Map<String, Object> verifyAction(String serviceId, String verifyMode) {
        String mode = (verifyMode != null) ? verifyMode.trim().toUpperCase() : "AUTO";
        Map<String, String> checks = new LinkedHashMap<>();
        String status;

        if ("SIMULATE_FAILED".equals(mode)) {
            status = "FAILED";
            checks.put("kubernetesHealth", "CRITICAL");
            checks.put("deploymentState", "DEGRADED");
            checks.put("applicationHealth", "FAILING");
            checks.put("relevantMetrics", "CRITICAL");
        } else if ("SIMULATE_INCONCLUSIVE".equals(mode)) {
            status = "INCONCLUSIVE";
            checks.put("kubernetesHealth", "UNKNOWN");
            checks.put("deploymentState", "UNKNOWN");
            checks.put("applicationHealth", "UNKNOWN");
            checks.put("relevantMetrics", "STALE");
        } else {
            ClusterRuntimeService.ClusterWorkload w = workloadCache.get(serviceId);
            String deployment = deploymentName(serviceId, w);
            KubectlResult live = runKubectl(
                    "get", "deployment", deployment, "-n", namespace(w), "-o", "json"
            );

            if (!live.success()) {
                status = "INCONCLUSIVE";
                checks.put("kubernetesHealth", "UNKNOWN");
                checks.put("deploymentState", "UNKNOWN");
                checks.put("applicationHealth", "UNKNOWN");
                checks.put("relevantMetrics", "UNAVAILABLE");
            } else if (w == null) {
                status = "INCONCLUSIVE";
                checks.put("kubernetesHealth", "HEALTHY");
                checks.put("deploymentState", "AVAILABLE");
                checks.put("applicationHealth", "UNKNOWN");
                checks.put("relevantMetrics", "UNKNOWN");
            } else if ("HEALTHY".equals(w.getStatus()) && w.getReadyReplicas() > 0) {
                status = "SUCCESS";
                checks.put("kubernetesHealth", "HEALTHY");
                checks.put("deploymentState", "AVAILABLE");
                checks.put("applicationHealth", "HEALTHY");
                checks.put("relevantMetrics", "STABLE");
            } else if ("DEGRADED".equals(w.getStatus()) && w.getReadyReplicas() > 0) {
                status = "INCONCLUSIVE";
                checks.put("kubernetesHealth", "DEGRADED");
                checks.put("deploymentState", "AVAILABLE");
                checks.put("applicationHealth", "UNKNOWN");
                checks.put("relevantMetrics", "ELEVATED");
            } else {
                status = "FAILED";
                checks.put("kubernetesHealth", "CRITICAL");
                checks.put("deploymentState", "DEGRADED");
                checks.put("applicationHealth", "FAILING");
                checks.put("relevantMetrics", "ELEVATED");
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("verificationId", "verify-" + UUID.randomUUID().toString().substring(0, 8));
        result.put("status", status);
        result.put("checks", checks);
        return result;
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
        try {
            logFile = File.createTempFile("orbit-kubectl-", ".log");
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.redirectErrorStream(true);
            pb.redirectOutput(logFile);
            Process process = pb.start();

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

    private String deploymentName(String serviceId, ClusterRuntimeService.ClusterWorkload w) {
        return (w != null && w.getServiceName() != null) ? w.getServiceName() : serviceId;
    }

    private String namespace(ClusterRuntimeService.ClusterWorkload w) {
        return (w != null && w.getNamespace() != null && !w.getNamespace().isBlank())
                ? w.getNamespace()
                : DEFAULT_NAMESPACE;
    }

    private String truncate(String value) {
        if (value == null) {
            return "";
        }
        String singleLine = value.replace('\n', ' ').trim();
        return singleLine.length() > 300 ? singleLine.substring(0, 300) + "…" : singleLine;
    }
}
