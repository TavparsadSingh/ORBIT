package com.orbit.backend.controller;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.orbit.backend.dto.ApiException;
import com.orbit.backend.dto.IncidentDto;
import com.orbit.backend.model.*;
import com.orbit.backend.repository.*;
import com.orbit.backend.service.ClusterRuntime;
import com.orbit.backend.service.PolicyEngine;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@RestController
@RequestMapping("/api/v1/actions")
public class ActionController {

    private final ActionRepository actionRepository;
    private final IncidentRepository incidentRepository;
    private final ServiceRepository serviceRepository;
    private final AuditLogRepository auditLogRepository;
    private final ClusterRuntime clusterRuntime;
    private final PolicyEngine policyEngine;
    private final ObjectMapper objectMapper;

    public ActionController(
            ActionRepository actionRepository,
            IncidentRepository incidentRepository,
            ServiceRepository serviceRepository,
            AuditLogRepository auditLogRepository,
            ClusterRuntime clusterRuntime,
            PolicyEngine policyEngine,
            ObjectMapper objectMapper) {
        this.actionRepository = actionRepository;
        this.incidentRepository = incidentRepository;
        this.serviceRepository = serviceRepository;
        this.auditLogRepository = auditLogRepository;
        this.clusterRuntime = clusterRuntime;
        this.policyEngine = policyEngine;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/{actionId}")
    public ResponseEntity<IncidentDto.ActionResource> getAction(@PathVariable String actionId) {
        ActionEntity a = findAction(actionId);
        IncidentEntity inc = incidentRepository.findById(a.getIncidentId()).orElse(null);
        String incNum = (inc != null) ? inc.getIncidentNumber() : "INC-001";

        IncidentDto.PolicyEvaluation policy = new IncidentDto.PolicyEvaluation(
                a.getPolicyStatus(),
                a.isApprovalRequired(),
                a.getPolicyReason()
        );

        IncidentDto.ActionResource dto = new IncidentDto.ActionResource(
                "action-" + a.getId().toString().substring(0, 8),
                incNum,
                a.getActionType(),
                a.getTargetServiceId().toString(),
                a.getRiskLevel(),
                a.isApprovalRequired(),
                a.getReason(),
                a.getStatus(),
                policy,
                a.getExpectedVerification(),
                DateTimeFormatter.ISO_INSTANT.format(a.getCreatedAt().atZone(java.time.ZoneId.systemDefault()).toInstant()),
                DateTimeFormatter.ISO_INSTANT.format(a.getCreatedAt().atZone(java.time.ZoneId.systemDefault()).toInstant())
        );

        return ResponseEntity.ok(dto);
    }

    @PostMapping("/{actionId}/execute")
    public ResponseEntity<IncidentDto.ActionResource> executeAction(@PathVariable String actionId) {
        ActionEntity a = findAction(actionId);
        IncidentEntity inc = incidentRepository.findById(a.getIncidentId()).orElse(null);
        String incNum = (inc != null) ? inc.getIncidentNumber() : "INC-001";

        // Security check: Fail closed if BLOCKED
        if ("BLOCKED".equalsIgnoreCase(a.getPolicyStatus())) {
            throw new ApiException(
                    "ACTION_NOT_ALLOWED",
                    "Execution BLOCKED by cluster safety policy: " + a.getPolicyReason(),
                    HttpStatus.FORBIDDEN
            );
        }

        // Security check: Must be APPROVED
        if (!"APPROVED".equalsIgnoreCase(a.getStatus())) {
            throw new ApiException(
                    "APPROVAL_REQUIRED",
                    "Action has not been approved by an authorized human operator.",
                    HttpStatus.FORBIDDEN
            );
        }

        // Parse parameters
        Map<String, Object> params = new HashMap<>();
        try {
            params = objectMapper.readValue(a.getParameters(), new TypeReference<Map<String, Object>>() {});
        } catch (Exception ignored) {}

        String serviceIdStr = a.getTargetServiceId().toString();
        String actionType = a.getActionType().toUpperCase();

        // Execute controlled tool against ClusterRuntime
        if ("SCALE".equals(actionType)) {
            int replicas = 3;
            if (params.containsKey("replicas")) {
                Object r = params.get("replicas");
                replicas = (r instanceof Number) ? ((Number) r).intValue() : Integer.parseInt(r.toString());
            }
            clusterRuntime.executeScale(serviceIdStr, replicas);
        } else if ("RESTART".equals(actionType)) {
            clusterRuntime.executeRestart(serviceIdStr);
        } else {
            // Default: ROLLBACK
            int rev = 1;
            if (params.containsKey("targetRevision")) {
                Object r = params.get("targetRevision");
                rev = (r instanceof Number) ? ((Number) r).intValue() : Integer.parseInt(r.toString());
            }
            clusterRuntime.executeRollback(serviceIdStr, rev);
        }

        a.setStatus("EXECUTED");
        a.setExecutedAt(LocalDateTime.now());
        actionRepository.save(a);

        if (inc != null) {
            inc.setStatus("EXECUTED");
            inc.setUpdatedAt(LocalDateTime.now());
            incidentRepository.save(inc);
        }

        AuditLogEntity audit = new AuditLogEntity(
                UUID.randomUUID(),
                a.getIncidentId(),
                a.getId(),
                null,
                "ACTION_EXECUTED",
                "Action Executed: " + a.getActionType(),
                "Controlled execution applied: " + a.getActionType() + " on service " + serviceIdStr
        );
        auditLogRepository.save(audit);

        return getAction(actionId);
    }

    @PostMapping("/{actionId}/simulate-policy")
    public ResponseEntity<IncidentDto.ActionResource> simulatePolicy(
            @PathVariable String actionId,
            @RequestBody Map<String, Object> req) {
        ActionEntity a = findAction(actionId);

        String type = (String) req.getOrDefault("actionType", a.getActionType());
        Map<String, Object> params = (Map<String, Object>) req.getOrDefault("parameters", new HashMap<>());

        PolicyEngine.PolicyResult result = policyEngine.evaluatePolicy(type, params);
        a.setPolicyStatus(result.getResult());
        a.setPolicyReason(result.getReason());
        actionRepository.save(a);

        return getAction(actionId);
    }

    @PostMapping("/{actionId}/verify")
    public ResponseEntity<Map<String, Object>> verifyAction(
            @PathVariable String actionId,
            @RequestBody(required = false) Map<String, Object> body) {
        ActionEntity a = findAction(actionId);
        IncidentEntity inc = incidentRepository.findById(a.getIncidentId()).orElse(null);

        // SEC-05/SEC-10: Enforce EXECUTED precondition on verification.
        // Reject non-EXECUTED actions with 409 so unapproved/unexecuted actions cannot mark incident RESOLVED.
        if (!"EXECUTED".equalsIgnoreCase(a.getStatus())) {
            throw new ApiException(
                    "ACTION_NOT_EXECUTED",
                    "Cannot verify action " + actionId + ": action status is '" + a.getStatus() + "', expected 'EXECUTED'.",
                    HttpStatus.CONFLICT
            );
        }

        String verifyMode = (body != null && body.get("verifyMode") != null)
                ? body.get("verifyMode").toString()
                : "AUTO";

        Map<String, Object> verResult = clusterRuntime.verifyAction(a.getTargetServiceId().toString(), verifyMode);
        String status = (String) verResult.get("status");

        if ("SUCCESS".equalsIgnoreCase(status)) {
            a.setStatus("VERIFIED");
            actionRepository.save(a);

            if (inc != null) {
                inc.setStatus("RESOLVED");
                inc.setOutcome("RESOLVED");
                inc.setResolvedAt(LocalDateTime.now());
                inc.setUpdatedAt(LocalDateTime.now());
                incidentRepository.save(inc);
            }

            // Heal service in DB
            serviceRepository.findById(a.getTargetServiceId()).ifPresent(s -> {
                s.setStatus("HEALTHY");
                s.setUpdatedAt(LocalDateTime.now());
                serviceRepository.save(s);
            });
        } else if ("INCONCLUSIVE".equalsIgnoreCase(status)) {
            // Recovery could not be confirmed: halt automation, keep executed action,
            // let the operator re-diagnose with fresh evidence (SRS §14).
            a.setStatus("INCONCLUSIVE");
            actionRepository.save(a);

            if (inc != null) {
                inc.setStatus("INCONCLUSIVE");
                inc.setOutcome("INCONCLUSIVE");
                inc.setUpdatedAt(LocalDateTime.now());
                incidentRepository.save(inc);
            }

            serviceRepository.findById(a.getTargetServiceId()).ifPresent(s -> {
                s.setStatus("DEGRADED");
                s.setUpdatedAt(LocalDateTime.now());
                serviceRepository.save(s);
            });
        } else {
            a.setStatus("FAILED");
            actionRepository.save(a);

            if (inc != null) {
                inc.setStatus("FAILED");
                inc.setOutcome("FAILED");
                inc.setUpdatedAt(LocalDateTime.now());
                incidentRepository.save(inc);
            }

            serviceRepository.findById(a.getTargetServiceId()).ifPresent(s -> {
                s.setStatus("UNHEALTHY");
                s.setUpdatedAt(LocalDateTime.now());
                serviceRepository.save(s);
            });
        }

        AuditLogEntity audit = new AuditLogEntity(
                UUID.randomUUID(),
                a.getIncidentId(),
                a.getId(),
                null,
                "VERIFICATION_COMPLETED",
                "Verification Completed: " + status,
                "Fresh telemetry evaluation returned: " + status + " (" + verResult.get("checks") + ")"
        );
        auditLogRepository.save(audit);

        return ResponseEntity.ok(verResult);
    }

    private ActionEntity findAction(String identifier) {
        List<ActionEntity> all = actionRepository.findAll();
        for (ActionEntity a : all) {
            String shortId = "action-" + a.getId().toString().substring(0, 8);
            if (shortId.equalsIgnoreCase(identifier) || a.getId().toString().equalsIgnoreCase(identifier)) {
                return a;
            }
        }
        throw new ApiException("ACTION_NOT_FOUND", "Action not found: " + identifier, HttpStatus.NOT_FOUND);
    }
}
