package com.orbit.backend.controller;

import com.orbit.backend.auth.AuthInterceptor;
import com.orbit.backend.dto.ApiException;
import com.orbit.backend.dto.IncidentDto;
import com.orbit.backend.model.*;
import com.orbit.backend.repository.*;
import com.orbit.backend.service.ActionTransitionService;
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

    public ApprovalController(
            ApprovalRepository approvalRepository,
            ActionRepository actionRepository,
            IncidentRepository incidentRepository,
            ActionTransitionService actionTransitionService) {
        this.approvalRepository = approvalRepository;
        this.actionRepository = actionRepository;
        this.incidentRepository = incidentRepository;
        this.actionTransitionService = actionTransitionService;
    }

    @GetMapping("/pending")
    public ResponseEntity<IncidentDto.PendingApprovalsResponse> getPendingApprovals() {
        List<ApprovalEntity> list = approvalRepository.findByDecision("PENDING");
        List<IncidentDto.ApprovalDto> dtos = list.stream().map(a -> {
            ActionEntity act = actionRepository.findById(a.getActionId()).orElse(null);
            IncidentEntity inc = (act != null) ? incidentRepository.findById(act.getIncidentId()).orElse(null) : null;
            String incNum = (inc != null) ? inc.getIncidentNumber() : "INC-001";

            return new IncidentDto.ApprovalDto(
                    "app-" + a.getId(),
                    "action-" + a.getActionId(),
                    incNum,
                    a.getDecision(),
                    DateTimeFormatter.ISO_INSTANT.format(a.getRequestedAt().atZone(java.time.ZoneId.systemDefault()).toInstant()),
                    a.getComment(),
                    null,
                    null
            );
        }).collect(Collectors.toList());

        return ResponseEntity.ok(new IncidentDto.PendingApprovalsResponse(dtos));
    }

    @PostMapping("/{approvalId}/approve")
    public ResponseEntity<IncidentDto.ApprovalDto> approve(
            @PathVariable String approvalId,
            @RequestBody(required = false) Map<String, String> body,
            HttpServletRequest request) {
        UserEntity user = (UserEntity) request.getAttribute(AuthInterceptor.CURRENT_USER_ATTR);
        requireDecisionRole(user);
        String comment = (body != null && body.containsKey("comment")) ? body.get("comment") : "Approved by operator.";
        ActionTransitionService.TransitionOutcome outcome = actionTransitionService.decideApproval(
                parseApprovalId(approvalId), user, true, comment);
        outcome.throwIfFailed();
        return ResponseEntity.ok(toDto(outcome, user));
    }

    @PostMapping("/{approvalId}/reject")
    public ResponseEntity<IncidentDto.ApprovalDto> reject(
            @PathVariable String approvalId,
            @RequestBody(required = false) Map<String, String> body,
            HttpServletRequest request) {
        UserEntity user = (UserEntity) request.getAttribute(AuthInterceptor.CURRENT_USER_ATTR);
        requireDecisionRole(user);
        String comment = (body != null && body.containsKey("comment")) ? body.get("comment") : "Rejected by operator.";
        ActionTransitionService.TransitionOutcome outcome = actionTransitionService.decideApproval(
                parseApprovalId(approvalId), user, false, comment);
        outcome.throwIfFailed();
        return ResponseEntity.ok(toDto(outcome, user));
    }

    /**
     * SEC-01/SEC-02: approval decisions require an authorised human role.
     * VIEWER (or a missing role) must never be able to authorise a mutation.
     */
    private void requireDecisionRole(UserEntity user) {
        if (user == null) {
            throw new ApiException("UNAUTHORIZED", "Authentication required to decide an approval.", HttpStatus.UNAUTHORIZED);
        }
        String role = user.getRole() != null ? user.getRole().trim().toUpperCase() : "";
        if (!role.equals("OPERATOR") && !role.equals("ADMIN") && !role.equals("ADMINISTRATOR")) {
            throw new ApiException(
                    "ROLE_NOT_AUTHORIZED",
                    "Only OPERATOR or ADMIN roles may approve or reject actions.",
                    HttpStatus.FORBIDDEN
            );
        }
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
                DateTimeFormatter.ISO_INSTANT.format(approval.getRequestedAt().atZone(java.time.ZoneId.systemDefault()).toInstant()),
                approval.getComment(), user.getUsername(),
                DateTimeFormatter.ISO_INSTANT.format(approval.getDecidedAt().atZone(java.time.ZoneId.systemDefault()).toInstant()));
    }
}
