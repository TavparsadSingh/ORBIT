package com.orbit.backend;

import com.orbit.backend.dto.ApiException;
import com.orbit.backend.service.ClusterRuntimeService;
import com.orbit.backend.service.KubernetesClusterAdapter;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for the pluggable Kubernetes adapter. No live cluster is required:
 * the bounded {@code kubectl} seam is stubbed so both the reachable and the
 * unavailable cluster paths are deterministic.
 */
class KubernetesClusterAdapterTest {

    /** Simulates a reachable (or unreachable) cluster for the bounded command seam. */
    private static class StubAdapter extends KubernetesClusterAdapter {
        private final boolean available;

        StubAdapter(boolean available) {
            this.available = available;
        }

        @Override
        protected KubectlResult runKubectl(String... args) {
            return available
                    ? KubectlResult.ok("{\"kind\":\"Deployment\"}")
                    : KubectlResult.failed("The connection to the server was refused");
        }
    }

    private StubAdapter newAdapter(boolean available) {
        StubAdapter adapter = new StubAdapter(available);
        adapter.registerWorkload("svc-orders", "orders-service", "orbit-demo", "orbit/orders-service:v1.0.0", 2);
        return adapter;
    }

    @Test
    void testWorkloadRegistrationAndLookup() {
        ClusterRuntimeService.ClusterWorkload w = newAdapter(true).getWorkload("svc-orders");
        assertNotNull(w);
        assertEquals("orders-service", w.getServiceName());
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
}
