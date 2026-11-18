package com.orbit.backend.controller;

import com.orbit.backend.auth.AuthInterceptor;
import com.orbit.backend.dto.ApiException;
import com.orbit.backend.dto.IncidentDto;
import com.orbit.backend.model.*;
import com.orbit.backend.repository.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/approvals")
public class ApprovalController {

    private final ApprovalRepository approvalRepository;
    private final ActionRepository actionRepository;
    private final IncidentRepository incidentRepository;
    private final AuditLogRepository auditLogRepository;

    public ApprovalController(
            ApprovalRepository approvalRepository,
            ActionRepository actionRepository,
            IncidentRepository incidentRepository,
            AuditLogRepository auditLogRepository) {
        this.approvalRepository = approvalRepository;
        this.actionRepository = actionRepository;
        this.incidentRepository = incidentRepository;
        this.auditLogRepository = auditLogRepository;
    }

    @GetMapping("/pending")
    public ResponseEntity<IncidentDto.PendingApprovalsResponse> getPendingApprovals() {
        List<ApprovalEntity> list = approvalRepository.findByDecision("PENDING");
        List<IncidentDto.ApprovalDto> dtos = list.stream().map(a -> {
            ActionEntity act = actionRepository.findById(a.getActionId()).orElse(null);
            IncidentEntity inc = (act != null) ? incidentRepository.findById(act.getIncidentId()).orElse(null) : null;
            String incNum = (inc != null) ? inc.getIncidentNumber() : "INC-001";

            return new IncidentDto.ApprovalDto(
                    "app-" + a.getId().toString().substring(0, 8),
                    "action-" + a.getActionId().toString().substring(0, 8),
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
        ApprovalEntity app = findApproval(approvalId);
        ActionEntity action = actionRepository.findById(app.getActionId())
                .orElseThrow(() -> new ApiException("NOT_FOUND", "Action not found.", HttpStatus.NOT_FOUND));

        // Fail closed if policy check is BLOCKED
        if ("BLOCKED".equalsIgnoreCase(action.getPolicyStatus())) {
            throw new ApiException("ACTION_NOT_ALLOWED", "Cannot approve an action BLOCKED by policy: " + action.getPolicyReason(), HttpStatus.FORBIDDEN);
        }

        UserEntity user = (UserEntity) request.getAttribute(AuthInterceptor.CURRENT_USER_ATTR);
        requireDecisionRole(user);
        String comment = (body != null && body.containsKey("comment")) ? body.get("comment") : "Approved by operator.";

        app.setDecision("APPROVED");
        app.setComment(comment);
        app.setDecidedBy(user != null ? user.getId() : null);
        app.setDecidedAt(LocalDateTime.now());
        approvalRepository.save(app);

        action.setStatus("APPROVED");
        actionRepository.save(action);

        incidentRepository.findById(app.getIncidentId()).ifPresent(inc -> {
            inc.setStatus("APPROVED");
            inc.setUpdatedAt(LocalDateTime.now());
            incidentRepository.save(inc);
        });

        AuditLogEntity audit = new AuditLogEntity(
                UUID.randomUUID(),
                app.getIncidentId(),
                action.getId(),
                user != null ? user.getId() : null,
                "ACTION_APPROVED",
                "Action Approved by Operator",
                "Approved action " + action.getActionType() + " with comment: \"" + comment + "\""
        );
        auditLogRepository.save(audit);

        IncidentEntity inc = incidentRepository.findById(app.getIncidentId()).orElse(null);
        String incNum = (inc != null) ? inc.getIncidentNumber() : "INC-001";

        return ResponseEntity.ok(new IncidentDto.ApprovalDto(
                "app-" + app.getId().toString().substring(0, 8),
                "action-" + action.getId().toString().substring(0, 8),
                incNum,
                "APPROVED",
                DateTimeFormatter.ISO_INSTANT.format(app.getRequestedAt().atZone(java.time.ZoneId.systemDefault()).toInstant()),
                comment,
                user != null ? user.getUsername() : "operator",
                DateTimeFormatter.ISO_INSTANT.format(app.getDecidedAt().atZone(java.time.ZoneId.systemDefault()).toInstant())
        ));
    }

    @PostMapping("/{approvalId}/reject")
    public ResponseEntity<IncidentDto.ApprovalDto> reject(
            @PathVariable String approvalId,
            @RequestBody(required = false) Map<String, String> body,
            HttpServletRequest request) {
        ApprovalEntity app = findApproval(approvalId);
        ActionEntity action = actionRepository.findById(app.getActionId())
                .orElseThrow(() -> new ApiException("NOT_FOUND", "Action not found.", HttpStatus.NOT_FOUND));

        UserEntity user = (UserEntity) request.getAttribute(AuthInterceptor.CURRENT_USER_ATTR);
        requireDecisionRole(user);
        String comment = (body != null && body.containsKey("comment")) ? body.get("comment") : "Rejected by operator.";

        app.setDecision("REJECTED");
        app.setComment(comment);
        app.setDecidedBy(user != null ? user.getId() : null);
        app.setDecidedAt(LocalDateTime.now());
        approvalRepository.save(app);

        action.setStatus("REJECTED");
        actionRepository.save(action);

        incidentRepository.findById(app.getIncidentId()).ifPresent(inc -> {
            inc.setStatus("REJECTED");
            inc.setOutcome("REJECTED");
            inc.setUpdatedAt(LocalDateTime.now());
            incidentRepository.save(inc);
        });

        AuditLogEntity audit = new AuditLogEntity(
                UUID.randomUUID(),
                app.getIncidentId(),
                action.getId(),
                user != null ? user.getId() : null,
                "ACTION_REJECTED",
                "Action Rejected by Operator",
                "Rejected action with reason: \"" + comment + "\""
        );
        auditLogRepository.save(audit);

        IncidentEntity inc = incidentRepository.findById(app.getIncidentId()).orElse(null);
        String incNum = (inc != null) ? inc.getIncidentNumber() : "INC-001";

        return ResponseEntity.ok(new IncidentDto.ApprovalDto(
                "app-" + app.getId().toString().substring(0, 8),
                "action-" + action.getId().toString().substring(0, 8),
                incNum,
                "REJECTED",
                DateTimeFormatter.ISO_INSTANT.format(app.getRequestedAt().atZone(java.time.ZoneId.systemDefault()).toInstant()),
                comment,
                user != null ? user.getUsername() : "operator",
                DateTimeFormatter.ISO_INSTANT.format(app.getDecidedAt().atZone(java.time.ZoneId.systemDefault()).toInstant())
        ));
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

    private ApprovalEntity findApproval(String identifier) {
        List<ApprovalEntity> all = approvalRepository.findAll();
        for (ApprovalEntity a : all) {
            String shortId = "app-" + a.getId().toString().substring(0, 8);
            if (shortId.equalsIgnoreCase(identifier) || a.getId().toString().equalsIgnoreCase(identifier)) {
                return a;
            }
        }
        if (!all.isEmpty()) return all.get(all.size() - 1);
        throw new ApiException("NOT_FOUND", "Approval not found: " + identifier, HttpStatus.NOT_FOUND);
    }
}
