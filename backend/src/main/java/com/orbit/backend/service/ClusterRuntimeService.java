package com.orbit.backend.service;

import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
@Primary
@Profile("!k8s")
public class ClusterRuntimeService implements ClusterRuntime {

    public static class K8sEventRecord {
        private String time;
        private String type; // Normal, Warning
        private String reason;
        private String message;

        public K8sEventRecord(String type, String reason, String message) {
            this.time = DateTimeFormatter.ISO_INSTANT.format(Instant.now());
            this.type = type;
            this.reason = reason;
            this.message = message;
        }

        public String getTime() { return time; }
        public String getType() { return type; }
        public String getReason() { return reason; }
        public String getMessage() { return message; }
    }

    public static class LogRecord {
        private String time;
        private String level; // INFO, WARN, ERROR
        private String message;

        public LogRecord(String level, String message) {
            this.time = DateTimeFormatter.ISO_INSTANT.format(Instant.now());
            this.level = level;
            this.message = message;
        }

        public String getTime() { return time; }
        public String getLevel() { return level; }
        public String getMessage() { return message; }
    }

    public static class ClusterWorkload {
        private String serviceId;
        private String serviceName;
        private String clusterTargetId;
        private String contextName;
        private String credentialRef;
        private Set<String> allowedNamespaces = new java.util.LinkedHashSet<>();
        private String workloadKind = "Deployment";
        private Map<String, String> selector = new LinkedHashMap<>();
        private String namespace;
        private String workloadName;
        private String image;
        private String previousImage;
        private int desiredReplicas;
        private int readyReplicas;
        private String podPhase;
        private String podName;
        private int restartCount;
        private int memoryUsageMb;
        private int memoryLimitMb;
        private int cpuPercent;
        private int deploymentRevision;
        private String status; // HEALTHY, DEGRADED, UNHEALTHY
        private String activeFault;
        private List<K8sEventRecord> k8sEvents = new ArrayList<>();
        private List<LogRecord> containerLogs = new ArrayList<>();

        public ClusterWorkload() {}

        public ClusterWorkload(String serviceId, String serviceName, String namespace, String image, int replicas) {
            this(serviceId, serviceName, serviceName, namespace, image, replicas);
        }

        public ClusterWorkload(String serviceId, String serviceName, String workloadName,
                               String namespace, String image, int replicas) {
            this.serviceId = serviceId;
            this.serviceName = serviceName;
            this.namespace = namespace;
            this.workloadName = (workloadName != null && !workloadName.isBlank())
                    ? workloadName
                    : serviceName;
            this.image = image;
            this.previousImage = image;
            this.desiredReplicas = replicas;
            this.readyReplicas = replicas;
            this.podPhase = "Running";
            this.podName = this.workloadName + "-" + UUID.randomUUID().toString().substring(0, 8);
            this.restartCount = 0;
            this.memoryUsageMb = 210;
            this.memoryLimitMb = 512;
            this.cpuPercent = 14;
            this.deploymentRevision = 1;
            this.status = "HEALTHY";
            this.activeFault = "NONE";
            this.selector = new LinkedHashMap<>();
            this.selector.put("app", this.workloadName);

            k8sEvents.add(new K8sEventRecord("Normal", "Scheduled", "Successfully assigned " + namespace + "/" + podName + " to node-worker-1"));
            k8sEvents.add(new K8sEventRecord("Normal", "Pulled", "Container image '" + image + "' already present on machine"));
            k8sEvents.add(new K8sEventRecord("Normal", "Created", "Created container " + serviceName));
            k8sEvents.add(new K8sEventRecord("Normal", "Started", "Started container " + serviceName));

            containerLogs.add(new LogRecord("INFO", "Starting application context on port 8080"));
            containerLogs.add(new LogRecord("INFO", "Initialized database connection pool (max=20)"));
            containerLogs.add(new LogRecord("INFO", "Service ready to receive HTTP traffic"));
        }

        public ClusterWorkload(ClusterRuntime.WorkloadRegistration registration) {
            this(registration.serviceId(), registration.serviceName(), registration.workloadName(),
                    registration.namespace(), registration.image(),
                    Math.max(1, registration.desiredReplicas()));
            this.clusterTargetId = registration.clusterTargetId();
            this.contextName = registration.contextName();
            this.credentialRef = registration.credentialRef();
            this.allowedNamespaces = new java.util.LinkedHashSet<>(registration.allowedNamespaces());
            this.workloadKind = registration.workloadKind();
            this.selector = new LinkedHashMap<>(registration.selector());
        }

        public String getServiceId() { return serviceId; }
        public String getServiceName() { return serviceName; }
        public String getClusterTargetId() { return clusterTargetId; }
        public String getContextName() { return contextName; }
        public String getCredentialRef() { return credentialRef; }
        public Set<String> getAllowedNamespaces() { return allowedNamespaces; }
        public String getWorkloadKind() { return workloadKind; }
        public Map<String, String> getSelector() { return selector; }
        public void setSelector(Map<String, String> selector) {
            this.selector = selector == null ? new LinkedHashMap<>() : new LinkedHashMap<>(selector);
        }
        public String getNamespace() { return namespace; }
        public String getWorkloadName() { return workloadName; }
        public String getImage() { return image; }
        public void setImage(String image) { this.image = image; }
        public String getPreviousImage() { return previousImage; }
        public void setPreviousImage(String previousImage) { this.previousImage = previousImage; }
        public int getDesiredReplicas() { return desiredReplicas; }
        public void setDesiredReplicas(int desiredReplicas) { this.desiredReplicas = desiredReplicas; }
        public int getReadyReplicas() { return readyReplicas; }
        public void setReadyReplicas(int readyReplicas) { this.readyReplicas = readyReplicas; }
        public String getPodPhase() { return podPhase; }
        public void setPodPhase(String podPhase) { this.podPhase = podPhase; }
        public String getPodName() { return podName; }
        public int getRestartCount() { return restartCount; }
        public void setRestartCount(int restartCount) { this.restartCount = restartCount; }
        public int getMemoryUsageMb() { return memoryUsageMb; }
        public void setMemoryUsageMb(int memoryUsageMb) { this.memoryUsageMb = memoryUsageMb; }
        public int getMemoryLimitMb() { return memoryLimitMb; }
        public void setMemoryLimitMb(int memoryLimitMb) { this.memoryLimitMb = memoryLimitMb; }
        public int getCpuPercent() { return cpuPercent; }
        public void setCpuPercent(int cpuPercent) { this.cpuPercent = cpuPercent; }
        public int getDeploymentRevision() { return deploymentRevision; }
        public void setDeploymentRevision(int deploymentRevision) { this.deploymentRevision = deploymentRevision; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public String getActiveFault() { return activeFault; }
        public void setActiveFault(String activeFault) { this.activeFault = activeFault; }
        public List<K8sEventRecord> getK8sEvents() { return k8sEvents; }
        public List<LogRecord> getContainerLogs() { return containerLogs; }
    }

    private final Map<String, ClusterWorkload> workloads = new ConcurrentHashMap<>();

    @Override
    public void registerWorkload(WorkloadRegistration registration) {
        workloads.put(registration.serviceId(), new ClusterWorkload(registration));
    }

    /** Legacy simulator seam used by deterministic tests. */
    public void registerWorkload(String serviceId, String serviceName, String workloadName,
                                 String namespace, String image, int replicas) {
        WorkloadRegistration registration = new WorkloadRegistration(
                serviceId, serviceName, null, null, null, Set.of(), namespace,
                "Deployment", workloadName,
                Map.of("app", workloadName == null ? serviceName : workloadName),
                image, replicas);
        registerWorkload(registration);
    }

    @Override
    public boolean confirmWorkloadIdentity(WorkloadRegistration registration) {
        return workloads.containsKey(registration.serviceId());
    }

    public ClusterWorkload getWorkload(String serviceId) {
        return workloads.get(serviceId);
    }

    @Override
    public Optional<RollbackHistory> getRollbackHistory(String serviceId) {
        ClusterWorkload workload = workloads.get(serviceId);
        if (workload == null || workload.getDeploymentRevision() < 1) {
            return Optional.empty();
        }
        Set<Integer> revisions = new TreeSet<>();
        for (int revision = 1; revision <= workload.getDeploymentRevision(); revision++) {
            revisions.add(revision);
        }
        return Optional.of(new RollbackHistory(workload.getDeploymentRevision(), revisions));
    }

    @Override
    public ServiceHealthSnapshot getHealthSnapshot(String serviceId) {
        ClusterWorkload workload = workloads.get(serviceId);
        if (workload == null) {
            return ServiceHealthSnapshot.unknown("SIMULATOR", "workload is not registered in the simulator");
        }
        return ServiceHealthSnapshot.limitReason(
                "SIMULATOR", Instant.now(), workload.getDesiredReplicas(), workload.getReadyReplicas(),
                workload.getRestartCount(), workload.getCpuPercent(), workload.getMemoryUsageMb(),
                workload.getMemoryLimitMb(), workload.getStatus(), false, "simulated runtime state");
    }

    public Collection<ClusterWorkload> getAllWorkloads() {
        return workloads.values();
    }

    /** Injects fault into live simulated Kubernetes runtime */
    public ClusterWorkload injectFault(String serviceId, String faultType) {
        ClusterWorkload w = workloads.get(serviceId);
        if (w == null) return null;

        w.setActiveFault(faultType);
        w.setStatus("DEGRADED");

        if ("CRASH_LOOP_BACKOFF".equalsIgnoreCase(faultType)) {
            w.setPodPhase("CrashLoopBackOff");
            w.setReadyReplicas(0);
            w.setRestartCount(w.getRestartCount() + 5);
            w.setStatus("UNHEALTHY");
            w.getK8sEvents().add(new K8sEventRecord("Warning", "BackOff", "Back-off restarting failed container in pod " + w.getPodName()));
            w.getContainerLogs().add(new LogRecord("ERROR", "panic: runtime error: invalid memory address or nil pointer dereference"));
            w.getContainerLogs().add(new LogRecord("ERROR", "goroutine 1 [running]: main.initializeConfig(...) /app/main.go:42"));
        } else if ("OOM_KILLED".equalsIgnoreCase(faultType)) {
            w.setPodPhase("Terminated");
            w.setReadyReplicas(0);
            w.setMemoryUsageMb(512);
            w.setRestartCount(w.getRestartCount() + 4);
            w.setStatus("UNHEALTHY");
            w.getK8sEvents().add(new K8sEventRecord("Warning", "OOMKilled", "Container was killed by OOM killer (cgroup limit 512MB reached)"));
            w.getContainerLogs().add(new LogRecord("ERROR", "java.lang.OutOfMemoryError: Java heap space [heap: 512MB limit reached]"));
            w.getContainerLogs().add(new LogRecord("WARN", "Kernel cgroup oom-killer invoked on pid 104"));
        } else if ("IMAGE_PULL_BACKOFF".equalsIgnoreCase(faultType)) {
            w.setPreviousImage(w.getImage());
            w.setImage(w.getImage() + ":broken-tag-v999");
            w.setPodPhase("Pending");
            w.setReadyReplicas(0);
            w.setDeploymentRevision(w.getDeploymentRevision() + 1);
            w.setStatus("DEGRADED");
            w.getK8sEvents().add(new K8sEventRecord("Warning", "Failed", "Failed to pull image \"" + w.getImage() + "\": rpc error: code = NotFound"));
            w.getK8sEvents().add(new K8sEventRecord("Warning", "BackOff", "Back-off pulling image \"" + w.getImage() + "\""));
            w.getContainerLogs().add(new LogRecord("WARN", "Kubelet: ImagePullBackOff on container " + w.getServiceName()));
        } else if ("HIGH_LATENCY".equalsIgnoreCase(faultType)) {
            w.setCpuPercent(94);
            w.setMemoryUsageMb(480);
            w.setStatus("DEGRADED");
            w.getK8sEvents().add(new K8sEventRecord("Warning", "HighResourceUsage", "Pod CPU throttling active; P99 latency exceeded 1200ms"));
            w.getContainerLogs().add(new LogRecord("WARN", "Incoming request queue full (size=5000); shedding load"));
        } else if ("PERSISTENT_OOM".equalsIgnoreCase(faultType)) {
            // Demo fault: remediation executes but the workload keeps OOM-killing, so
            // post-action verification must be able to reach FAILED (SRS §14).
            w.setPodPhase("OOMKilled");
            w.setReadyReplicas(0);
            w.setMemoryUsageMb(w.getMemoryLimitMb());
            w.setCpuPercent(88);
            w.setRestartCount(w.getRestartCount() + 7);
            w.setStatus("UNHEALTHY");
            w.getK8sEvents().add(new K8sEventRecord("Warning", "OOMKilled", "Container repeatedly killed by OOM killer after restart (limit " + w.getMemoryLimitMb() + "MB)"));
            w.getK8sEvents().add(new K8sEventRecord("Warning", "BackOff", "Back-off restarting OOM-killed container in pod " + w.getPodName()));
            w.getContainerLogs().add(new LogRecord("ERROR", "java.lang.OutOfMemoryError: Java heap space persists after restart"));
            w.getContainerLogs().add(new LogRecord("ERROR", "Process terminated with exit code 137 (OOMKilled)"));
        }
        return w;
    }

    /** Controlled Tool: restart_service */
    public void executeRestart(String serviceId) {
        ClusterWorkload w = workloads.get(serviceId);
        if (w == null) return;

        boolean persistentOom = "PERSISTENT_OOM".equalsIgnoreCase(w.getActiveFault());
        w.setRestartCount(0);
        w.setPodPhase("Running");
        w.setReadyReplicas(w.getDesiredReplicas());
        w.setMemoryUsageMb(180);
        w.setCpuPercent(12);
        w.setStatus("HEALTHY");
        w.setActiveFault("NONE");

        w.getK8sEvents().add(new K8sEventRecord("Normal", "Killing", "Stopping container " + w.getServiceName()));
        w.getK8sEvents().add(new K8sEventRecord("Normal", "Started", "Restarted container " + w.getServiceName() + " with clean memory state"));
        w.getContainerLogs().add(new LogRecord("INFO", "Application restarted via controlled operational restart_service tool"));

        if (persistentOom) {
            markPersistentOomAfterRemediation(w);
        }
    }

    /** Controlled Tool: rollback_deployment */
    public void executeRollback(String serviceId, int targetRevision) {
        ClusterWorkload w = workloads.get(serviceId);
        if (w == null) return;

        boolean persistentOom = "PERSISTENT_OOM".equalsIgnoreCase(w.getActiveFault());
        w.setImage(w.getPreviousImage());
        w.setDeploymentRevision(Math.max(1, targetRevision));
        w.setPodPhase("Running");
        w.setReadyReplicas(w.getDesiredReplicas());
        w.setRestartCount(0);
        w.setStatus("HEALTHY");
        w.setActiveFault("NONE");

        w.getK8sEvents().add(new K8sEventRecord("Normal", "ScalingReplicaSet", "Scaled up replica set revision " + targetRevision + " to " + w.getDesiredReplicas()));
        w.getK8sEvents().add(new K8sEventRecord("Normal", "Started", "Successfully rolled back to image: " + w.getImage()));
        w.getContainerLogs().add(new LogRecord("INFO", "Rollback executed to revision " + targetRevision + "; stable binary active"));

        if (persistentOom) {
            markPersistentOomAfterRemediation(w);
        }
    }

    /** Controlled Tool: scale_service */
    public void executeScale(String serviceId, int targetReplicas) {
        ClusterWorkload w = workloads.get(serviceId);
        if (w == null) return;

        boolean persistentOom = "PERSISTENT_OOM".equalsIgnoreCase(w.getActiveFault());
        w.setDesiredReplicas(targetReplicas);
        w.setReadyReplicas(targetReplicas);
        w.setPodPhase("Running");
        w.setCpuPercent(25);
        w.setMemoryUsageMb(220);
        w.setStatus("HEALTHY");
        w.setActiveFault("NONE");

        w.getK8sEvents().add(new K8sEventRecord("Normal", "SuccessfulRescale", "New size: " + targetReplicas + " replicas"));
        w.getContainerLogs().add(new LogRecord("INFO", "Horizontal pod scaling applied; replicas set to " + targetReplicas));

        if (persistentOom) {
            markPersistentOomAfterRemediation(w);
        }
    }

    /** Keeps a PERSISTENT_OOM fault active so verification deterministically reports FAILED. */
    private void markPersistentOomAfterRemediation(ClusterWorkload w) {
        w.setActiveFault("PERSISTENT_OOM");
        w.setPodPhase("OOMKilled");
        w.setReadyReplicas(0);
        w.setStatus("UNHEALTHY");
        w.setMemoryUsageMb(w.getMemoryLimitMb());
        w.setCpuPercent(91);
        w.setRestartCount(w.getRestartCount() + 3);
        w.getK8sEvents().add(new K8sEventRecord("Warning", "OOMKilled", "Container OOM-killed again after remediation attempt (memory limit still saturated)"));
        w.getContainerLogs().add(new LogRecord("ERROR", "Recovery failed: OutOfMemoryError reproduced after controlled remediation"));
    }

    /** Gathers fresh evidence bundle for an incident */
    public Map<String, Object> gatherEvidenceBundle(String serviceId) {
        ClusterWorkload w = workloads.get(serviceId);
        Map<String, Object> evidence = new HashMap<>();

        if (w == null) {
            evidence.put("kubernetes", Map.of("pods", Collections.emptyList()));
            evidence.put("events", Collections.emptyList());
            evidence.put("logs", Collections.emptyList());
            evidence.put("metrics", Map.of("summary", Collections.emptyList()));
            evidence.put("deployment", Collections.emptyMap());
            return evidence;
        }

        // 1. Pods
        Map<String, Object> pod = new HashMap<>();
        pod.put("name", w.getPodName());
        pod.put("phase", w.getPodPhase());
        pod.put("ready", w.getReadyReplicas() + "/" + w.getDesiredReplicas());
        pod.put("restarts", w.getRestartCount());
        pod.put("reason", w.getActiveFault().equals("NONE") ? "" : w.getActiveFault());
        evidence.put("kubernetes", Map.of("pods", List.of(pod)));

        // 2. Events (last 10)
        List<Map<String, Object>> events = new ArrayList<>();
        for (K8sEventRecord e : w.getK8sEvents()) {
            events.add(Map.of(
                    "time", e.getTime(),
                    "type", e.getType(),
                    "reason", e.getReason(),
                    "message", e.getMessage()
            ));
        }
        evidence.put("events", events);

        // 3. Logs (last 15)
        List<Map<String, Object>> logs = new ArrayList<>();
        for (LogRecord l : w.getContainerLogs()) {
            logs.add(Map.of(
                    "time", l.getTime(),
                    "level", l.getLevel(),
                    "message", l.getMessage()
            ));
        }
        evidence.put("logs", logs);

        // 4. Metrics
        List<Map<String, Object>> metricList = new ArrayList<>();
        metricList.add(Map.of(
                "name", "container_memory_usage_mb",
                "value", w.getMemoryUsageMb() + "MB / " + w.getMemoryLimitMb() + "MB",
                "state", w.getMemoryUsageMb() > 450 ? "CRITICAL" : "OK"
        ));
        metricList.add(Map.of(
                "name", "container_cpu_usage_pct",
                "value", w.getCpuPercent() + "%",
                "state", w.getCpuPercent() > 80 ? "CRITICAL" : "OK"
        ));
        metricList.add(Map.of(
                "name", "pod_restart_count",
                "value", String.valueOf(w.getRestartCount()),
                "state", w.getRestartCount() > 0 ? "WARNING" : "OK"
        ));
        evidence.put("metrics", Map.of("summary", metricList));

        // 5. Deployment
        evidence.put("deployment", Map.of(
                "name", w.getWorkloadName(),
                "image", w.getImage(),
                "revision", w.getDeploymentRevision(),
                "previousRevision", Math.max(1, w.getDeploymentRevision() - 1),
                "replicas", w.getDesiredReplicas(),
                "availableReplicas", w.getReadyReplicas(),
                "updatedAt", DateTimeFormatter.ISO_INSTANT.format(Instant.now())
        ));

        return evidence;
    }

    /** Post-action verification evaluating fresh operational evidence. */
    public Map<String, Object> verifyAction(String serviceId) {
        return verifyAction(serviceId, "AUTO");
    }

    /**
     * 3-valued post-action verification (SRS §14): SUCCESS, FAILED or INCONCLUSIVE.
     * `verifyMode` lets a live demo force the FAILED / INCONCLUSIVE branches
     * without hand-editing cluster state: AUTO | SIMULATE_FAILED | SIMULATE_INCONCLUSIVE.
     */
    public Map<String, Object> verifyAction(String serviceId, String verifyMode) {
        ClusterWorkload w = workloads.get(serviceId);
        String mode = (verifyMode != null) ? verifyMode.trim().toUpperCase() : "AUTO";

        String status;
        Map<String, String> checks = new HashMap<>();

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
        } else if (w == null) {
            status = "INCONCLUSIVE";
            checks.put("kubernetesHealth", "UNKNOWN");
            checks.put("deploymentState", "UNKNOWN");
            checks.put("applicationHealth", "UNKNOWN");
            checks.put("relevantMetrics", "UNAVAILABLE");
        } else {
            boolean healthy = "HEALTHY".equals(w.getStatus()) && w.getReadyReplicas() > 0;
            boolean observing = "DEGRADED".equals(w.getStatus()) && w.getReadyReplicas() > 0;
            if (healthy) {
                status = "SUCCESS";
                checks.put("kubernetesHealth", "HEALTHY");
                checks.put("deploymentState", "AVAILABLE");
                checks.put("applicationHealth", "HEALTHY");
                checks.put("relevantMetrics", "STABLE");
            } else if (observing) {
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

        Map<String, Object> result = new HashMap<>();
        result.put("verificationId", "verify-" + UUID.randomUUID().toString().substring(0, 8));
        result.put("status", status);
        result.put("checks", checks);
        result.put("source", "SIMULATOR");
        result.put("observedAt", java.time.Instant.now().toString());
        return result;
    }
}
