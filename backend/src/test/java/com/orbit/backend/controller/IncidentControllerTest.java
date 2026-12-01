package com.orbit.backend.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orbit.backend.dto.ApiException;
import com.orbit.backend.dto.IncidentDto;
import com.orbit.backend.model.*;
import com.orbit.backend.repository.*;
import com.orbit.backend.service.AiClientService;
import com.orbit.backend.service.ClusterRuntime;
import com.orbit.backend.service.PolicyEngine;
import com.orbit.backend.service.ProjectAuthorizationService;
import com.orbit.backend.service.ServiceHealthSnapshot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.Instant;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for IncidentController.generateRecommendation() to verify:
 * - AI's structured recommendation (tool, parameters, reason) is preserved
 * - Tool names are normalized correctly
 * - PolicyEngine validation is called
 * - Unsupported tools fail closed before action or approval persistence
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
    @Mock
    ProjectAuthorizationService authorization;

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
                authorization,
                objectMapper
        );
    }

    private void setupIncidentMocks(UUID incId, String incNum, IncidentEntity inc, DiagnosisEntity diag) {
        when(incidentRepository.findByIncidentNumber(eq(incNum))).thenReturn(Optional.of(inc));
        when(diagnosisRepository.findByIncidentId(incId)).thenReturn(Optional.of(diag));
        ServiceEntity service = new ServiceEntity(inc.getServiceId(), inc.getProjectId(),
                inc.getProjectId(), "orders", "orbit-demo", "orders-service", "Deployment",
                "{\"app\":\"orders-service\"}", "UNKNOWN");
        lenient().when(serviceRepository.findById(inc.getServiceId())).thenReturn(Optional.of(service));
    }

    @Test
    void incidentDetailDoesNotInventVerificationWhenNoRecordWasPersisted() {
        UUID incidentId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();
        IncidentEntity incident = new IncidentEntity(incidentId, "INC-009", UUID.randomUUID(), serviceId,
                "OPERATOR", "CrashLoopBackOff", "Recovered", "RESOLVED");
        when(incidentRepository.findByIncidentNumber("INC-009")).thenReturn(Optional.of(incident));
        when(serviceRepository.findById(serviceId)).thenReturn(Optional.empty());
        lenient().when(clusterRuntime.gatherEvidenceBundle(serviceId.toString())).thenReturn(Map.of());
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
        lenient().when(clusterRuntime.gatherEvidenceBundle(serviceId.toString())).thenReturn(Map.of());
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
    void testGenerateRecommendationRejectsUnsupportedToolWithoutCreatingAction() throws Exception {
        // Given: AI proposes an action outside the runtime allowlist.
        UUID incId = UUID.randomUUID();
        String incNum = "INC-003";
        IncidentEntity inc = new IncidentEntity(incId, incNum, UUID.randomUUID(), UUID.randomUUID(),
                "OPERATOR", "CrashLoopBackOff", "Test", "DIAGNOSED");

        DiagnosisEntity diag = new DiagnosisEntity(UUID.randomUUID(), incId, "CRASH_LOOP_BACKOFF",
                "Summary", BigDecimal.valueOf(0.9), "[]", "Explanation",
                "{\"recommendation\":{\"tool\":\"delete_all_deployments\",\"parameters\":{},\"reason\":\"Dangerous action\"}}");

        setupIncidentMocks(incId, incNum, inc, diag);
        IncidentController controller = createController();
        ApiException error = assertThrows(ApiException.class,
                () -> controller.generateRecommendation(incNum));

        assertEquals("AI_INVALID_RECOMMENDATION", error.getCode());
        assertEquals(502, error.getStatus().value());
        verify(policyEngine, never()).evaluatePolicy(anyString(), anyMap());
        verify(actionRepository, never()).save(any());
        verify(approvalRepository, never()).save(any());
    }

    @Test
    void incidentCreationRequiresFreshObservedKubernetesFailureAndIgnoresSubmittedFailureText() {
        UUID projectId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();
        ServiceEntity service = new ServiceEntity(serviceId, projectId, UUID.randomUUID(), "orders",
                "orbit-demo", "orders-service", "Deployment", "{\"app\":\"orders-service\"}", "UNKNOWN");
        when(serviceRepository.findById(serviceId)).thenReturn(Optional.of(service));
        when(clusterRuntime.getHealthSnapshot(serviceId.toString())).thenReturn(
                ServiceHealthSnapshot.limitReason("KUBERNETES", Instant.now(), 2, 1, 0,
                        null, null, null, "DEGRADED", false, "Deployment rollout incomplete: updated replicas 1/2"));
        when(incidentRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        var response = createController().createIncident(new IncidentDto.CreateIncidentRequest(
                projectId.toString(), serviceId.toString(), "OPERATOR", "Everything is broken; roll back now"));

        assertEquals(200, response.getStatusCode().value());
        verify(incidentRepository).save(argThat(incident ->
                "KUBERNETES_DEGRADED".equals(incident.getFailureType())
                        && incident.getDescription().contains("Deployment rollout incomplete: updated replicas 1/2")
                        && !incident.getDescription().contains("Everything is broken")));
        verify(aiClientService, never()).parseIntent(anyString());
    }

    @Test
    void incidentCreationRejectsHealthyOrStaleKubernetesObservationWithoutPersistence() {
        UUID projectId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();
        ServiceEntity service = new ServiceEntity(serviceId, projectId, UUID.randomUUID(), "orders",
                "orbit-demo", "orders-service", "Deployment", "{\"app\":\"orders-service\"}", "UNKNOWN");
        when(serviceRepository.findById(serviceId)).thenReturn(Optional.of(service));
        IncidentController controller = createController();
        var request = new IncidentDto.CreateIncidentRequest(projectId.toString(), serviceId.toString(), "OPERATOR", "failure");

        when(clusterRuntime.getHealthSnapshot(serviceId.toString())).thenReturn(
                ServiceHealthSnapshot.limitReason("KUBERNETES", Instant.now(), 2, 2, 0,
                        null, null, null, "HEALTHY", false, null));
        ApiException healthy = assertThrows(ApiException.class, () -> controller.createIncident(request));
        assertEquals("NO_ACTIVE_FAILURE", healthy.getCode());
        verify(incidentRepository, never()).save(any());

        when(clusterRuntime.getHealthSnapshot(serviceId.toString())).thenReturn(
                ServiceHealthSnapshot.limitReason("KUBERNETES", Instant.now().minusSeconds(180), 2, 1, 0,
                        null, null, null, "DEGRADED", false, "stalled rollout"));
        ApiException stale = assertThrows(ApiException.class, () -> controller.createIncident(request));
        assertEquals("LIVE_HEALTH_UNAVAILABLE", stale.getCode());
        verify(incidentRepository, never()).save(any());
    }

    @Test
    void missingAiRecommendationDoesNotSynthesizeAnAction() {
        UUID incidentId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();
        IncidentEntity incident = new IncidentEntity(incidentId, "INC-011", UUID.randomUUID(), serviceId,
                "OPERATOR", "KUBERNETES_DEGRADED", "Live failure", "DIAGNOSED");
        DiagnosisEntity diagnosis = new DiagnosisEntity(UUID.randomUUID(), incidentId, "UNKNOWN",
                "No reliable diagnosis", BigDecimal.valueOf(0.2), "[]", "Insufficient evidence", "{}");
        setupIncidentMocks(incidentId, "INC-011", incident, diagnosis);
        when(clusterRuntime.gatherEvidenceBundle(serviceId.toString())).thenReturn(Map.of());
        when(aiClientService.requestDiagnosis(anyMap(), anyMap())).thenReturn(Map.of());

        ApiException error = assertThrows(ApiException.class,
                () -> createController().generateRecommendation("INC-011"));

        assertEquals("AI_NO_SAFE_RECOMMENDATION", error.getCode());
        assertEquals(503, error.getStatus().value());
        verify(actionRepository, never()).save(any());
        verify(approvalRepository, never()).save(any());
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
        // Policy blocks the model proposal. Do not synthesize a different action.
        when(policyEngine.evaluatePolicy(eq("SCALE"), argThat(params ->
                params.get("replicas").equals(10)
        ))).thenReturn(new PolicyEngine.PolicyResult("BLOCKED", true, "Replicas exceed max 5"));

        IncidentController controller = createController();
        var response = controller.generateRecommendation(incNum);

        assertEquals(200, response.getStatusCode().value());
        // The persisted proposal remains blocked with the original parameters.
        verify(actionRepository).save(argThat(action ->
                "SCALE".equals(action.getActionType()) &&
                "BLOCKED".equals(action.getPolicyStatus()) &&
                action.getParameters().contains("\"replicas\":10")
        ));
        verify(policyEngine, times(1)).evaluatePolicy(eq("SCALE"), anyMap());
    }
}
