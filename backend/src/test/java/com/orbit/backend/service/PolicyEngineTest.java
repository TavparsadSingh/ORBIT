package com.orbit.backend.service;

import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for PolicyEngine targetRevision validation for ROLLBACK actions.
 */
class PolicyEngineTest {

    private final PolicyEngine policyEngine = new PolicyEngine();

    @Test
    void testRollbackValidTargetRevision() {
        // Given: Valid targetRevision (>= 1)
        Map<String, Object> params = Map.of("targetRevision", 3);

        // When: Policy is evaluated
        PolicyEngine.PolicyResult result = policyEngine.evaluatePolicy("ROLLBACK", params);

        // Then: Should pass
        assertEquals("PASSED", result.getResult());
        assertTrue(result.getReason().contains("target revision"));
        assertTrue(result.isApprovalRequired());
    }

    @Test
    void testRollbackTargetRevisionZero() {
        // Given: targetRevision = 0 (invalid, must be >= 1)
        Map<String, Object> params = Map.of("targetRevision", 0);

        // When: Policy is evaluated
        PolicyEngine.PolicyResult result = policyEngine.evaluatePolicy("ROLLBACK", params);

        // Then: Should be BLOCKED
        assertEquals("BLOCKED", result.getResult());
        assertTrue(result.getReason().contains("targetRevision"));
        assertTrue(result.getReason().contains(">= 1"));
    }

    @Test
    void testRollbackTargetRevisionNegative() {
        // Given: targetRevision = -1 (invalid)
        Map<String, Object> params = Map.of("targetRevision", -1);

        // When: Policy is evaluated
        PolicyEngine.PolicyResult result = policyEngine.evaluatePolicy("ROLLBACK", params);

        // Then: Should be BLOCKED
        assertEquals("BLOCKED", result.getResult());
        assertTrue(result.getReason().contains("targetRevision"));
    }

    @Test
    void testRollbackMissingTargetRevisionDefaultsTo1() {
        // Given: No targetRevision provided
        Map<String, Object> params = new HashMap<>();

        // When: Policy is evaluated
        PolicyEngine.PolicyResult result = policyEngine.evaluatePolicy("ROLLBACK", params);

        // Then: Should pass with default targetRevision = 1
        assertEquals("PASSED", result.getResult());
        assertTrue(result.getReason().contains("1"));
    }

    @Test
    void testRollbackTargetRevisionString() {
        // Given: targetRevision as String "2"
        Map<String, Object> params = Map.of("targetRevision", "2");

        // When: Policy is evaluated
        PolicyEngine.PolicyResult result = policyEngine.evaluatePolicy("ROLLBACK", params);

        // Then: Should pass
        assertEquals("PASSED", result.getResult());
        assertTrue(result.getReason().contains("2"));
    }

    @Test
    void testRollbackTargetRevisionNonNumeric() {
        // Given: targetRevision as non-numeric string
        Map<String, Object> params = Map.of("targetRevision", "abc");

        // When: Policy is evaluated
        PolicyEngine.PolicyResult result = policyEngine.evaluatePolicy("ROLLBACK", params);

        // Then: Should default to 1 and pass (parseInt fails, falls back to default)
        // Actually the current implementation catches NumberFormatException and defaults
        assertEquals("PASSED", result.getResult());
    }

    @Test
    void testScaleBoundsEnforcement() {
        // Valid scale (1-5)
        assertEquals("PASSED", policyEngine.evaluatePolicy("SCALE", Map.of("replicas", 3)).getResult());
        assertEquals("PASSED", policyEngine.evaluatePolicy("SCALE", Map.of("replicas", 1)).getResult());
        assertEquals("PASSED", policyEngine.evaluatePolicy("SCALE", Map.of("replicas", 5)).getResult());

        // Invalid scale (> 5)
        assertEquals("BLOCKED", policyEngine.evaluatePolicy("SCALE", Map.of("replicas", 10)).getResult());
        assertEquals("BLOCKED", policyEngine.evaluatePolicy("SCALE", Map.of("replicas", 6)).getResult());

        // Invalid scale (< 1)
        assertEquals("BLOCKED", policyEngine.evaluatePolicy("SCALE", Map.of("replicas", 0)).getResult());
        assertEquals("BLOCKED", policyEngine.evaluatePolicy("SCALE", Map.of("replicas", -1)).getResult());
    }

    @Test
    void testRestartAlwaysPasses() {
        assertEquals("PASSED", policyEngine.evaluatePolicy("RESTART", Collections.emptyMap()).getResult());
    }

    @Test
    void testUnsupportedToolBlocked() {
        assertEquals("BLOCKED", policyEngine.evaluatePolicy("DELETE", Collections.emptyMap()).getResult());
        assertEquals("BLOCKED", policyEngine.evaluatePolicy("CREATE_DEPLOYMENT", Collections.emptyMap()).getResult());
        assertEquals("BLOCKED", policyEngine.evaluatePolicy("ARBITRARY_KUBECTL", Collections.emptyMap()).getResult());
    }

    @Test
    void testNormalizedToolNames() {
        // Various case/underscore formats should be normalized
        assertEquals("PASSED", policyEngine.evaluatePolicy("scale_service", Map.of("replicas", 3)).getResult());
        assertEquals("PASSED", policyEngine.evaluatePolicy("SCALE_SERVICE", Map.of("replicas", 3)).getResult());
        assertEquals("PASSED", policyEngine.evaluatePolicy("rollback_deployment", Map.of("targetRevision", 1)).getResult());
        assertEquals("PASSED", policyEngine.evaluatePolicy("RESTART_SERVICE", Collections.emptyMap()).getResult());
    }
}