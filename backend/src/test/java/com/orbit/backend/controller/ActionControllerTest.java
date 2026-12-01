package com.orbit.backend.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orbit.backend.auth.AuthInterceptor;
import com.orbit.backend.dto.ApiException;
import com.orbit.backend.model.*;
import com.orbit.backend.repository.*;
import com.orbit.backend.service.ActionTransitionService;
import com.orbit.backend.service.ClusterRuntime;
import com.orbit.backend.service.ClusterTargetService;
import com.orbit.backend.service.PolicyEngine;
import com.orbit.backend.service.ProjectAuthorizationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ActionControllerTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock ActionRepository actionRepository;
    @Mock ApprovalRepository approvalRepository;
    @Mock IncidentRepository incidentRepository;
    @Mock ServiceRepository serviceRepository;
    @Mock ClusterTargetRepository clusterTargetRepository;
    @Mock AuditLogRepository auditLogRepository;
    @Mock ClusterRuntime clusterRuntime;
    @Mock PolicyEngine policyEngine;
    @Mock ActionTransitionService actionTransitionService;
    @Mock ClusterTargetService clusterTargetService;
    @Mock ProjectAuthorizationService authorization;

    private UUID projectId;
    private UUID serviceId;
    private UUID incidentId;
    private UUID targetId;
    private IncidentEntity incident;
    private ServiceEntity service;
    private ClusterTargetEntity target;
    private ClusterRuntime.WorkloadRegistration registration;

    @BeforeEach
    void setUp() {
        projectId = UUID.randomUUID();
        serviceId = UUID.randomUUID();
        incidentId = UUID.randomUUID();
        targetId = UUID.randomUUID();
        incident = new IncidentEntity(incidentId, "INC-TEST", projectId, serviceId,
                "OPERATOR", "CrashLoopBackOff", "test", "APPROVED");
        service = new ServiceEntity(serviceId, projectId, targetId, "orders", "orbit-demo",
                "orders-service", "Deployment", "{\"app\":\"orders-service\"}", "UNKNOWN");
        target = new ClusterTargetEntity(targetId, projectId, "local-kind", "kind-orbit-cluster",
                "local-kind", "[\"orbit-demo\"]", true);
        registration = new ClusterRuntime.WorkloadRegistration(serviceId.toString(), "orders",
                targetId.toString(), "kind-orbit-cluster", "local-kind", Set.of("orbit-demo"),
                "orbit-demo", "Deployment", "orders-service",
                Map.of("app", "orders-service"), null, 0);
        lenient().when(incidentRepository.findById(any())).thenReturn(Optional.of(incident));
        lenient().when(serviceRepository.findById(any())).thenReturn(Optional.of(service));
        lenient().when(clusterTargetRepository.findById(any())).thenReturn(Optional.of(target));
        lenient().when(clusterTargetService.registrationFor(any(), any())).thenReturn(registration);
        lenient().when(clusterRuntime.confirmWorkloadIdentity(any())).thenReturn(true);
        lenient().when(actionTransitionService.fingerprintMatches(any(), any(), any())).thenReturn(true);
        lenient().when(actionTransitionService.markStale(any(), any(), any()))
                .thenAnswer(invocation -> new ActionTransitionService.TransitionOutcome(
                        invocation.getArgument(0), invocation.getArgument(1), incident,
                        "APPROVAL_STALE", "stale", HttpStatus.CONFLICT));
    }

    private ActionController createController() {
        return new ActionController(actionRepository, approvalRepository, incidentRepository,
                serviceRepository, clusterTargetRepository, auditLogRepository, clusterRuntime,
                policyEngine, actionTransitionService, clusterTargetService, authorization, objectMapper);
    }

    private MockHttpServletRequest operatorRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(AuthInterceptor.CURRENT_USER_ATTR,
                new UserEntity(UUID.randomUUID(), "operator", "hash", "OPERATOR", false));
        return request;
    }

    @Test
    void unknownActionIdentifierIsRejectedBeforeFallback() {
        UUID actionId = UUID.randomUUID();
        when(actionRepository.findById(actionId)).thenReturn(Optional.empty());

        ApiException ex = assertThrows(ApiException.class,
                () -> createController().getAction("action-" + actionId));

        assertEquals("NOT_FOUND", ex.getCode());
        assertEquals(404, ex.getStatus().value());
    }

    @Test
    void malformedActionIdentifierIsInvalid() {
        ApiException ex = assertThrows(ApiException.class,
                () -> createController().getAction("action-unknown"));
        assertEquals("INVALID_REQUEST", ex.getCode());
        assertEquals(400, ex.getStatus().value());
    }

    @Test
    void verifyActionReturns409WhenNotExecuted() {
        UUID actionId = UUID.randomUUID();
        ActionEntity action = new ActionEntity(actionId, incidentId, UUID.randomUUID(),
                "ROLLBACK", serviceId, "{}", "reason", "MEDIUM",
                true, "PENDING_APPROVAL", "PASSED", "Policy passed", "expected");
        when(actionRepository.findById(actionId)).thenReturn(Optional.of(action));

        ApiException ex = assertThrows(ApiException.class,
                () -> createController().verifyAction("action-" + actionId,
                        Collections.emptyMap(), operatorRequest()));

        assertEquals("ACTION_NOT_EXECUTED", ex.getCode());
        assertEquals(409, ex.getStatus().value());
    }

    @Test
    void verifyActionSucceedsWhenExecuted() {
        UUID actionId = UUID.randomUUID();
        ActionEntity action = new ActionEntity(actionId, incidentId, UUID.randomUUID(),
                "ROLLBACK", serviceId, "{}", "reason", "MEDIUM",
                true, "EXECUTED", "PASSED", "Policy passed", "expected");
        action.setExecutedAt(LocalDateTime.now().minusSeconds(2));
        when(actionRepository.findById(actionId)).thenReturn(Optional.of(action));
        Map<String, Object> verification = new LinkedHashMap<>();
        verification.put("verificationId", "verify-123");
        verification.put("status", "SUCCESS");
        verification.put("checks", Map.of("kubernetesHealth", "HEALTHY"));
        verification.put("source", "KUBERNETES");
        verification.put("observedAt", java.time.Instant.now().toString());
        when(clusterRuntime.verifyAction(anyString(), anyString())).thenReturn(verification);

        var response = createController().verifyAction("action-" + actionId,
                Collections.emptyMap(), operatorRequest());

        assertEquals(200, response.getStatusCode().value());
        assertEquals("SUCCESS", response.getBody().get("status"));
        assertEquals("VERIFIED", action.getStatus());
    }

    @Test
    void executeActionRejectsMissingPrincipalBeforeRepositoryAccess() {
        ApiException ex = assertThrows(ApiException.class,
                () -> createController().executeAction("action-" + UUID.randomUUID(),
                        new MockHttpServletRequest()));
        assertEquals("UNAUTHORIZED", ex.getCode());
        assertEquals(401, ex.getStatus().value());
        verifyNoInteractions(actionRepository, approvalRepository, clusterRuntime);
    }

    @Test
    void executeActionDeniesProjectMemberWithoutOperationalRole() {
        UUID actionId = UUID.randomUUID();
        ActionEntity action = approvedAction(actionId, "RESTART", "{}");
        when(actionRepository.findById(actionId)).thenReturn(Optional.of(action));
        doThrow(new ApiException("PROJECT_ACCESS_DENIED", "denied", HttpStatus.FORBIDDEN))
                .when(authorization).requireOperational(any(), any());

        ApiException ex = assertThrows(ApiException.class,
                () -> createController().executeAction("action-" + actionId, operatorRequest()));

        assertEquals("PROJECT_ACCESS_DENIED", ex.getCode());
        verifyNoInteractions(clusterRuntime);
    }

    @Test
    void executeActionRejectsMalformedParametersBeforeRuntimeCall() {
        UUID actionId = UUID.randomUUID();
        ActionEntity action = approvedAction(actionId, "SCALE", "{\"replicas\":1.5}");
        ApprovalEntity approval = approvedApproval(action);
        when(actionRepository.findById(actionId)).thenReturn(Optional.of(action));
        when(approvalRepository.findByActionId(actionId)).thenReturn(Optional.of(approval));
        when(actionTransitionService.markBlocked(approval, action, "invalid_action_parameters"))
                .thenReturn(new ActionTransitionService.TransitionOutcome(approval, action, incident,
                        "ACTION_VALIDATION_FAILED", "Invalid", HttpStatus.BAD_REQUEST));

        ApiException ex = assertThrows(ApiException.class,
                () -> createController().executeAction("action-" + actionId, operatorRequest()));

        assertEquals("ACTION_VALIDATION_FAILED", ex.getCode());
        verify(clusterRuntime, never()).executeScale(anyString(), anyInt());
        verify(clusterRuntime, never()).executeRestart(anyString());
        verify(clusterRuntime, never()).executeRollback(anyString(), anyInt());
    }

    @Test
    void executionStopsWhenLiveWorkloadIdentityCannotBeConfirmed() {
        UUID actionId = UUID.randomUUID();
        ActionEntity action = approvedAction(actionId, "RESTART", "{}");
        ApprovalEntity approval = approvedApproval(action);
        when(actionRepository.findById(actionId)).thenReturn(Optional.of(action));
        when(approvalRepository.findByActionId(actionId)).thenReturn(Optional.of(approval));
        when(clusterRuntime.confirmWorkloadIdentity(any())).thenReturn(false);
        when(actionTransitionService.markStale(approval, action, "workload_identity_mismatch"))
                .thenReturn(new ActionTransitionService.TransitionOutcome(approval, action, incident,
                        "APPROVAL_STALE", "mismatch", HttpStatus.CONFLICT));

        ApiException ex = assertThrows(ApiException.class,
                () -> createController().executeAction("action-" + actionId, operatorRequest()));

        assertEquals("APPROVAL_STALE", ex.getCode());
        verify(clusterRuntime, never()).executeRestart(anyString());
    }

    @Test
    void executionStopsWhenFingerprintVersionOrBytesMismatch() {
        UUID actionId = UUID.randomUUID();
        ActionEntity action = approvedAction(actionId, "RESTART", "{}");
        ApprovalEntity approval = approvedApproval(action);
        when(actionRepository.findById(actionId)).thenReturn(Optional.of(action));
        when(approvalRepository.findByActionId(actionId)).thenReturn(Optional.of(approval));
        when(actionTransitionService.fingerprintMatches(any(), any(), any())).thenReturn(false);
        when(actionTransitionService.markStale(approval, action, "approval_fingerprint_mismatch"))
                .thenReturn(new ActionTransitionService.TransitionOutcome(approval, action, incident,
                        "APPROVAL_STALE", "mismatch", HttpStatus.CONFLICT));

        ApiException ex = assertThrows(ApiException.class,
                () -> createController().executeAction("action-" + actionId, operatorRequest()));

        assertEquals("APPROVAL_STALE", ex.getCode());
        verify(clusterRuntime, never()).executeRestart(anyString());
    }

    @Test
    void rollbackHistoryUnavailableMarksApprovalStaleWithoutRuntimeCall() {
        UUID actionId = UUID.randomUUID();
        ActionEntity action = approvedAction(actionId, "ROLLBACK", "{\"targetRevision\":1}");
        ApprovalEntity approval = approvedApproval(action);
        when(actionRepository.findById(actionId)).thenReturn(Optional.of(action));
        when(approvalRepository.findByActionId(actionId)).thenReturn(Optional.of(approval));
        when(clusterRuntime.getRollbackHistory(serviceId.toString())).thenReturn(Optional.empty());
        when(actionTransitionService.markStale(approval, action, "rollback_history_unavailable"))
                .thenReturn(new ActionTransitionService.TransitionOutcome(approval, action, incident,
                        "APPROVAL_STALE", "history unavailable", HttpStatus.CONFLICT));

        ApiException ex = assertThrows(ApiException.class,
                () -> createController().executeAction("action-" + actionId, operatorRequest()));

        assertEquals("APPROVAL_STALE", ex.getCode());
        verify(clusterRuntime, never()).executeRollback(anyString(), anyInt());
    }

    @Test
    void verifyActionRejectsMissingPrincipalBeforeRepositoryAccess() {
        ApiException ex = assertThrows(ApiException.class,
                () -> createController().verifyAction("action-" + UUID.randomUUID(),
                        Collections.emptyMap(), new MockHttpServletRequest()));
        assertEquals("UNAUTHORIZED", ex.getCode());
        verifyNoInteractions(actionRepository, clusterRuntime);
    }

    private ActionEntity approvedAction(UUID actionId, String type, String parameters) {
        ActionEntity action = new ActionEntity(actionId, incidentId, UUID.randomUUID(),
                type, serviceId, parameters, "reason", "MEDIUM", true,
                "APPROVED", "PASSED", "allowed", "healthy");
        return action;
    }

    private ApprovalEntity approvedApproval(ActionEntity action) {
        ApprovalEntity approval = new ApprovalEntity(UUID.randomUUID(), action.getId(), action.getIncidentId());
        approval.setDecision("APPROVED");
        approval.setFingerprintVersion(ActionTransitionService.FINGERPRINT_VERSION);
        approval.setApprovedFingerprint("{\"v\":2}");
        return approval;
    }
}
