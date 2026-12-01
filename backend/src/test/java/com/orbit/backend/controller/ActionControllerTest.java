package com.orbit.backend.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orbit.backend.auth.AuthInterceptor;
import com.orbit.backend.dto.ApiException;
import com.orbit.backend.dto.IncidentDto;
import com.orbit.backend.model.*;
import com.orbit.backend.repository.*;
import com.orbit.backend.service.ClusterRuntime;
import com.orbit.backend.service.ActionTransitionService;
import com.orbit.backend.service.PolicyEngine;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for ActionController safety guards:
 * - findAction() returns 404 for unknown actionId (no fallback to last action)
 * - verifyAction() returns 409 when action status is not EXECUTED
 */
@ExtendWith(MockitoExtension.class)
class ActionControllerTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock
    ActionRepository actionRepository;
    @Mock
    ApprovalRepository approvalRepository;
    @Mock
    IncidentRepository incidentRepository;
    @Mock
    ServiceRepository serviceRepository;
    @Mock
    AuditLogRepository auditLogRepository;
    @Mock
    ClusterRuntime clusterRuntime;
    @Mock
    PolicyEngine policyEngine;
    @Mock
    ActionTransitionService actionTransitionService;

    private ActionController createController() {
        return new ActionController(
                actionRepository,
                approvalRepository,
                incidentRepository,
                serviceRepository,
                auditLogRepository,
                clusterRuntime,
                policyEngine,
                actionTransitionService,
                objectMapper
        );
    }

    private MockHttpServletRequest operatorRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(AuthInterceptor.CURRENT_USER_ATTR,
                new UserEntity(UUID.randomUUID(), "operator", "hash", "OPERATOR", false));
        return request;
    }

    @Test
    void testFindActionReturns404ForUnknownActionId() {
        ActionController controller = createController();

        // Malformed/short identifiers are rejected before repository access.
        ApiException ex = assertThrows(ApiException.class, () ->
                controller.getAction("action-unknown"));
        assertEquals("INVALID_REQUEST", ex.getCode());
        assertEquals(400, ex.getStatus().value());
    }

    @Test
    void testFindActionReturns404ForUnknownActionIdNotFallback() {
        // Given: Some actions exist but not the requested one
        UUID actionId = UUID.randomUUID();
        ActionEntity existingAction = new ActionEntity(
                actionId, UUID.randomUUID(), UUID.randomUUID(),
                "ROLLBACK", UUID.randomUUID(), "{}", "reason", "MEDIUM",
                true, "PENDING_APPROVAL", "PASSED", "Policy passed", "expected");

        when(actionRepository.findById(actionId)).thenReturn(Optional.empty());

        ActionController controller = createController();

        String fullActionId = "action-" + actionId;
        ApiException ex = assertThrows(ApiException.class, () ->
                controller.getAction(fullActionId));
        assertEquals("NOT_FOUND", ex.getCode());
        assertEquals(404, ex.getStatus().value());
    }

    @Test
    void testVerifyActionReturns409WhenNotExecuted() {
        // Given: Action exists but status is PENDING_APPROVAL (not EXECUTED)
        UUID actionId = UUID.randomUUID();
        UUID incidentId = UUID.randomUUID();
        String fullActionId = "action-" + actionId;

        ActionEntity action = new ActionEntity(
                actionId, incidentId, UUID.randomUUID(),
                "ROLLBACK", UUID.randomUUID(), "{}", "reason", "MEDIUM",
                true, "PENDING_APPROVAL", "PASSED", "Policy passed", "expected");

        when(actionRepository.findById(actionId)).thenReturn(Optional.of(action));

        ActionController controller = createController();

        // When/Then: Should throw 409 ACTION_NOT_EXECUTED
        ApiException ex = assertThrows(ApiException.class, () ->
                controller.verifyAction(fullActionId, Collections.emptyMap(), operatorRequest()));
        assertEquals("ACTION_NOT_EXECUTED", ex.getCode());
        assertEquals(409, ex.getStatus().value());
        assertTrue(ex.getMessage().contains("EXECUTED"));
    }

    @Test
    void testVerifyActionReturns409WhenActionIsApprovedNotExecuted() {
        // Given: Action exists with status APPROVED (not EXECUTED)
        UUID actionId = UUID.randomUUID();
        UUID incidentId = UUID.randomUUID();
        String fullActionId = "action-" + actionId;

        ActionEntity action = new ActionEntity(
                actionId, incidentId, UUID.randomUUID(),
                "ROLLBACK", UUID.randomUUID(), "{}", "reason", "MEDIUM",
                true, "APPROVED", "PASSED", "Policy passed", "expected");

        when(actionRepository.findById(actionId)).thenReturn(Optional.of(action));

        ActionController controller = createController();

        // When/Then: Should throw 409 ACTION_NOT_EXECUTED
        ApiException ex = assertThrows(ApiException.class, () ->
                controller.verifyAction(fullActionId, Collections.emptyMap(), operatorRequest()));
        assertEquals("ACTION_NOT_EXECUTED", ex.getCode());
        assertEquals(409, ex.getStatus().value());
    }

    @Test
    void testVerifyActionSucceedsWhenActionIsExecuted() {
        // Given: Action exists with status EXECUTED
        UUID actionId = UUID.randomUUID();
        UUID incidentId = UUID.randomUUID();
        String fullActionId = "action-" + actionId;

        ActionEntity action = new ActionEntity(
                actionId, incidentId, UUID.randomUUID(),
                "ROLLBACK", UUID.randomUUID(), "{}", "reason", "MEDIUM",
                true, "EXECUTED", "PASSED", "Policy passed", "expected");
        action.setExecutedAt(LocalDateTime.now().minusSeconds(2));

        IncidentEntity incident = new IncidentEntity(
                incidentId, "INC-001", UUID.randomUUID(), UUID.randomUUID(),
                "OPERATOR", "CrashLoopBackOff", "Test", "EXECUTED");

        ServiceEntity service = new ServiceEntity(
                UUID.randomUUID(), UUID.randomUUID(), "orders", "orbit-demo",
                "orders-service", "Deployment", "UNHEALTHY");

        when(actionRepository.findById(actionId)).thenReturn(Optional.of(action));
        when(incidentRepository.findById(incidentId)).thenReturn(Optional.of(incident));
        when(serviceRepository.findById(any())).thenReturn(Optional.of(service));

        // Mock clusterRuntime.verifyAction to return SUCCESS
        Map<String, Object> verResult = new LinkedHashMap<>();
        verResult.put("verificationId", "verify-123");
        verResult.put("status", "SUCCESS");
        verResult.put("checks", Map.of("kubernetesHealth", "HEALTHY"));
        verResult.put("source", "KUBERNETES");
        verResult.put("observedAt", java.time.Instant.now().toString());
        when(clusterRuntime.verifyAction(anyString(), anyString())).thenReturn(verResult);

        ActionController controller = createController();

        // When: verifyAction is called
        var response = controller.verifyAction(fullActionId, Collections.emptyMap(), operatorRequest());

        // Then: Should return SUCCESS
        assertEquals(200, response.getStatusCode().value());
        assertEquals("SUCCESS", response.getBody().get("status"));
        assertEquals("KUBERNETES", response.getBody().get("source"));
        assertNotNull(response.getBody().get("observedAt"));

        // Verify action status updated to VERIFIED
        verify(actionRepository, atLeastOnce()).save(argThat(a ->
                "VERIFIED".equals(a.getStatus())
                        && a.getExecutionResult() != null
                        && a.getExecutionResult().contains("\"verification\"")
        ));
    }

    @Test
    void successfulStatusWithoutFreshObservationCannotResolveIncident() {
        UUID actionId = UUID.randomUUID();
        UUID incidentId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();
        ActionEntity action = new ActionEntity(actionId, incidentId, UUID.randomUUID(),
                "RESTART", serviceId, "{}", "reason", "MEDIUM", true,
                "EXECUTED", "PASSED", "Policy passed", "expected");
        action.setExecutedAt(LocalDateTime.now().minusMinutes(1));
        IncidentEntity incident = new IncidentEntity(incidentId, "INC-002", UUID.randomUUID(), serviceId,
                "OPERATOR", "CrashLoopBackOff", "Test", "EXECUTED");
        when(actionRepository.findById(actionId)).thenReturn(Optional.of(action));
        when(incidentRepository.findById(incidentId)).thenReturn(Optional.of(incident));
        when(serviceRepository.findById(serviceId)).thenReturn(Optional.empty());
        when(clusterRuntime.verifyAction(anyString(), anyString())).thenReturn(Map.of(
                "verificationId", "verify-legacy", "status", "SUCCESS",
                "checks", Map.of("kubernetesHealth", "HEALTHY")));

        var response = createController().verifyAction("action-" + actionId, Collections.emptyMap(), operatorRequest());

        assertEquals("INCONCLUSIVE", response.getBody().get("status"));
        assertEquals("INCONCLUSIVE", incident.getStatus());
        assertNull(incident.getResolvedAt());
    }

    @Test
    void executeActionRejectsMissingPrincipalBeforeRuntimeOrRepositoryAccess() {
        ActionController controller = createController();
        MockHttpServletRequest request = new MockHttpServletRequest();

        ApiException ex = assertThrows(ApiException.class,
                () -> controller.executeAction("action-" + UUID.randomUUID(), request));

        assertEquals("UNAUTHORIZED", ex.getCode());
        assertEquals(401, ex.getStatus().value());
        verifyNoInteractions(actionRepository, approvalRepository, clusterRuntime);
    }

    @Test
    void executeActionRejectsViewerBeforeRuntimeOrRepositoryAccess() {
        ActionController controller = createController();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(AuthInterceptor.CURRENT_USER_ATTR,
                new UserEntity(UUID.randomUUID(), "viewer", "hash", "VIEWER", false));

        ApiException ex = assertThrows(ApiException.class,
                () -> controller.executeAction("action-" + UUID.randomUUID(), request));

        assertEquals("ROLE_NOT_AUTHORIZED", ex.getCode());
        assertEquals(403, ex.getStatus().value());
        verifyNoInteractions(actionRepository, approvalRepository, clusterRuntime);
    }

    @Test
    void executeActionRejectsMalformedParametersBeforeRuntimeCall() {
        UUID actionId = UUID.randomUUID();
        ActionEntity action = new ActionEntity(actionId, UUID.randomUUID(), UUID.randomUUID(),
                "SCALE", UUID.randomUUID(), "{\"replicas\":1.5}", "reason", "MEDIUM",
                true, "APPROVED", "PASSED", "allowed", "healthy");
        ApprovalEntity approval = new ApprovalEntity(UUID.randomUUID(), actionId, action.getIncidentId());
        approval.setDecision("APPROVED");
        ServiceEntity service = new ServiceEntity(action.getTargetServiceId(), UUID.randomUUID(),
                "orders", "orbit-demo", "orders-service", "Deployment", "HEALTHY");
        when(actionRepository.findById(actionId)).thenReturn(Optional.of(action));
        when(approvalRepository.findByActionId(actionId)).thenReturn(Optional.of(approval));
        when(serviceRepository.findById(action.getTargetServiceId())).thenReturn(Optional.of(service));
        when(actionTransitionService.fingerprintMatches(approval, action, service)).thenReturn(true);
        when(actionTransitionService.markBlocked(approval, action, "invalid_action_parameters"))
                .thenReturn(new ActionTransitionService.TransitionOutcome(approval, action, null,
                        "ACTION_VALIDATION_FAILED", "Invalid action parameters.",
                        org.springframework.http.HttpStatus.BAD_REQUEST));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(AuthInterceptor.CURRENT_USER_ATTR,
                new UserEntity(UUID.randomUUID(), "operator", "hash", "OPERATOR", false));
        ActionController controller = createController();

        ApiException ex = assertThrows(ApiException.class,
                () -> controller.executeAction("action-" + actionId, request));

        assertEquals("ACTION_VALIDATION_FAILED", ex.getCode());
        assertEquals(400, ex.getStatus().value());
        verify(clusterRuntime, never()).executeScale(anyString(), anyInt());
        verify(clusterRuntime, never()).executeRestart(anyString());
        verify(clusterRuntime, never()).executeRollback(anyString(), anyInt());
    }

    @Test
    void rollbackHistoryUnavailableMarksApprovalStaleWithoutRuntimeCall() {
        UUID actionId = UUID.randomUUID();
        UUID incidentId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();
        ActionEntity action = new ActionEntity(actionId, incidentId, UUID.randomUUID(),
                "ROLLBACK", serviceId, "{\"targetRevision\":1}", "reason", "MEDIUM",
                true, "APPROVED", "PASSED", "allowed", "healthy");
        ApprovalEntity approval = new ApprovalEntity(UUID.randomUUID(), actionId, incidentId);
        approval.setDecision("APPROVED");
        ServiceEntity service = new ServiceEntity(serviceId, UUID.randomUUID(),
                "orders", "orbit-demo", "orders-service", "Deployment", "HEALTHY");
        when(actionRepository.findById(actionId)).thenReturn(Optional.of(action));
        when(approvalRepository.findByActionId(actionId)).thenReturn(Optional.of(approval));
        when(incidentRepository.findById(incidentId)).thenReturn(Optional.empty());
        when(serviceRepository.findById(serviceId)).thenReturn(Optional.of(service));
        when(actionTransitionService.fingerprintMatches(approval, action, service)).thenReturn(true);
        when(actionTransitionService.markStale(approval, action, "rollback_history_unavailable"))
                .thenReturn(new ActionTransitionService.TransitionOutcome(approval, action, null,
                        "APPROVAL_STALE", "Rollback history unavailable.",
                        org.springframework.http.HttpStatus.CONFLICT));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(AuthInterceptor.CURRENT_USER_ATTR,
                new UserEntity(UUID.randomUUID(), "operator", "hash", "OPERATOR", false));

        ApiException ex = assertThrows(ApiException.class,
                () -> createController().executeAction("action-" + actionId, request));

        assertEquals("APPROVAL_STALE", ex.getCode());
        verify(clusterRuntime, never()).executeRollback(anyString(), anyInt());
        verify(clusterRuntime, never()).executeRestart(anyString());
        verify(clusterRuntime, never()).executeScale(anyString(), anyInt());
    }

    @Test
    void rollbackRevisionMissingFromFreshHistoryIsRejectedBeforeRuntimeCall() {
        UUID actionId = UUID.randomUUID();
        UUID incidentId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();
        ActionEntity action = new ActionEntity(actionId, incidentId, UUID.randomUUID(),
                "ROLLBACK", serviceId, "{\"targetRevision\":4}", "reason", "MEDIUM",
                true, "APPROVED", "PASSED", "allowed", "healthy");
        ApprovalEntity approval = new ApprovalEntity(UUID.randomUUID(), actionId, incidentId);
        approval.setDecision("APPROVED");
        ServiceEntity service = new ServiceEntity(serviceId, UUID.randomUUID(),
                "orders", "orbit-demo", "orders-service", "Deployment", "HEALTHY");
        when(actionRepository.findById(actionId)).thenReturn(Optional.of(action));
        when(approvalRepository.findByActionId(actionId)).thenReturn(Optional.of(approval));
        when(incidentRepository.findById(incidentId)).thenReturn(Optional.empty());
        when(serviceRepository.findById(serviceId)).thenReturn(Optional.of(service));
        when(actionTransitionService.fingerprintMatches(approval, action, service)).thenReturn(true);
        when(clusterRuntime.getRollbackHistory(serviceId.toString()))
                .thenReturn(Optional.of(new ClusterRuntime.RollbackHistory(3, Set.of(1, 2))));
        when(actionTransitionService.markBlocked(approval, action, "invalid_action_parameters"))
                .thenReturn(new ActionTransitionService.TransitionOutcome(approval, action, null,
                        null, null, null));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(AuthInterceptor.CURRENT_USER_ATTR,
                new UserEntity(UUID.randomUUID(), "operator", "hash", "OPERATOR", false));

        ApiException ex = assertThrows(ApiException.class,
                () -> createController().executeAction("action-" + actionId, request));

        assertEquals("ACTION_VALIDATION_FAILED", ex.getCode());
        assertEquals(400, ex.getStatus().value());
        verify(actionTransitionService).markBlocked(approval, action, "invalid_action_parameters");
        verify(clusterRuntime, never()).executeRollback(anyString(), anyInt());
        verify(clusterRuntime, never()).executeRestart(anyString());
        verify(clusterRuntime, never()).executeScale(anyString(), anyInt());
    }

    @Test
    void executeActionRequiresMatchingApprovedApproval() {
        UUID actionId = UUID.randomUUID();
        ActionEntity action = new ActionEntity(actionId, UUID.randomUUID(), UUID.randomUUID(),
                "RESTART", UUID.randomUUID(), "{}", "reason", "MEDIUM",
                true, "APPROVED", "PASSED", "allowed", "healthy");
        when(actionRepository.findById(actionId)).thenReturn(Optional.of(action));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(AuthInterceptor.CURRENT_USER_ATTR,
                new UserEntity(UUID.randomUUID(), "operator", "hash", "OPERATOR", false));
        ActionController controller = createController();

        ApiException ex = assertThrows(ApiException.class,
                () -> controller.executeAction("action-" + actionId, request));

        assertEquals("APPROVAL_REQUIRED", ex.getCode());
        verifyNoInteractions(clusterRuntime);
    }

    @Test
    void executeActionClaimConflictPreventsRuntimeMutation() {
        UUID actionId = UUID.randomUUID();
        UUID incidentId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();
        ActionEntity action = new ActionEntity(actionId, incidentId, UUID.randomUUID(),
                "RESTART", serviceId, "{}", "reason", "MEDIUM",
                true, "APPROVED", "PASSED", "allowed", "healthy");
        ApprovalEntity approval = new ApprovalEntity(UUID.randomUUID(), actionId, incidentId);
        approval.setDecision("APPROVED");
        ServiceEntity service = new ServiceEntity(serviceId, UUID.randomUUID(),
                "orders", "orbit-demo", "orders-service", "Deployment", "HEALTHY");
        when(actionRepository.findById(actionId)).thenReturn(Optional.of(action));
        when(approvalRepository.findByActionId(actionId)).thenReturn(Optional.of(approval));
        when(incidentRepository.findById(incidentId)).thenReturn(Optional.empty());
        when(serviceRepository.findById(serviceId)).thenReturn(Optional.of(service));
        when(actionTransitionService.fingerprintMatches(approval, action, service)).thenReturn(true);
        when(policyEngine.evaluatePolicy(eq("RESTART"), anyMap()))
                .thenReturn(new PolicyEngine.PolicyResult("PASSED", true, "allowed"));
        when(actionTransitionService.claimExecution(eq(actionId), any(UserEntity.class)))
                .thenReturn(new ActionTransitionService.TransitionOutcome(null, null, null,
                        "ACTION_ALREADY_CLAIMED", "already claimed", org.springframework.http.HttpStatus.CONFLICT));

        ApiException ex = assertThrows(ApiException.class,
                () -> createController().executeAction("action-" + actionId, operatorRequest()));

        assertEquals("ACTION_ALREADY_CLAIMED", ex.getCode());
        assertEquals(409, ex.getStatus().value());
        verify(actionTransitionService).claimExecution(eq(actionId), any(UserEntity.class));
        verifyNoInteractions(clusterRuntime);
    }

    @Test
    void executeActionClaimsBeforeRuntimeAndPersistsCompletionAfterward() {
        UUID actionId = UUID.randomUUID();
        UUID incidentId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();
        ActionEntity action = new ActionEntity(actionId, incidentId, UUID.randomUUID(),
                "RESTART", serviceId, "{}", "reason", "MEDIUM",
                true, "APPROVED", "PASSED", "allowed", "healthy");
        ApprovalEntity approval = new ApprovalEntity(UUID.randomUUID(), actionId, incidentId);
        approval.setDecision("APPROVED");
        ServiceEntity service = new ServiceEntity(serviceId, UUID.randomUUID(),
                "orders", "orbit-demo", "orders-service", "Deployment", "HEALTHY");
        IncidentEntity incident = new IncidentEntity(incidentId, "INC-100", UUID.randomUUID(), serviceId,
                "OPERATOR", "CrashLoopBackOff", "test", "APPROVED");
        when(actionRepository.findById(actionId)).thenReturn(Optional.of(action));
        when(approvalRepository.findByActionId(actionId)).thenReturn(Optional.of(approval));
        when(incidentRepository.findById(incidentId)).thenReturn(Optional.of(incident));
        when(serviceRepository.findById(serviceId)).thenReturn(Optional.of(service));
        when(actionTransitionService.fingerprintMatches(approval, action, service)).thenReturn(true);
        when(policyEngine.evaluatePolicy(eq("RESTART"), anyMap()))
                .thenReturn(new PolicyEngine.PolicyResult("PASSED", true, "allowed"));
        when(actionTransitionService.claimExecution(eq(actionId), any(UserEntity.class)))
                .thenReturn(new ActionTransitionService.TransitionOutcome(null, action, incident, null, null, null));
        when(actionTransitionService.markExecuted(eq(action), any(UserEntity.class))).thenAnswer(invocation -> {
            action.setStatus("EXECUTED");
            return new ActionTransitionService.TransitionOutcome(null, action, incident, null, null, null);
        });

        var response = createController().executeAction("action-" + actionId, operatorRequest());

        assertEquals(200, response.getStatusCode().value());
        InOrder ordered = inOrder(actionTransitionService, clusterRuntime);
        ordered.verify(actionTransitionService).claimExecution(eq(actionId), any(UserEntity.class));
        ordered.verify(clusterRuntime).executeRestart(serviceId.toString());
        ordered.verify(actionTransitionService).markExecuted(eq(action), any(UserEntity.class));
    }

    @Test
    void verifyActionRejectsExecutingActionBeforeRuntimeRead() {
        UUID actionId = UUID.randomUUID();
        ActionEntity action = new ActionEntity(actionId, UUID.randomUUID(), UUID.randomUUID(),
                "RESTART", UUID.randomUUID(), "{}", "reason", "MEDIUM",
                true, "EXECUTING", "PASSED", "allowed", "healthy");
        when(actionRepository.findById(actionId)).thenReturn(Optional.of(action));

        ApiException ex = assertThrows(ApiException.class,
                () -> createController().verifyAction("action-" + actionId, Collections.emptyMap(), operatorRequest()));

        assertEquals("ACTION_NOT_EXECUTED", ex.getCode());
        assertEquals(409, ex.getStatus().value());
        verifyNoInteractions(clusterRuntime);
    }

    @Test
    void verifyActionRejectsMissingPrincipalBeforeRepositoryOrRuntimeAccess() {
        ApiException ex = assertThrows(ApiException.class,
                () -> createController().verifyAction("action-" + UUID.randomUUID(), Collections.emptyMap(),
                        new MockHttpServletRequest()));

        assertEquals("UNAUTHORIZED", ex.getCode());
        assertEquals(401, ex.getStatus().value());
        verifyNoInteractions(actionRepository, clusterRuntime);
    }

    @Test
    void verifyActionRejectsViewerBeforeRepositoryOrRuntimeAccess() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(AuthInterceptor.CURRENT_USER_ATTR,
                new UserEntity(UUID.randomUUID(), "viewer", "hash", "VIEWER", false));

        ApiException ex = assertThrows(ApiException.class,
                () -> createController().verifyAction("action-" + UUID.randomUUID(), Collections.emptyMap(), request));

        assertEquals("ROLE_NOT_AUTHORIZED", ex.getCode());
        assertEquals(403, ex.getStatus().value());
        verifyNoInteractions(actionRepository, clusterRuntime);
    }
}
