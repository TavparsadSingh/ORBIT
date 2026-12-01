package com.orbit.backend;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.orbit.backend.dto.ApiException;
import com.orbit.backend.service.ClusterRuntimeService;
import com.orbit.backend.service.KubernetesClusterAdapter;
import com.orbit.backend.service.ServiceHealthSnapshot;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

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

    private static final String PODS_JSON = """
            {
              "items": [
                {
                  "metadata": {"name": "orders-service-abc123", "namespace": "orbit-demo"},
                  "status": {
                    "phase": "Running",
                    "startTime": "2026-01-01T00:00:00Z",
                    "containerStatuses": [
                      {"name": "orders", "ready": true, "restartCount": 0, "state": {"running": {"startedAt": "2026-01-01T00:00:00Z"}}}
                    ],
                    "conditions": [
                      {"type": "Ready", "status": "True", "reason": "PodReady", "message": ""}
                    ]
                  }
                }
              ]
            }
            """;

    private static final String PODS_JSON_WITH_RESTARTS = """
            {
              "items": [
                {
                  "metadata": {"name": "orders-service-abc123", "namespace": "orbit-demo"},
                  "status": {
                    "phase": "Running",
                    "startTime": "2026-01-01T00:00:00Z",
                    "containerStatuses": [
                      {"name": "orders", "ready": true, "restartCount": 2, "state": {"running": {"startedAt": "2026-01-01T01:00:00Z"}}}
                    ],
                    "conditions": [
                      {"type": "Ready", "status": "True", "reason": "PodReady", "message": ""}
                    ]
                  }
                }
              ]
            }
            """;

    private static final String EVENTS_JSON = """
            {
              "items": [
                {"lastTimestamp": "2026-01-01T00:05:00Z", "type": "Normal", "reason": "Scheduled", "message": "Successfully assigned", "involvedObject": {"kind": "Pod", "name": "orders-service-abc123"}},
                {"lastTimestamp": "2026-01-01T00:06:00Z", "type": "Normal", "reason": "Pulled", "message": "Container image pulled", "involvedObject": {"kind": "Pod", "name": "orders-service-abc123"}}
              ]
            }
            """;

    private static final String ROLLOUT_HISTORY_TEXT = """
            REVISION  CHANGE-CAUSE
            1         <none>
            2         kubectl rollout restart deployment/orders-service
            3         kubectl set image deployment/orders-service orders=orbit/orders-service:v2
            """;

    private static final String HEALTH_LIST_JSON = """
            {
              "kind": "List",
              "items": [
                {
                  "kind": "Deployment",
                  "metadata": {"name": "orders-service", "namespace": "orbit-demo", "generation": 3},
                  "spec": {"replicas": 2},
                  "status": {"observedGeneration": 3, "availableReplicas": 2}
                },
                {
                  "kind": "Pod",
                  "metadata": {"name": "orders-service-a", "namespace": "orbit-demo", "labels": {"app": "orders-service"}},
                  "status": {"conditions": [{"type": "Ready", "status": "True"}], "containerStatuses": [{"name": "orders", "ready": true, "restartCount": 1}]}
                },
                {
                  "kind": "Pod",
                  "metadata": {"name": "orders-service-b", "namespace": "orbit-demo", "labels": {"app": "orders-service"}},
                  "status": {"conditions": [{"type": "Ready", "status": "True"}], "containerStatuses": [{"name": "orders", "ready": true, "restartCount": 0}]}
                }
              ]
            }
            """;

    /** Simulates a reachable (or unreachable) cluster for the bounded command seam. */
    private static class StubAdapter extends KubernetesClusterAdapter {
        private final boolean available;
        private final String deploymentJson;
        private final String podsJson;
        private final String eventsJson;
        private final String rolloutHistoryText;
        private final List<List<String>> invocations = new CopyOnWriteArrayList<>();
        private String healthJson = HEALTH_LIST_JSON;
        private CountDownLatch healthCommandStarted;
        private CountDownLatch healthCommandRelease;

        StubAdapter(boolean available) {
            this(available, AVAILABLE_DEPLOYMENT_JSON);
        }

        StubAdapter(boolean available, String deploymentJson) {
            this(available, deploymentJson, PODS_JSON, EVENTS_JSON, ROLLOUT_HISTORY_TEXT);
        }

        StubAdapter(boolean available, String deploymentJson, String podsJson,
                    String eventsJson, String rolloutHistoryText) {
            super(new ObjectMapper());
            this.available = available;
            this.deploymentJson = deploymentJson;
            this.podsJson = podsJson;
            this.eventsJson = eventsJson;
            this.rolloutHistoryText = rolloutHistoryText;
        }

        @Override
        protected KubectlResult runKubectl(String... args) {
            invocations.add(List.of(args));
            if (!available) {
                return KubectlResult.failed("The connection to the server was refused");
            }
            if (args.length >= 2 && "get".equals(args[0]) && "deployment,pods".equals(args[1])) {
                if (healthCommandStarted != null && healthCommandRelease != null) {
                    healthCommandStarted.countDown();
                    try {
                        healthCommandRelease.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return KubectlResult.failed("health read interrupted");
                    }
                }
                return KubectlResult.ok(healthJson);
            }
            // deployment get (for verification)
            if (args.length >= 2 && "get".equals(args[0]) && "deployment".equals(args[1])) {
                return KubectlResult.ok(deploymentJson);
            }
            // pods get (for evidence and verification)
            if (args.length >= 2 && "get".equals(args[0]) && "pods".equals(args[1])) {
                return KubectlResult.ok(podsJson);
            }
            // events get
            if (args.length >= 2 && "get".equals(args[0]) && "events".equals(args[1])) {
                return KubectlResult.ok(eventsJson);
            }
            // logs (current and --previous)
            if (args.length >= 2 && "logs".equals(args[0])) {
                return KubectlResult.ok("2026-01-01 INFO Application started\n2026-01-01 INFO Ready to serve");
            }
            // rollout history
            if (args.length >= 3 && "rollout".equals(args[0]) && "history".equals(args[1])) {
                return KubectlResult.ok(rolloutHistoryText);
            }
            return KubectlResult.ok("{\"kind\":\"Status\"}");
        }

        List<String> lastCommand() {
            return invocations.get(invocations.size() - 1);
        }

        List<List<String>> allInvocations() {
            return invocations;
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
            // Verify pod query command was invoked (not necessarily last)
            List<List<String>> invocations = adapter.allInvocations();
            boolean podQueryFound = invocations.stream()
                    .anyMatch(cmd -> cmd.size() >= 7
                            && "get".equals(cmd.get(0))
                            && "pods".equals(cmd.get(1))
                            && "-l".equals(cmd.get(2))
                            && ("app=" + name).equals(cmd.get(3))
                            && "-n".equals(cmd.get(4))
                            && "orbit-demo".equals(cmd.get(5))
                            && "-o".equals(cmd.get(6))
                            && "json".equals(cmd.get(7)));
            assertTrue(podQueryFound, name + " pod query command not found in invocations: " + invocations);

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
    void testEvidenceBundleContainsRealPodData() {
        StubAdapter adapter = newAdapter(true);
        Map<String, Object> evidence = adapter.gatherEvidenceBundle("svc-orders");

        // Verify kubernetes.pods structure
        Map<String, Object> k8s = (Map<String, Object>) evidence.get("kubernetes");
        assertNotNull(k8s);
        List<Map<String, Object>> pods = (List<Map<String, Object>>) k8s.get("pods");
        assertNotNull(pods);
        assertFalse(pods.isEmpty());
        Map<String, Object> pod = pods.get(0);
        assertEquals("orders-service-abc123", pod.get("name"));
        assertEquals("Running", pod.get("phase"));
        assertEquals(0, pod.get("restarts"));
        assertNotNull(pod.get("containers"));
        assertNotNull(pod.get("conditions"));
    }

    @Test
    void testEvidenceBundleContainsEvents() {
        StubAdapter adapter = newAdapter(true);
        Map<String, Object> evidence = adapter.gatherEvidenceBundle("svc-orders");

        List<Map<String, Object>> events = (List<Map<String, Object>>) evidence.get("events");
        assertNotNull(events);
        assertFalse(events.isEmpty());
        Map<String, Object> event = events.get(0);
        assertNotNull(event.get("time"));
        assertNotNull(event.get("type"));
        assertNotNull(event.get("reason"));
        assertNotNull(event.get("message"));
        assertNotNull(event.get("involvedKind"));
        assertNotNull(event.get("involvedName"));
    }

    @Test
    void testEvidenceBundleContainsLogs() {
        StubAdapter adapter = newAdapter(true);
        Map<String, Object> evidence = adapter.gatherEvidenceBundle("svc-orders");

        List<Map<String, Object>> logs = (List<Map<String, Object>>) evidence.get("logs");
        assertNotNull(logs);
        assertFalse(logs.isEmpty());
        // Should have at least current logs
        Map<String, Object> log = logs.get(0);
        assertEquals(false, log.get("previous"));
        assertEquals("INFO", log.get("level"));
        assertNotNull(log.get("message"));
    }

    @Test
    void testEvidenceBundleContainsPreviousLogsWhenRestarts() {
        // Use PODS_JSON_WITH_RESTARTS which has restartCount=2
        StubAdapter adapter = new StubAdapter(true, AVAILABLE_DEPLOYMENT_JSON,
                PODS_JSON_WITH_RESTARTS, EVENTS_JSON, ROLLOUT_HISTORY_TEXT);
        adapter.registerWorkload("svc-orders", "orders-service", "orders-service", "orbit-demo",
                "orbit/orders-service:v1.0.0", 2);
        Map<String, Object> evidence = adapter.gatherEvidenceBundle("svc-orders");

        List<Map<String, Object>> logs = (List<Map<String, Object>>) evidence.get("logs");
        assertNotNull(logs);
        // Should have current + previous logs (2 entries)
        assertTrue(logs.size() >= 2, "Expected current and previous logs");
        boolean hasPrevious = logs.stream().anyMatch(l -> Boolean.TRUE.equals(l.get("previous")));
        assertTrue(hasPrevious, "Expected previous logs entry when restarts > 0");
    }

    @Test
    void testEvidenceBundleContainsRolloutHistory() {
        StubAdapter adapter = newAdapter(true);
        Map<String, Object> evidence = adapter.gatherEvidenceBundle("svc-orders");

        List<Map<String, Object>> rolloutHistory = (List<Map<String, Object>>) evidence.get("rolloutHistory");
        assertNotNull(rolloutHistory);
        assertFalse(rolloutHistory.isEmpty());
        Map<String, Object> rev = rolloutHistory.get(0);
        assertNotNull(rev.get("revision"));
        assertNotNull(rev.get("changeCause"));
    }

    @Test
    void testEvidenceBundleIncludesAdapterMetadata() {
        StubAdapter adapter = newAdapter(true);
        Map<String, Object> evidence = adapter.gatherEvidenceBundle("svc-orders");

        Map<String, Object> adapterMeta = (Map<String, Object>) evidence.get("adapter");
        assertNotNull(adapterMeta);
        assertEquals("orbit-demo", adapterMeta.get("namespace"));
        assertEquals("orders-service", adapterMeta.get("deployment"));
        assertEquals("app=orders-service", adapterMeta.get("podSelector"));
        assertTrue((Boolean) adapterMeta.get("clusterReachable"));
        assertEquals("KubernetesClusterAdapter", adapterMeta.get("runtime"));
        assertEquals("http://localhost:9090", adapterMeta.get("prometheusUrl"));
    }

    @Test
    void testEvidenceBundleContainsDeploymentSummary() {
        StubAdapter adapter = newAdapter(true);
        Map<String, Object> evidence = adapter.gatherEvidenceBundle("svc-orders");

        Map<String, Object> deployment = (Map<String, Object>) evidence.get("deployment");
        assertNotNull(deployment);
        assertEquals("orders-service", deployment.get("name"));
        assertEquals("orbit-demo", deployment.get("namespace"));
        assertEquals(2, deployment.get("replicas"));
        assertEquals(2, deployment.get("availableReplicas"));
    }

    @Test
    void testEvidenceBundleHasWarningsWhenUnreachable() {
        StubAdapter adapter = newAdapter(false);
        Map<String, Object> evidence = adapter.gatherEvidenceBundle("svc-orders");

        assertTrue(evidence.containsKey("evidenceWarnings"));
        List<String> warnings = (List<String>) evidence.get("evidenceWarnings");
        assertFalse(warnings.isEmpty());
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
    void testVerificationChecksPodReadiness() {
        // When pods are ready (from PODS_JSON), verification should be SUCCESS
        StubAdapter reachable = newAdapter(true);
        Map<String, Object> result = reachable.verifyAction("svc-orders");
        assertEquals("SUCCESS", result.get("status"));
        // Should have checked pod readiness via pods get (not pods/exec)
        List<List<String>> invocations = reachable.allInvocations();
        boolean podReadinessCheckFound = invocations.stream()
                .anyMatch(cmd -> cmd.size() >= 7
                        && "get".equals(cmd.get(0))
                        && "pods".equals(cmd.get(1))
                        && "-l".equals(cmd.get(2))
                        && "app=orders-service".equals(cmd.get(3))
                        && "-n".equals(cmd.get(4))
                        && "orbit-demo".equals(cmd.get(5))
                        && "-o".equals(cmd.get(6))
                        && "json".equals(cmd.get(7)));
        assertTrue(podReadinessCheckFound, "Pod readiness check not found in invocations: " + invocations);
    }

    @Test
    void testVerificationReturnsInconclusiveWhenPodsNotReady() {
        // Pods JSON with Ready condition False
        String podsNotReadyJson = """
                {
                  "items": [
                    {
                      "metadata": {"name": "orders-service-abc123"},
                      "status": {
                        "phase": "Running",
                        "containerStatuses": [
                          {"name": "orders", "ready": false, "restartCount": 0, "state": {"waiting": {"reason": "CrashLoopBackOff"}}}
                        ],
                        "conditions": [
                          {"type": "Ready", "status": "False", "reason": "ContainersNotReady", "message": ""}
                        ]
                      }
                    }
                  ]
                }
                """;
        StubAdapter adapter = new StubAdapter(true, AVAILABLE_DEPLOYMENT_JSON,
                podsNotReadyJson, EVENTS_JSON, ROLLOUT_HISTORY_TEXT);
        adapter.registerWorkload("svc-orders", "orders-service", "orders-service", "orbit-demo",
                "orbit/orders-service:v1.0.0", 2);

        Map<String, Object> result = adapter.verifyAction("svc-orders");
        // Deployment is fully available but pods not ready -> INCONCLUSIVE
        assertEquals("INCONCLUSIVE", result.get("status"));
        assertEquals("PODS_NOT_READY", ((Map<?, ?>) result.get("checks")).get("deploymentState"));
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

    @Test
    void healthSnapshotUsesFreshKubernetesObservationAndDoesNotInventMetrics() throws Exception {
        StubAdapter adapter = newAdapter(true);

        ServiceHealthSnapshot snapshot = awaitSnapshot(adapter);

        assertEquals("HEALTHY", snapshot.status());
        assertEquals("KUBERNETES", snapshot.source());
        assertNotNull(snapshot.observedAt());
        assertEquals(2, snapshot.desiredReplicas());
        assertEquals(2, snapshot.readyReplicas());
        assertEquals(1, snapshot.restartCount());
        assertNull(snapshot.cpuPercent());
        assertNull(snapshot.memoryUsageMb());
        assertEquals(1, adapter.allInvocations().stream()
                .filter(args -> args.size() > 1 && "deployment,pods".equals(args.get(1))).count());
    }

    @Test
    void healthSnapshotFailsClosedForMalformedResponse() throws Exception {
        StubAdapter adapter = newAdapter(true);
        adapter.healthJson = "{malformed";

        ServiceHealthSnapshot snapshot = awaitSnapshot(adapter);

        assertEquals("UNKNOWN", snapshot.status());
        assertEquals("KUBERNETES", snapshot.source());
        assertNull(snapshot.observedAt());
        assertEquals(1, adapter.allInvocations().stream()
                .filter(args -> args.size() > 1 && "deployment,pods".equals(args.get(1))).count());
    }

    @Test
    void healthSnapshotRetriesMalformedResponseAfterAttemptCooldown() throws Exception {
        StubAdapter adapter = newAdapter(true);
        adapter.healthJson = "{malformed";

        ServiceHealthSnapshot failed = awaitSnapshot(adapter);

        assertEquals("UNKNOWN", failed.status());
        assertNull(failed.observedAt());
        assertEquals(1, healthReadCount(adapter));

        adapter.healthJson = HEALTH_LIST_JSON;
        Thread.sleep(3_050);

        ServiceHealthSnapshot recovered = awaitSnapshot(adapter);

        assertEquals("HEALTHY", recovered.status());
        assertNotNull(recovered.observedAt());
        assertEquals(2, healthReadCount(adapter));
    }

    @Test
    void freshCachedHealthDoesNotExposeRefreshProgressAsUnavailableReason() throws Exception {
        StubAdapter adapter = newAdapter(true);
        ServiceHealthSnapshot observed = awaitSnapshot(adapter);
        assertEquals("HEALTHY", observed.status());
        assertNull(observed.reason());

        Thread.sleep(3_050);
        ServiceHealthSnapshot refreshing = adapter.getHealthSnapshot("svc-orders");

        assertEquals("HEALTHY", refreshing.status());
        assertNotNull(refreshing.observedAt());
        assertFalse(refreshing.stale());
        assertNull(refreshing.reason());
    }

    private long healthReadCount(StubAdapter adapter) {
        return adapter.allInvocations().stream()
                .filter(args -> args.size() > 1 && "deployment,pods".equals(args.get(1))).count();
    }

    @Test
    void healthRegistrationAcceptsAnyValidNamespace() {
        StubAdapter adapter = new StubAdapter(true);

        // Should not throw - adapter now accepts any valid Kubernetes namespace
        adapter.registerWorkload("svc-outside", "outside", "outside", "default", "orbit/outside:v1", 1);
        adapter.registerWorkload("svc-production", "production", "production", "production", "orbit/prod:v1", 1);
        adapter.registerWorkload("svc-staging", "staging", "staging", "staging", "orbit/staging:v1", 1);

        ClusterRuntimeService.ClusterWorkload w1 = adapter.getWorkload("svc-outside");
        ClusterRuntimeService.ClusterWorkload w2 = adapter.getWorkload("svc-production");
        ClusterRuntimeService.ClusterWorkload w3 = adapter.getWorkload("svc-staging");

        assertNotNull(w1);
        assertNotNull(w2);
        assertNotNull(w3);
        assertEquals("default", w1.getNamespace());
        assertEquals("production", w2.getNamespace());
        assertEquals("staging", w3.getNamespace());
    }

    @Test
    void healthRefreshCoalescesSameServiceAndCapsWorkersWithoutQueueing() throws Exception {
        StubAdapter adapter = new StubAdapter(true);
        adapter.healthCommandStarted = new CountDownLatch(4);
        adapter.healthCommandRelease = new CountDownLatch(1);
        for (int i = 0; i < 5; i++) {
            adapter.registerWorkload("svc-" + i, "service-" + i, "service-" + i,
                    "orbit-demo", "orbit/service:v1", 1);
        }

        adapter.getHealthSnapshot("svc-0");
        adapter.getHealthSnapshot("svc-0");
        for (int i = 1; i < 5; i++) {
            adapter.getHealthSnapshot("svc-" + i);
        }

        assertTrue(adapter.healthCommandStarted.await(2, TimeUnit.SECONDS));
        assertEquals(4, adapter.allInvocations().stream()
                .filter(args -> args.size() > 1 && "deployment,pods".equals(args.get(1))).count());
        assertEquals("health refresh capacity reached", adapter.getHealthSnapshot("svc-4").reason());
        adapter.healthCommandRelease.countDown();
    }

    private ServiceHealthSnapshot awaitSnapshot(StubAdapter adapter) throws InterruptedException {
        adapter.getHealthSnapshot("svc-orders");
        for (int attempt = 0; attempt < 100; attempt++) {
            Thread.sleep(10);
            ServiceHealthSnapshot snapshot = adapter.getHealthSnapshot("svc-orders");
            if (snapshot.observedAt() != null) {
                return snapshot;
            }
        }
        return adapter.getHealthSnapshot("svc-orders");
    }
}
