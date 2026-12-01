package com.orbit.backend.service;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Pluggable cluster execution and evidence collection interface.
 * Implemented by:
 * - {@link ClusterRuntimeService}: in-JVM stateful simulation for testing and demos
 * - {@link KubernetesClusterAdapter}: explicit target/context/namespace kubectl adapter
 */
public interface ClusterRuntime {

    record RollbackHistory(int currentRevision, Set<Integer> availableRevisions) {
        public RollbackHistory {
            availableRevisions = Set.copyOf(availableRevisions);
        }
    }

    /**
     * Complete identity ORBIT is allowed to operate on. {@code contextName} and
     * {@code credentialRef} identify deployment configuration; the kubeconfig
     * path itself is resolved by the adapter and never stored here.
     */
    record WorkloadRegistration(
            String serviceId,
            String serviceName,
            String clusterTargetId,
            String contextName,
            String credentialRef,
            Set<String> allowedNamespaces,
            String namespace,
            String workloadKind,
            String workloadName,
            Map<String, String> selector,
            String image,
            int desiredReplicas) {

        public WorkloadRegistration {
            allowedNamespaces = allowedNamespaces == null ? Set.of() : Set.copyOf(allowedNamespaces);
            selector = selector == null ? Map.of() : Map.copyOf(selector);
        }
    }

    Collection<ClusterRuntimeService.ClusterWorkload> getAllWorkloads();

    ClusterRuntimeService.ClusterWorkload getWorkload(String serviceId);

    /** Returns current health from the selected runtime, never persisted registration status. */
    ServiceHealthSnapshot getHealthSnapshot(String serviceId);

    /** Freshly observed revision history; empty means history could not be verified. */
    default Optional<RollbackHistory> getRollbackHistory(String serviceId) {
        return Optional.empty();
    }

    /** Registers a fully identified workload ORBIT may observe or operate on. */
    void registerWorkload(WorkloadRegistration registration);

    /**
     * Backward-compatible registration without an explicit target. Live adapters
     * must reject it; the simulator accepts it for deterministic unit tests.
     */
    default void registerWorkload(String serviceId, String serviceName, String workloadName,
                                  String namespace, String image, int desiredReplicas) {
        registerWorkload(new WorkloadRegistration(
                serviceId, serviceName, null, null, null, Set.of(), namespace,
                "Deployment", workloadName,
                Map.of("app", workloadName == null ? serviceName : workloadName),
                image, desiredReplicas));
    }

    /**
     * Bounded live read-only verification before a service is persisted. Live
     * adapters must reject a missing/ambiguous Deployment or selector mismatch.
     */
    default void validateWorkload(WorkloadRegistration registration) {
        // Simulator: no live cluster exists, so it cannot claim verification.
    }

    /**
     * Re-reads live workload identity before execution. Returns false when the
     * identity cannot be confirmed; callers must fail closed.
     */
    default boolean confirmWorkloadIdentity(WorkloadRegistration registration) {
        return true;
    }

    ClusterRuntimeService.ClusterWorkload injectFault(String serviceId, String faultType);

    void executeRestart(String serviceId);

    void executeRollback(String serviceId, int targetRevision);

    void executeScale(String serviceId, int targetReplicas);

    Map<String, Object> gatherEvidenceBundle(String serviceId);

    Map<String, Object> verifyAction(String serviceId);

    Map<String, Object> verifyAction(String serviceId, String verifyMode);
}
