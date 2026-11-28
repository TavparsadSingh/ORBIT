package com.orbit.backend.service;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Pluggable cluster execution and evidence collection interface.
 * Implemented by:
 * - {@link ClusterRuntimeService} / SimulatedClusterRuntime: in-JVM stateful simulation for testing and demos
 * - {@link KubernetesClusterAdapter}: real Kubernetes controller invoking bounded kubectl/API in orbit-demo
 */
public interface ClusterRuntime {

    record RollbackHistory(int currentRevision, Set<Integer> availableRevisions) {
        public RollbackHistory {
            availableRevisions = Set.copyOf(availableRevisions);
        }
    }

    record WorkloadRegistration(
            String serviceId,
            String serviceName,
            String targetId,
            String contextName,
            String credentialRef,
            Set<String> namespaces,
            String namespace,
            String workloadKind,
            String workloadName,
            Map<String, String> selector,
            String shadowReason,
            int shadowTtlMinutes) {}

    Collection<ClusterRuntimeService.ClusterWorkload> getAllWorkloads();

    ClusterRuntimeService.ClusterWorkload getWorkload(String serviceId);

    /** Returns current health from the selected runtime, never persisted registration status. */
    ServiceHealthSnapshot getHealthSnapshot(String serviceId);

    /** Freshly observed revision history; empty means history could not be verified. */
    default Optional<RollbackHistory> getRollbackHistory(String serviceId) {
        return Optional.empty();
    }

    /**
     * Registers a workload ORBIT may operate on.
     * {@code workloadName} is the Kubernetes object name (Deployment and app label); when blank it falls back to {@code serviceName}.
     */
    void registerWorkload(String serviceId, String serviceName, String workloadName,
                          String namespace, String image, int desiredReplicas);

    ClusterRuntimeService.ClusterWorkload injectFault(String serviceId, String faultType);

    void executeRestart(String serviceId);

    void executeRollback(String serviceId, int targetRevision);

    void executeScale(String serviceId, int targetReplicas);

    Map<String, Object> gatherEvidenceBundle(String serviceId);

    Map<String, Object> verifyAction(String serviceId);

    Map<String, Object> verifyAction(String serviceId, String verifyMode);
}