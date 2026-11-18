package com.orbit.backend.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orbit.backend.dto.ApiException;
import com.orbit.backend.dto.IncidentDto;
import com.orbit.backend.model.*;
import com.orbit.backend.repository.*;
import com.orbit.backend.service.ClusterRuntime;
import com.orbit.backend.service.PolicyEngine;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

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
    IncidentRepository incidentRepository;
    @Mock
    ServiceRepository serviceRepository;
    @Mock
    AuditLogRepository auditLogRepository;
    @Mock
    ClusterRuntime clusterRuntime;
    @Mock
    PolicyEngine policyEngine;

    private ActionController createController() {
        return new ActionController(
                actionRepository,
                incidentRepository,
                serviceRepository,
                auditLogRepository,
                clusterRuntime,
                policyEngine,
                objectMapper
        );
    }

    @Test
    void testFindActionReturns404ForUnknownActionId() {
        // Given: No actions in repository
        when(actionRepository.findAll()).thenReturn(Collections.emptyList());

        ActionController controller = createController();

        // When/Then: Should throw 404 ACTION_NOT_FOUND
        ApiException ex = assertThrows(ApiException.class, () ->
                controller.getAction("action-unknown"));
        assertEquals("ACTION_NOT_FOUND", ex.getCode());
        assertEquals(404, ex.getStatus().value());
    }

    @Test
    void testFindActionReturns404ForUnknownActionIdNotFallback() {
        // Given: Some actions exist but not the requested one
        UUID actionId = UUID.randomUUID();
        ActionEntity existingAction = new ActionEntity(
                actionId, UUID.randomUUID(), UUID.randomUUID(),
                "ROLLBACK", UUID.randomUUID(), "{}", "reason", "MEDIUM",
                true, "PENDING_APPROVAL", "PASSED", "Policy passed", "expected");

        when(actionRepository.findAll()).thenReturn(List.of(existingAction));

        ActionController controller = createController();

        // When/Then: Should throw 404 ACTION_NOT_FOUND (not return the last action!)
        ApiException ex = assertThrows(ApiException.class, () ->
                controller.getAction("action-nonexistent"));
        assertEquals("ACTION_NOT_FOUND", ex.getCode());
        assertEquals(404, ex.getStatus().value());
    }

    @Test
    void testVerifyActionReturns409WhenNotExecuted() {
        // Given: Action exists but status is PENDING_APPROVAL (not EXECUTED)
        UUID actionId = UUID.randomUUID();
        UUID incidentId = UUID.randomUUID();
        String shortActionId = "action-" + actionId.toString().substring(0, 8);

        ActionEntity action = new ActionEntity(
                actionId, incidentId, UUID.randomUUID(),
                "ROLLBACK", UUID.randomUUID(), "{}", "reason", "MEDIUM",
                true, "PENDING_APPROVAL", "PASSED", "Policy passed", "expected");

        when(actionRepository.findAll()).thenReturn(List.of(action));

        ActionController controller = createController();

        // When/Then: Should throw 409 ACTION_NOT_EXECUTED
        ApiException ex = assertThrows(ApiException.class, () ->
                controller.verifyAction(shortActionId, Collections.emptyMap()));
        assertEquals("ACTION_NOT_EXECUTED", ex.getCode());
        assertEquals(409, ex.getStatus().value());
        assertTrue(ex.getMessage().contains("EXECUTED"));
    }

    @Test
    void testVerifyActionReturns409WhenActionIsApprovedNotExecuted() {
        // Given: Action exists with status APPROVED (not EXECUTED)
        UUID actionId = UUID.randomUUID();
        UUID incidentId = UUID.randomUUID();
        String shortActionId = "action-" + actionId.toString().substring(0, 8);

        ActionEntity action = new ActionEntity(
                actionId, incidentId, UUID.randomUUID(),
                "ROLLBACK", UUID.randomUUID(), "{}", "reason", "MEDIUM",
                true, "APPROVED", "PASSED", "Policy passed", "expected");

        when(actionRepository.findAll()).thenReturn(List.of(action));

        ActionController controller = createController();

        // When/Then: Should throw 409 ACTION_NOT_EXECUTED
        ApiException ex = assertThrows(ApiException.class, () ->
                controller.verifyAction(shortActionId, Collections.emptyMap()));
        assertEquals("ACTION_NOT_EXECUTED", ex.getCode());
        assertEquals(409, ex.getStatus().value());
    }

    @Test
    void testVerifyActionSucceedsWhenActionIsExecuted() {
        // Given: Action exists with status EXECUTED
        UUID actionId = UUID.randomUUID();
        UUID incidentId = UUID.randomUUID();
        String shortActionId = "action-" + actionId.toString().substring(0, 8);

        ActionEntity action = new ActionEntity(
                actionId, incidentId, UUID.randomUUID(),
                "ROLLBACK", UUID.randomUUID(), "{}", "reason", "MEDIUM",
                true, "EXECUTED", "PASSED", "Policy passed", "expected");

        IncidentEntity incident = new IncidentEntity(
                incidentId, "INC-001", UUID.randomUUID(), UUID.randomUUID(),
                "OPERATOR", "CrashLoopBackOff", "Test", "EXECUTED");

        ServiceEntity service = new ServiceEntity(
                UUID.randomUUID(), UUID.randomUUID(), "orders", "orbit-demo",
                "orders-service", "Deployment", "UNHEALTHY");

        when(actionRepository.findAll()).thenReturn(List.of(action));
        when(incidentRepository.findById(incidentId)).thenReturn(Optional.of(incident));
        when(serviceRepository.findById(any())).thenReturn(Optional.of(service));

        // Mock clusterRuntime.verifyAction to return SUCCESS
        Map<String, Object> verResult = new LinkedHashMap<>();
        verResult.put("verificationId", "verify-123");
        verResult.put("status", "SUCCESS");
        verResult.put("checks", Map.of("kubernetesHealth", "HEALTHY"));
        when(clusterRuntime.verifyAction(anyString(), anyString())).thenReturn(verResult);

        ActionController controller = createController();

        // When: verifyAction is called
        var response = controller.verifyAction(shortActionId, Collections.emptyMap());

        // Then: Should return SUCCESS
        assertEquals(200, response.getStatusCode().value());
        assertEquals("SUCCESS", response.getBody().get("status"));

        // Verify action status updated to VERIFIED
        verify(actionRepository).save(argThat(a ->
                "VERIFIED".equals(a.getStatus())
        ));
    }
}