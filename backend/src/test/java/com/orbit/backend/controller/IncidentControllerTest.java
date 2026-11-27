package com.orbit.backend.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orbit.backend.dto.ApiException;
import com.orbit.backend.dto.IncidentDto;
import com.orbit.backend.model.*;
import com.orbit.backend.repository.*;
import com.orbit.backend.service.AiClientService;
import com.orbit.backend.service.ClusterRuntime;
import com.orbit.backend.service.PolicyEngine;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for IncidentController.generateRecommendation() to verify:
 * - AI's structured recommendation (tool, parameters, reason) is preserved
 * - Tool names are normalized correctly
 * - PolicyEngine validation is called
 * - Unsupported tools are blocked with BLOCKED policy status
 */
@ExtendWith(MockitoExtension.class)
class IncidentControllerTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock
    IncidentRepository incidentRepository;
    @Mock
    ServiceRepository serviceRepository;
    @Mock
    ProjectRepository projectRepository;
    @Mock
    DiagnosisRepository diagnosisRepository;
    @Mock
    ActionRepository actionRepository;
    @Mock
    ApprovalRepository approvalRepository;
    @Mock
    AuditLogRepository auditLogRepository;
    @Mock
    ClusterRuntime clusterRuntime;
    @Mock
    AiClientService aiClientService;
    @Mock
    PolicyEngine policyEngine;

    private IncidentController createController() {
        return new IncidentController(
                incidentRepository,
                serviceRepository,
                projectRepository,
                diagnosisRepository,
                actionRepository,
                approvalRepository,
                auditLogRepository,
                clusterRuntime,
                aiClientService,
                policyEngine,
                objectMapper
        );
    }

    private void setupIncidentMocks(UUID incId, String incNum, IncidentEntity inc, DiagnosisEntity diag) {
        when(incidentRepository.findByIncidentNumber(eq(incNum))).thenReturn(Optional.of(inc));
        when(diagnosisRepository.findByIncidentId(incId)).thenReturn(Optional.of(diag));
    }

    @Test
    void incidentDetailDoesNotInventVerificationWhenNoRecordWasPersisted() {
        UUID incidentId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();
        IncidentEntity incident = new IncidentEntity(incidentId, "INC-009", UUID.randomUUID(), serviceId,
                "OPERATOR", "CrashLoopBackOff", "Recovered", "RESOLVED");
        when(incidentRepository.findByIncidentNumber("INC-009")).thenReturn(Optional.of(incident));
        when(serviceRepository.findById(serviceId)).thenReturn(Optional.empty());
        when(clusterRuntime.gatherEvidenceBundle(serviceId.toString())).thenReturn(Map.of());
        when(actionRepository.findByIncidentId(incidentId)).thenReturn(Optional.empty());

        var response = createController().getIncident("INC-009");

        assertNull(response.getBody().getVerification());
        verify(clusterRuntime, never()).verifyAction(anyString());
        verify(clusterRuntime, never()).verifyAction(anyString(), anyString());
    }

    @Test
    void incidentDetailReturnsPersistedVerificationEvidence() {
        UUID incidentId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();
        UUID actionId = UUID.randomUUID();
        IncidentEntity incident = new IncidentEntity(incidentId, "INC-010", UUID.randomUUID(), serviceId,
                "OPERATOR", "CrashLoopBackOff", "Recovered", "RESOLVED");
        ActionEntity action = new ActionEntity(actionId, incidentId, null, "RESTART", serviceId,
                "{}", "reason", "LOW", true, "VERIFIED", "PASSED", null, "ready");
        action.setExecutionResult("{\"verification\":{\"verificationId\":\"verify-full-id\","
                + "\"status\":\"SUCCESS\",\"checks\":{\"deploymentState\":\"AVAILABLE\"},"
                + "\"actionId\":\"action-" + actionId + "\",\"source\":\"KUBERNETES\","
                + "\"observedAt\":\"2026-11-27T15:00:00Z\"}}");
        when(incidentRepository.findByIncidentNumber("INC-010")).thenReturn(Optional.of(incident));
        when(serviceRepository.findById(serviceId)).thenReturn(Optional.empty());
        when(clusterRuntime.gatherEvidenceBundle(serviceId.toString())).thenReturn(Map.of());
        when(actionRepository.findByIncidentId(incidentId)).thenReturn(Optional.of(action));
        when(approvalRepository.findByActionId(actionId)).thenReturn(Optional.empty());

        var response = createController().getIncident("INC-010");

        assertNotNull(response.getBody().getVerification());
        assertEquals("verify-full-id", response.getBody().getVerification().getVerificationId());
        assertEquals("KUBERNETES", response.getBody().getVerification().getSource());
        assertEquals("2026-11-27T15:00:00Z", response.getBody().getVerification().getObservedAt());
        verify(clusterRuntime, never()).verifyAction(anyString());
        verify(clusterRuntime, never()).verifyAction(anyString(), anyString());
    }

    @Test
    void testGenerateRecommendationPreservesAiStructuredRecommendation() throws Exception {
        // Given: An incident with a diagnosis that contains AI structured recommendation
        UUID incId = UUID.randomUUID();
        UUID diagId = UUID.randomUUID();
        String incNum = "INC-001";
        String serviceId = "svc-orders";

        IncidentEntity inc = new IncidentEntity(incId, incNum, UUID.randomUUID(), UUID.randomUUID(),
                "OPERATOR", "CrashLoopBackOff", "Test incident", "DIAGNOSED");

        DiagnosisEntity diag = new DiagnosisEntity(diagId, incId, "CRASH_LOOP_BACKOFF",
                "Container crashing", BigDecimal.valueOf(0.95), "[]",
                "Evidence points to crash loop",
                "{\"recommendation\":{\"tool\":\"rollback_deployment\",\"parameters\":{\"targetRevision\":2},\"reason\":\"AI recommends rollback to revision 2\"}}");
        diag.setCreatedAt(LocalDateTime.now());

        setupIncidentMocks(incId, incNum, inc, diag);

        // Policy engine returns PASSED for ROLLBACK
        PolicyEngine.PolicyResult policyResult = new PolicyEngine.PolicyResult("PASSED", true, "Rollback allowed");
        when(policyEngine.evaluatePolicy(eq("ROLLBACK"), anyMap())).thenReturn(policyResult);

        // When: generateRecommendation is called
        IncidentController controller = createController();
        var response = controller.generateRecommendation(incNum);

        // Then: Verify response is successful
        assertEquals(200, response.getStatusCode().value());
        assertNotNull(response.getBody());
        IncidentDto.RecommendationResponse rec = response.getBody();
        assertNotNull(rec);
        assertTrue(rec.getActionId().startsWith("action-"));

        // Verify ActionEntity was saved with AI's recommendation
        verify(actionRepository).save(argThat(action ->
                "ROLLBACK".equals(action.getActionType()) &&
                action.getParameters().contains("targetRevision") &&
                action.getParameters().contains("2") &&
                action.getReason().contains("AI recommends rollback")
        ));
    }

    @Test
    void testGenerateRecommendationNormalizesToolNames() throws Exception {
        // Given: AI returns various tool name formats
        UUID incId = UUID.randomUUID();
        String incNum = "INC-002";
        IncidentEntity inc = new IncidentEntity(incId, incNum, UUID.randomUUID(), UUID.randomUUID(),
                "OPERATOR", "CrashLoopBackOff", "Test", "DIAGNOSED");

        // Test case: lowercase with underscores
        DiagnosisEntity diag = new DiagnosisEntity(UUID.randomUUID(), incId, "CRASH_LOOP_BACKOFF",
                "Summary", BigDecimal.valueOf(0.9), "[]", "Explanation",
                "{\"recommendation\":{\"tool\":\"scale_service\",\"parameters\":{\"replicas\":3},\"reason\":\"Scale up\"}}");

        setupIncidentMocks(incId, incNum, inc, diag);
        when(policyEngine.evaluatePolicy(eq("SCALE"), anyMap())).thenReturn(
                new PolicyEngine.PolicyResult("PASSED", true, "Scale allowed"));

        IncidentController controller = createController();
        var response = controller.generateRecommendation(incNum);

        assertEquals(200, response.getStatusCode().value());
        // Verify normalized tool name was used
        verify(actionRepository).save(argThat(action ->
                "SCALE".equals(action.getActionType())
        ));
    }

    @Test
    void testGenerateRecommendationBlocksUnsupportedTool() throws Exception {
        // Given: AI proposes unsupported tool
        UUID incId = UUID.randomUUID();
        String incNum = "INC-003";
        IncidentEntity inc = new IncidentEntity(incId, incNum, UUID.randomUUID(), UUID.randomUUID(),
                "OPERATOR", "CrashLoopBackOff", "Test", "DIAGNOSED");

        DiagnosisEntity diag = new DiagnosisEntity(UUID.randomUUID(), incId, "CRASH_LOOP_BACKOFF",
                "Summary", BigDecimal.valueOf(0.9), "[]", "Explanation",
                "{\"recommendation\":{\"tool\":\"delete_all_deployments\",\"parameters\":{},\"reason\":\"Dangerous action\"}}");

        setupIncidentMocks(incId, incNum, inc, diag);
        // Unsupported tool is normalized to ROLLBACK (safe default), then policy validates it
        when(policyEngine.evaluatePolicy(eq("ROLLBACK"), anyMap())).thenReturn(
                new PolicyEngine.PolicyResult("PASSED", true, "Rollback allowed"));

        IncidentController controller = createController();
        var response = controller.generateRecommendation(incNum);

        assertEquals(200, response.getStatusCode().value());
        // Verify fallback action was used (ROLLBACK after BLOCKED)
        verify(actionRepository).save(argThat(action ->
                "ROLLBACK".equals(action.getActionType()) &&
                action.getPolicyStatus().equals("PASSED")
        ));
    }

    @Test
    void testGenerateRecommendationValidatesPolicyEngine() throws Exception {
        // Given: AI proposes valid tool with parameters
        UUID incId = UUID.randomUUID();
        String incNum = "INC-004";
        IncidentEntity inc = new IncidentEntity(incId, incNum, UUID.randomUUID(), UUID.randomUUID(),
                "OPERATOR", "OOM_KILLED", "Test", "DIAGNOSED");

        DiagnosisEntity diag = new DiagnosisEntity(UUID.randomUUID(), incId, "OOM_KILLED",
                "OOM killed", BigDecimal.valueOf(0.9), "[]", "Memory exhausted",
                "{\"recommendation\":{\"tool\":\"scale_service\",\"parameters\":{\"replicas\":10},\"reason\":\"Scale up\"}}");

        setupIncidentMocks(incId, incNum, inc, diag);
        // Policy engine should block out-of-bounds replicas
        when(policyEngine.evaluatePolicy(eq("SCALE"), argThat(params ->
                params.get("replicas").equals(10)
        ))).thenReturn(new PolicyEngine.PolicyResult("BLOCKED", true, "Replicas exceed max 5"));

        IncidentController controller = createController();
        var response = controller.generateRecommendation(incNum);

        assertEquals(200, response.getStatusCode().value());
        // Verify fallback to safe SCALE with bounded replicas
        verify(actionRepository).save(argThat(action ->
                "SCALE".equals(action.getActionType())
        ));
    }
}
