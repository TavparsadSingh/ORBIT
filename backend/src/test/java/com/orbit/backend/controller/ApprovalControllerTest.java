package com.orbit.backend.controller;

import com.orbit.backend.auth.AuthInterceptor;
import com.orbit.backend.dto.ApiException;
import com.orbit.backend.model.*;
import com.orbit.backend.repository.*;
import com.orbit.backend.service.ActionTransitionService;
import com.orbit.backend.service.ProjectAuthorizationService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ApprovalControllerTest {

    private final ApprovalRepository approvalRepository = mock(ApprovalRepository.class);
    private final ActionRepository actionRepository = mock(ActionRepository.class);
    private final IncidentRepository incidentRepository = mock(IncidentRepository.class);
    private final ActionTransitionService transitions = mock(ActionTransitionService.class);
    private final ProjectAuthorizationService authorization = mock(ProjectAuthorizationService.class);
    private final ApprovalController controller = new ApprovalController(
            approvalRepository, actionRepository, incidentRepository, transitions, authorization);

    @AfterEach
    void clearRequestContext() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void viewerCannotReachDecisionService() {
        UUID approvalId = UUID.randomUUID();
        stubBoundIncident(approvalId);
        doThrow(new ApiException("PROJECT_ACCESS_DENIED", "denied", HttpStatus.FORBIDDEN))
                .when(authorization).requireOperational(any(), any());

        ApiException ex = assertThrows(ApiException.class,
                () -> controller.approve("app-" + approvalId, Map.of(), requestWithRole("VIEWER")));

        assertEquals("PROJECT_ACCESS_DENIED", ex.getCode());
        verifyNoInteractions(transitions);
    }

    @Test
    void shortApprovalIdentifierIsInvalid() {
        HttpServletRequest request = requestWithRole("OPERATOR");
        ApiException ex = assertThrows(ApiException.class,
                () -> controller.reject("app-12345678", Map.of(), request));
        assertEquals("INVALID_REQUEST", ex.getCode());
        assertEquals(400, ex.getStatus().value());
        verifyNoInteractions(transitions, approvalRepository);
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
        when(approvalRepository.findById(approvalId)).thenReturn(Optional.of(approval));
        when(actionRepository.findById(actionId)).thenReturn(Optional.of(action));
        when(incidentRepository.findById(incidentId)).thenReturn(Optional.of(incident));
        when(transitions.decideApproval(eq(approvalId), eq(user), eq(true), eq("reviewed")))
                .thenReturn(new ActionTransitionService.TransitionOutcome(approval, action, incident,
                        null, null, null));

        var response = controller.approve("app-" + approvalId, Map.of("comment", "reviewed"), request);

        assertEquals(200, response.getStatusCode().value());
        assertEquals("app-" + approvalId, response.getBody().getId());
        assertEquals("action-" + actionId, response.getBody().getActionId());
        verify(transitions).decideApproval(approvalId, user, true, "reviewed");
    }

    @Test
    void pendingApprovalsAreFilteredToReadableProjects() {
        UserEntity user = new UserEntity(UUID.randomUUID(), "operator", "hash", "OPERATOR", false);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(AuthInterceptor.CURRENT_USER_ATTR, user);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        UUID readableProject = UUID.randomUUID();
        UUID hiddenProject = UUID.randomUUID();
        ApprovalEntity readable = new ApprovalEntity(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        ApprovalEntity hidden = new ApprovalEntity(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        when(approvalRepository.findByDecision("PENDING")).thenReturn(List.of(readable, hidden));

        ActionEntity readableAction = new ActionEntity(readable.getActionId(), readable.getIncidentId(),
                null, "RESTART", UUID.randomUUID(), "{}", "r", "LOW", true, "PENDING_APPROVAL",
                "PASSED", "ok", "healthy");
        ActionEntity hiddenAction = new ActionEntity(hidden.getActionId(), hidden.getIncidentId(),
                null, "RESTART", UUID.randomUUID(), "{}", "r", "LOW", true, "PENDING_APPROVAL",
                "PASSED", "ok", "healthy");
        when(actionRepository.findById(readable.getActionId())).thenReturn(Optional.of(readableAction));
        when(actionRepository.findById(hidden.getActionId())).thenReturn(Optional.of(hiddenAction));
        IncidentEntity readableIncident = new IncidentEntity(readable.getIncidentId(), "INC-A",
                readableProject, readableAction.getTargetServiceId(), "OPERATOR", "test", "test", "PENDING_APPROVAL");
        IncidentEntity hiddenIncident = new IncidentEntity(hidden.getIncidentId(), "INC-B",
                hiddenProject, hiddenAction.getTargetServiceId(), "OPERATOR", "test", "test", "PENDING_APPROVAL");
        when(incidentRepository.findById(readable.getIncidentId())).thenReturn(Optional.of(readableIncident));
        when(incidentRepository.findById(hidden.getIncidentId())).thenReturn(Optional.of(hiddenIncident));
        when(authorization.canRead(readableProject, user)).thenReturn(true);
        when(authorization.canRead(hiddenProject, user)).thenReturn(false);

        var response = controller.getPendingApprovals();

        assertEquals(1, response.getBody().getApprovals().size());
        assertEquals("INC-A", response.getBody().getApprovals().getFirst().getIncidentId());
    }

    private void stubBoundIncident(UUID approvalId) {
        ApprovalEntity approval = new ApprovalEntity(approvalId, UUID.randomUUID(), UUID.randomUUID());
        ActionEntity action = new ActionEntity(approval.getActionId(), approval.getIncidentId(),
                null, "RESTART", UUID.randomUUID(), "{}", "r", "LOW", true, "PENDING_APPROVAL",
                "PASSED", "ok", "healthy");
        IncidentEntity incident = new IncidentEntity(approval.getIncidentId(), "INC-V", UUID.randomUUID(),
                action.getTargetServiceId(), "OPERATOR", "test", "test", "PENDING_APPROVAL");
        when(approvalRepository.findById(approvalId)).thenReturn(Optional.of(approval));
        when(actionRepository.findById(approval.getActionId())).thenReturn(Optional.of(action));
        when(incidentRepository.findById(approval.getIncidentId())).thenReturn(Optional.of(incident));
    }

    private HttpServletRequest requestWithRole(String role) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(AuthInterceptor.CURRENT_USER_ATTR,
                new UserEntity(UUID.randomUUID(), role.toLowerCase(), "hash", role, false));
        return request;
    }
}
