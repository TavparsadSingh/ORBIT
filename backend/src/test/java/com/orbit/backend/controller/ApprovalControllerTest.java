package com.orbit.backend.controller;

import com.orbit.backend.auth.AuthInterceptor;
import com.orbit.backend.dto.ApiException;
import com.orbit.backend.model.*;
import com.orbit.backend.repository.*;
import com.orbit.backend.service.ActionTransitionService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ApprovalControllerTest {

    private final ApprovalRepository approvalRepository = mock(ApprovalRepository.class);
    private final ActionRepository actionRepository = mock(ActionRepository.class);
    private final IncidentRepository incidentRepository = mock(IncidentRepository.class);
    private final ActionTransitionService transitions = mock(ActionTransitionService.class);
    private final ApprovalController controller = new ApprovalController(
            approvalRepository, actionRepository, incidentRepository, transitions);

    @Test
    void viewerCannotReachDecisionService() {
        HttpServletRequest request = requestWithRole("VIEWER");
        ApiException ex = assertThrows(ApiException.class,
                () -> controller.approve("app-" + UUID.randomUUID(), Map.of(), request));
        assertEquals("ROLE_NOT_AUTHORIZED", ex.getCode());
        verifyNoInteractions(transitions);
    }

    @Test
    void shortApprovalIdentifierIsInvalid() {
        HttpServletRequest request = requestWithRole("OPERATOR");
        ApiException ex = assertThrows(ApiException.class,
                () -> controller.reject("app-12345678", Map.of(), request));
        assertEquals("INVALID_REQUEST", ex.getCode());
        assertEquals(400, ex.getStatus().value());
        verifyNoInteractions(transitions);
    }

    @Test
    void approveDelegatesCanonicalIdAndReturnsFullIdentifiers() {
        UUID approvalId = UUID.randomUUID();
        UUID actionId = UUID.randomUUID();
        UUID incidentId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UserEntity user = new UserEntity(userId, "operator", "hash", "OPERATOR", false);
        HttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(AuthInterceptor.CURRENT_USER_ATTR, user);

        ApprovalEntity approval = new ApprovalEntity(approvalId, actionId, incidentId);
        approval.setDecision("APPROVED");
        approval.setComment("reviewed");
        approval.setDecidedAt(LocalDateTime.now());
        ActionEntity action = new ActionEntity(actionId, incidentId, UUID.randomUUID(),
                "RESTART", UUID.randomUUID(), "{}", "reason", "LOW", true,
                "APPROVED", "PASSED", "allowed", "healthy");
        IncidentEntity incident = new IncidentEntity(incidentId, "INC-TEST", UUID.randomUUID(),
                action.getTargetServiceId(), "OPERATOR", "test", "test", "APPROVED");
        when(transitions.decideApproval(eq(approvalId), eq(user), eq(true), eq("reviewed")))
                .thenReturn(new ActionTransitionService.TransitionOutcome(approval, action, incident,
                        null, null, null));

        var response = controller.approve("app-" + approvalId, Map.of("comment", "reviewed"), request);

        assertEquals(200, response.getStatusCode().value());
        assertEquals("app-" + approvalId, response.getBody().getId());
        assertEquals("action-" + actionId, response.getBody().getActionId());
        verify(transitions).decideApproval(approvalId, user, true, "reviewed");
    }

    private HttpServletRequest requestWithRole(String role) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(AuthInterceptor.CURRENT_USER_ATTR,
                new UserEntity(UUID.randomUUID(), role.toLowerCase(), "hash", role, false));
        return request;
    }
}
