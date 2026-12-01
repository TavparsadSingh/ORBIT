package com.orbit.backend.controller;

import com.orbit.backend.auth.AuthInterceptor;
import com.orbit.backend.dto.ApiException;
import com.orbit.backend.dto.IncidentDto;
import com.orbit.backend.model.*;
import com.orbit.backend.repository.*;
import com.orbit.backend.service.ActionTransitionService;
import com.orbit.backend.service.ProjectAuthorizationService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/approvals")
public class ApprovalController {

    private final ApprovalRepository approvalRepository;
    private final ActionRepository actionRepository;
    private final IncidentRepository incidentRepository;
    private final ActionTransitionService actionTransitionService;
    private final ProjectAuthorizationService authorization;

    public ApprovalController(
            ApprovalRepository approvalRepository,
            ActionRepository actionRepository,
            IncidentRepository incidentRepository,
            ActionTransitionService actionTransitionService,
            ProjectAuthorizationService authorization) {
        this.approvalRepository = approvalRepository;
        this.actionRepository = actionRepository;
        this.incidentRepository = incidentRepository;
        this.actionTransitionService = actionTransitionService;
        this.authorization = authorization;
    }

    @GetMapping("/pending")
    public ResponseEntity<IncidentDto.PendingApprovalsResponse> getPendingApprovals() {
        UserEntity user = ProjectAuthorizationService.currentUser();
        authorization.requireAuthenticated(user);
        List<ApprovalEntity> list = approvalRepository.findByDecision("PENDING");
        List<IncidentDto.ApprovalDto> dtos = list.stream().map(a -> {
            ActionEntity action = actionRepository.findById(a.getActionId()).orElse(null);
            IncidentEntity incident = (action != null)
                    ? incidentRepository.findById(action.getIncidentId()).orElse(null) : null;
            if (action == null || incident == null
                    || !authorization.canRead(incident.getProjectId(), user)) {
                return null;
            }
            return new IncidentDto.ApprovalDto(
                    "app-" + a.getId(),
                    "action-" + a.getActionId(),
                    incident.getIncidentNumber(),
                    a.getDecision(),
                    DateTimeFormatter.ISO_INSTANT.format(a.getRequestedAt()
                            .atZone(java.time.ZoneId.systemDefault()).toInstant()),
                    a.getComment(),
                    null,
                    null
            );
        }).filter(Objects::nonNull).collect(Collectors.toList());

        return ResponseEntity.ok(new IncidentDto.PendingApprovalsResponse(dtos));
    }

    @PostMapping("/{approvalId}/approve")
    public ResponseEntity<IncidentDto.ApprovalDto> approve(
            @PathVariable String approvalId,
            @RequestBody(required = false) Map<String, String> body,
            HttpServletRequest request) {
        UserEntity user = (UserEntity) request.getAttribute(AuthInterceptor.CURRENT_USER_ATTR);
        UUID id = parseApprovalId(approvalId);
        authorizeDecision(id, user);
        String comment = (body != null && body.containsKey("comment")) ? body.get("comment") : "Approved by operator.";
        ActionTransitionService.TransitionOutcome outcome = actionTransitionService.decideApproval(
                id, user, true, comment);
        outcome.throwIfFailed();
        return ResponseEntity.ok(toDto(outcome, user));
    }

    @PostMapping("/{approvalId}/reject")
    public ResponseEntity<IncidentDto.ApprovalDto> reject(
            @PathVariable String approvalId,
            @RequestBody(required = false) Map<String, String> body,
            HttpServletRequest request) {
        UserEntity user = (UserEntity) request.getAttribute(AuthInterceptor.CURRENT_USER_ATTR);
        UUID id = parseApprovalId(approvalId);
        authorizeDecision(id, user);
        String comment = (body != null && body.containsKey("comment")) ? body.get("comment") : "Rejected by operator.";
        ActionTransitionService.TransitionOutcome outcome = actionTransitionService.decideApproval(
                id, user, false, comment);
        outcome.throwIfFailed();
        return ResponseEntity.ok(toDto(outcome, user));
    }

    private void authorizeDecision(UUID approvalId, UserEntity user) {
        authorization.requireAuthenticated(user);
        ApprovalEntity approval = approvalRepository.findById(approvalId)
                .orElseThrow(() -> new ApiException("NOT_FOUND", "Approval not found.", HttpStatus.NOT_FOUND));
        ActionEntity action = actionRepository.findById(approval.getActionId())
                .orElseThrow(() -> new ApiException("NOT_FOUND", "Action not found.", HttpStatus.NOT_FOUND));
        IncidentEntity incident = incidentRepository.findById(action.getIncidentId())
                .orElseThrow(() -> new ApiException("NOT_FOUND", "Incident not found.", HttpStatus.NOT_FOUND));
        authorization.requireOperational(incident.getProjectId(), user);
    }

    private UUID parseApprovalId(String identifier) {
        String pattern = "app-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
        if (identifier == null || !identifier.matches(pattern)) {
            throw new ApiException("INVALID_REQUEST", "Identifier must be a canonical lowercase app- UUID.",
                    HttpStatus.BAD_REQUEST);
        }
        return UUID.fromString(identifier.substring("app-".length()));
    }

    private IncidentDto.ApprovalDto toDto(ActionTransitionService.TransitionOutcome outcome, UserEntity user) {
        ApprovalEntity approval = outcome.approval();
        ActionEntity action = outcome.action();
        IncidentEntity incident = outcome.incident();
        return new IncidentDto.ApprovalDto(
                "app-" + approval.getId(), "action-" + action.getId(), incident.getIncidentNumber(),
                approval.getDecision(),
                DateTimeFormatter.ISO_INSTANT.format(approval.getRequestedAt()
                        .atZone(java.time.ZoneId.systemDefault()).toInstant()),
                approval.getComment(), user.getUsername(),
                DateTimeFormatter.ISO_INSTANT.format(approval.getDecidedAt()
                        .atZone(java.time.ZoneId.systemDefault()).toInstant()));
    }
}
