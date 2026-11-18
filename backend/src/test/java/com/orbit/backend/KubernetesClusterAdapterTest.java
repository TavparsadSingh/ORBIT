package com.orbit.backend;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orbit.backend.dto.ApiException;
import com.orbit.backend.service.ClusterRuntimeService;
import com.orbit.backend.service.KubernetesClusterAdapter;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for the pluggable Kubernetes adapter. No live cluster is required:
 * the bounded {@code kubectl} seam is stubbed so both the reachable and the
 * unavailable cluster paths are deterministic.
 */
class KubernetesClusterAdapterTest {

    private static final String AVAILABLE_DEPLOYMENT_JSON = """
            {
              "metadata": {"name": "orders-service", "generation": 3},
              "spec": {"replicas": 2},
              "status": {
                "observedGeneration": 3,
                "replicas": 2,
                "updatedReplicas": 2,
                "availableReplicas": 2
              }
            }
            """;

    /** Simulates a reachable (or unreachable) cluster for the bounded command seam. */
    private static class StubAdapter extends KubernetesClusterAdapter {
        private final boolean available;
        private final String deploymentJson;
        private final List<List<String>> invocations = new CopyOnWriteArrayList<>();

        StubAdapter(boolean available) {
            this(available, AVAILABLE_DEPLOYMENT_JSON);
        }

        StubAdapter(boolean available, String deploymentJson) {
            super(new ObjectMapper());
            this.available = available;
            this.deploymentJson = deploymentJson;
        }

        @Override
        protected KubectlResult runKubectl(String... args) {
            invocations.add(List.of(args));
            if (!available) {
                return KubectlResult.failed("The connection to the server was refused");
            }
            if (args.length >= 2 && "get".equals(args[0]) && "deployment".equals(args[1])) {
                return KubectlResult.ok(deploymentJson);
            }
            return KubectlResult.ok("{\"kind\":\"Status\"}");
        }

        List<String> lastCommand() {
            return invocations.get(invocations.size() - 1);
        }
    }

    private StubAdapter newAdapter(boolean available) {
        return newAdapter(available, "svc-orders", "orders-service");
    }

    private StubAdapter newAdapter(boolean available, String serviceId, String workloadName) {
        StubAdapter adapter = new StubAdapter(available);
        adapter.registerWorkload(serviceId, workloadName, workloadName, "orbit-demo",
                "orbit/" + workloadName + ":v1.0.0", 2);
        return adapter;
    }

    @Test
    void testWorkloadRegistrationAndLookup() {
        ClusterRuntimeService.ClusterWorkload w = newAdapter(true).getWorkload("svc-orders");
        assertNotNull(w);
        assertEquals("orders-service", w.getServiceName());
        assertEquals("orders-service", w.getWorkloadName());
        assertEquals("orbit-demo", w.getNamespace());
        assertEquals(2, w.getDesiredReplicas());
    }

    @Test
    void testInjectFaultUpdatesShadowState() {
        ClusterRuntimeService.ClusterWorkload w = newAdapter(true).injectFault("svc-orders", "CRASH_LOOP_BACKOFF");
        assertNotNull(w);
        assertEquals("UNHEALTHY", w.getStatus());
        assertEquals("CrashLoopBackOff", w.getPodPhase());
        assertEquals(0, w.getReadyReplicas());
    }

    @Test
    void testScaleBoundsEnforcement() {
        StubAdapter adapter = newAdapter(true);
        assertThrows(IllegalArgumentException.class, () -> adapter.executeScale("svc-orders", 10));
        assertThrows(IllegalArgumentException.class, () -> adapter.executeScale("svc-orders", 0));

        assertDoesNotThrow(() -> adapter.executeScale("svc-orders", 3));
        assertEquals(3, adapter.getWorkload("svc-orders").getDesiredReplicas());
    }

    @Test
    void testControlledToolsUpdateStateWhenClusterReachable() {
        StubAdapter adapter = newAdapter(true);

        assertDoesNotThrow(() -> adapter.executeRestart("svc-orders"));
        assertEquals("HEALTHY", adapter.getWorkload("svc-orders").getStatus());

        assertDoesNotThrow(() -> adapter.executeRollback("svc-orders", 1));
        assertEquals(1, adapter.getWorkload("svc-orders").getDeploymentRevision());
    }

    @Test
    void testAllDemoWorkloadsResolveToExactDeploymentAndSelectorCommands() {
        String[][] workloads = {
                {"svc-orders", "orders-service"},
                {"svc-payments", "payments-service"},
                {"svc-inventory", "inventory-service"},
                {"svc-weather", "weather-service"}, // dynamically registered
        };

        for (String[] workload : workloads) {
            String serviceId = workload[0];
            String name = workload[1];
            StubAdapter adapter = newAdapter(true, serviceId, name);

            adapter.executeRestart(serviceId);
            assertEquals(List.of("rollout", "restart", "deployment/" + name, "-n", "orbit-demo"),
                    adapter.lastCommand(), name + " restart command");

            adapter.executeScale(serviceId, 3);
            assertEquals(List.of("scale", "deployment/" + name, "--replicas=3", "-n", "orbit-demo"),
                    adapter.lastCommand(), name + " scale command");

            adapter.executeRollback(serviceId, 1);
            assertEquals(List.of("rollout", "undo", "deployment/" + name, "--to-revision=1", "-n", "orbit-demo"),
                    adapter.lastCommand(), name + " rollback command");

            Map<String, Object> evidence = adapter.gatherEvidenceBundle(serviceId);
            assertEquals(List.of("get", "pods", "-l", "app=" + name, "-n", "orbit-demo", "-o", "json"),
                    adapter.lastCommand(), name + " pod query command");
            assertEquals("app=" + name,
                    ((Map<?, ?>) evidence.get("adapter")).get("podSelector"), name + " evidence selector");
        }
    }

    @Test
    void testWorkloadNameFallsBackToServiceName() {
        StubAdapter adapter = new StubAdapter(true);
        adapter.registerWorkload("svc-legacy", "legacy-service", null, "orbit-demo", "orbit/legacy:v1", 1);

        adapter.executeRestart("svc-legacy");
        assertEquals(List.of("rollout", "restart", "deployment/legacy-service", "-n", "orbit-demo"),
                adapter.lastCommand());
    }

    @Test
    void testControlledToolsFailClosedWithoutCluster() {
        StubAdapter adapter = newAdapter(false);
        adapter.injectFault("svc-orders", "CRASH_LOOP_BACKOFF");

        ApiException restart = assertThrows(ApiException.class, () -> adapter.executeRestart("svc-orders"));
        assertEquals("KUBERNETES_UNAVAILABLE", restart.getCode());
        assertEquals(503, restart.getStatus().value());

        ApiException scale = assertThrows(ApiException.class, () -> adapter.executeScale("svc-orders", 3));
        assertEquals("KUBERNETES_UNAVAILABLE", scale.getCode());

        // A failed command must not optimistically rewrite cluster state.
        assertEquals("UNHEALTHY", adapter.getWorkload("svc-orders").getStatus());
        assertEquals(2, adapter.getWorkload("svc-orders").getDesiredReplicas());
    }

    @Test
    void testEvidenceCollectionReportsClusterReachability() {
        Map<String, Object> reachable = newAdapter(true).gatherEvidenceBundle("svc-orders");
        assertNotNull(reachable);
        assertTrue(reachable.containsKey("kubernetes"));
        assertTrue(reachable.containsKey("events"));
        assertTrue(reachable.containsKey("rawPods"));
        assertTrue((Boolean) ((Map<?, ?>) reachable.get("adapter")).get("clusterReachable"));

        Map<String, Object> unreachable = newAdapter(false).gatherEvidenceBundle("svc-orders");
        assertFalse((Boolean) ((Map<?, ?>) unreachable.get("adapter")).get("clusterReachable"));
    }

    @Test
    void testVerificationIsFailClosedAndSupportsSimulationModes() {
        StubAdapter unavailable = newAdapter(false);
        assertEquals("INCONCLUSIVE", unavailable.verifyAction("svc-orders").get("status"));

        StubAdapter reachable = newAdapter(true);
        assertEquals("SUCCESS", reachable.verifyAction("svc-orders").get("status"));
        assertEquals("FAILED", reachable.verifyAction("svc-orders", "SIMULATE_FAILED").get("status"));
        assertEquals("INCONCLUSIVE", reachable.verifyAction("svc-orders", "SIMULATE_INCONCLUSIVE").get("status"));
    }

    @Test
    void testVerificationUsesLiveDeploymentGenerationAndReplicaCounts() {
        String rolloutInProgress = """
                {
                  "metadata": {"generation": 4},
                  "spec": {"replicas": 2},
                  "status": {"observedGeneration": 3, "replicas": 2, "updatedReplicas": 1, "availableReplicas": 1}
                }
                """;
        StubAdapter stale = new StubAdapter(true, rolloutInProgress);
        stale.registerWorkload("svc-progress", "orders-service", "orders-service", "orbit-demo",
                "orbit/orders-service:v1.0.0", 2);
        assertEquals("INCONCLUSIVE", stale.verifyAction("svc-progress").get("status"));

        String partiallyAvailable = """
                {
                  "metadata": {"generation": 3},
                  "spec": {"replicas": 2},
                  "status": {"observedGeneration": 3, "replicas": 2, "updatedReplicas": 1, "availableReplicas": 1}
                }
                """;
        StubAdapter partial = new StubAdapter(true, partiallyAvailable);
        partial.registerWorkload("svc-progress", "orders-service", "orders-service", "orbit-demo",
                "orbit/orders-service:v1.0.0", 2);
        assertEquals("INCONCLUSIVE", partial.verifyAction("svc-progress").get("status"));

        String unavailableReplicas = """
                {
                  "metadata": {"generation": 3},
                  "spec": {"replicas": 2},
                  "status": {"observedGeneration": 3, "replicas": 2, "updatedReplicas": 2, "availableReplicas": 0}
                }
                """;
        StubAdapter failed = new StubAdapter(true, unavailableReplicas);
        failed.registerWorkload("svc-progress", "orders-service", "orders-service", "orbit-demo",
                "orbit/orders-service:v1.0.0", 2);
        assertEquals("FAILED", failed.verifyAction("svc-progress").get("status"));
    }
}
