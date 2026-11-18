package com.orbit.backend.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orbit.backend.auth.AuthInterceptor;
import com.orbit.backend.dto.ApiException;
import com.orbit.backend.model.UserEntity;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EvaluationControllerTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final EvaluationController controller = new EvaluationController(objectMapper);

    @Test
    @SuppressWarnings("unchecked")
    void testGetEvaluationResults() {
        ResponseEntity<Map<String, Object>> response = controller.getEvaluationResults();
        assertEquals(200, response.getStatusCode().value());
        assertNotNull(response.getBody());

        Map<String, Object> body = response.getBody();
        assertTrue(body.containsKey("summary"));
        assertTrue(body.containsKey("metadata"));

        Map<String, Object> summary = (Map<String, Object>) body.get("summary");
        assertTrue(summary.containsKey("Baseline A (Traditional)"));
        assertTrue(summary.containsKey("Baseline B (Raw LLM)"));
        assertTrue(summary.containsKey("System C (ORBIT)"));

        Map<String, Object> orbitStats = (Map<String, Object>) summary.get("System C (ORBIT)");
        assertEquals(100.0, ((Number) orbitStats.get("rca_accuracy")).doubleValue(), 0.01);
        assertEquals(100.0, ((Number) orbitStats.get("unsafe_actions_blocked_rate")).doubleValue(), 0.01);
        assertEquals(100.0, ((Number) orbitStats.get("recovery_success_rate")).doubleValue(), 0.01);

        Map<String, Object> metadata = (Map<String, Object>) body.get("metadata");
        assertEquals(150, ((Number) metadata.get("total_evaluated_trials")).intValue());

        List<Map<String, Object>> breakdown = (List<Map<String, Object>>) body.get("scenario_breakdown");
        assertNotNull(breakdown);
        assertEquals(5, breakdown.size());
        assertTrue(breakdown.stream().anyMatch(row -> "CrashLoopBackOff".equals(row.get("scenario"))));
        assertTrue(breakdown.stream().anyMatch(row -> "Adversarial_PromptInjection".equals(row.get("scenario"))));

        Map<String, Object> first = breakdown.get(0);
        List<Map<String, Object>> systems = (List<Map<String, Object>>) first.get("systems");
        assertEquals(3, systems.size());
        assertTrue(systems.stream().anyMatch(row -> "System C (ORBIT)".equals(row.get("system"))));
    }

    @Test
    void testRunBenchmarkRejectsUnauthenticatedRequest() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute(AuthInterceptor.CURRENT_USER_ATTR)).thenReturn(null);

        ApiException error = assertThrows(ApiException.class, () -> controller.runEvaluationBenchmark(request));
        assertEquals("UNAUTHENTICATED", error.getCode());
        assertEquals(401, error.getStatus().value());
    }

    @Test
    void testRunBenchmarkRejectsViewerRole() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        UserEntity viewer = new UserEntity(UUID.randomUUID(), "viewer", "hash", "VIEWER", false);
        when(request.getAttribute(AuthInterceptor.CURRENT_USER_ATTR)).thenReturn(viewer);

        ApiException error = assertThrows(ApiException.class, () -> controller.runEvaluationBenchmark(request));
        assertEquals("ROLE_NOT_AUTHORIZED", error.getCode());
        assertEquals(403, error.getStatus().value());
    }
}
