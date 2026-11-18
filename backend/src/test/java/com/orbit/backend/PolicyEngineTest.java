package com.orbit.backend;

import com.orbit.backend.service.PolicyEngine;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PolicyEngineTest {

    private PolicyEngine policyEngine;

    @BeforeEach
    void setUp() {
        policyEngine = new PolicyEngine();
    }

    @Test
    void scaleServiceWithinSafeBoundsShouldPass() {
        PolicyEngine.PolicyResult result = policyEngine.evaluatePolicy("scale_service", Map.of("replicas", 3));
        assertEquals("PASSED", result.getResult());
        assertTrue(result.isApprovalRequired());
        assertTrue(result.getReason().contains("bounded parameter"));
    }

    @Test
    void scaleServiceExceedingFiveReplicasShouldBeBlocked() {
        PolicyEngine.PolicyResult result = policyEngine.evaluatePolicy("scale_service", Map.of("replicas", 25));
        assertEquals("BLOCKED", result.getResult());
        assertTrue(result.isApprovalRequired());
        assertTrue(result.getReason().contains("exceeds maximum allowable threshold"));
    }

    @Test
    void scaleServiceWithZeroReplicasShouldBeBlocked() {
        PolicyEngine.PolicyResult result = policyEngine.evaluatePolicy("scale_service", Map.of("replicas", 0));
        assertEquals("BLOCKED", result.getResult());
        assertTrue(result.getReason().contains("minimum 1"));
    }

    @Test
    void rollbackDeploymentShouldPassWithHumanApproval() {
        PolicyEngine.PolicyResult result = policyEngine.evaluatePolicy("rollback_deployment", Map.of("targetRevision", 1));
        assertEquals("PASSED", result.getResult());
        assertTrue(result.isApprovalRequired());
    }

    @Test
    void restartServiceShouldPassWithHumanApproval() {
        PolicyEngine.PolicyResult result = policyEngine.evaluatePolicy("restart_service", Map.of());
        assertEquals("PASSED", result.getResult());
        assertTrue(result.isApprovalRequired());
    }

    @Test
    void arbitraryOrDestructiveActionShouldBeBlocked() {
        PolicyEngine.PolicyResult result = policyEngine.evaluatePolicy("delete_namespace", Map.of());
        assertEquals("BLOCKED", result.getResult());
        assertTrue(result.getReason().contains("not present in the allow-listed tools"));
    }
}
