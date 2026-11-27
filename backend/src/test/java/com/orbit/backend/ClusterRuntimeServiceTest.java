package com.orbit.backend;

import com.orbit.backend.service.ClusterRuntimeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ClusterRuntimeServiceTest {

    private ClusterRuntimeService runtime;

    @BeforeEach
    void setUp() {
        runtime = new ClusterRuntimeService();
        runtime.registerWorkload("svc-orders", "orders-service", "orders-service", "orbit-demo",
                "orbit/orders-service:v1.0.0", 2);
    }

    @Test
    void initialWorkloadShouldBeHealthy() {
        ClusterRuntimeService.ClusterWorkload w = runtime.getWorkload("svc-orders");
        assertNotNull(w);
        assertEquals("HEALTHY", w.getStatus());
        assertEquals(2, w.getReadyReplicas());
        assertEquals("Running", w.getPodPhase());
    }

    @Test
    void simulatorHealthSnapshotIsExplicitlyLabeled() {
        var snapshot = runtime.getHealthSnapshot("svc-orders");

        assertEquals("HEALTHY", snapshot.status());
        assertEquals("SIMULATOR", snapshot.source());
        assertNotNull(snapshot.observedAt());
        assertEquals(2, snapshot.readyReplicas());
        assertEquals("simulated runtime state", snapshot.reason());
    }

    @Test
    void injectCrashLoopFaultMutatesTelemetry() {
        ClusterRuntimeService.ClusterWorkload w = runtime.injectFault("svc-orders", "CRASH_LOOP_BACKOFF");
        assertEquals("UNHEALTHY", w.getStatus());
        assertEquals("CrashLoopBackOff", w.getPodPhase());
        assertEquals(0, w.getReadyReplicas());
        assertTrue(w.getRestartCount() > 0);

        Map<String, Object> evidence = runtime.gatherEvidenceBundle("svc-orders");
        assertNotNull(evidence.get("kubernetes"));
        assertNotNull(evidence.get("events"));
        assertNotNull(evidence.get("logs"));
    }

    @Test
    void rollbackExecutionRestoresHealth() {
        runtime.injectFault("svc-orders", "CRASH_LOOP_BACKOFF");
        assertEquals("UNHEALTHY", runtime.getWorkload("svc-orders").getStatus());

        runtime.executeRollback("svc-orders", 1);
        ClusterRuntimeService.ClusterWorkload w = runtime.getWorkload("svc-orders");
        assertEquals("HEALTHY", w.getStatus());
        assertEquals("Running", w.getPodPhase());
        assertEquals(2, w.getReadyReplicas());

        Map<String, Object> verification = runtime.verifyAction("svc-orders");
        assertEquals("SUCCESS", verification.get("status"));
    }

    @Test
    void scaleExecutionUpdatesDesiredReplicas() {
        runtime.executeScale("svc-orders", 4);
        ClusterRuntimeService.ClusterWorkload w = runtime.getWorkload("svc-orders");
        assertEquals(4, w.getDesiredReplicas());
        assertEquals(4, w.getReadyReplicas());
        assertEquals("HEALTHY", w.getStatus());
    }

    @Test
    void verificationSupportsAllThreeOutcomes() {
        runtime.injectFault("svc-orders", "CRASH_LOOP_BACKOFF");
        runtime.executeRollback("svc-orders", 1);

        Map<String, Object> success = runtime.verifyAction("svc-orders");
        assertEquals("SUCCESS", success.get("status"));

        Map<String, Object> failed = runtime.verifyAction("svc-orders", "SIMULATE_FAILED");
        assertEquals("FAILED", failed.get("status"));

        Map<String, Object> inconclusive = runtime.verifyAction("svc-orders", "SIMULATE_INCONCLUSIVE");
        assertEquals("INCONCLUSIVE", inconclusive.get("status"));
        assertTrue(inconclusive.get("checks") instanceof Map);
    }

    @Test
    void persistentOomSurvivesRemediationAndVerifiesFailed() {
        runtime.injectFault("svc-orders", "PERSISTENT_OOM");
        runtime.executeRestart("svc-orders");

        ClusterRuntimeService.ClusterWorkload w = runtime.getWorkload("svc-orders");
        assertEquals("UNHEALTHY", w.getStatus());
        assertEquals("OOMKilled", w.getPodPhase());
        assertEquals("FAILED", runtime.verifyAction("svc-orders").get("status"));
    }
}
