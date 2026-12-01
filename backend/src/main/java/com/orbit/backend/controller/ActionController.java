package com.orbit.backend.controller;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.orbit.backend.auth.AuthInterceptor;
import com.orbit.backend.dto.ApiException;
import com.orbit.backend.dto.IncidentDto;
import com.orbit.backend.model.*;
import com.orbit.backend.repository.*;
import com.orbit.backend.service.ClusterRuntime;
import com.orbit.backend.service.ClusterTargetService;
import com.orbit.backend.service.ActionTransitionService;
import com.orbit.backend.service.PolicyEngine;
import com.orbit.backend.service.ProjectAuthorizationService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import jakarta.servlet.http.HttpServletRequest;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@RestController
@RequestMapping("/api/v1/actions")
public class ActionController {

    private final ActionRepository actionRepository;
    private final ApprovalRepository approvalRepository;
    private final IncidentRepository incidentRepository;
    private final ServiceRepository serviceRepository;
    private final ClusterTargetRepository targetRepository;
    private final AuditLogRepository auditLogRepository;
    private final ClusterRuntime clusterRuntime;
    private final PolicyEngine policyEngine;
    private final ActionTransitionService actionTransitionService;
    private final ClusterTargetService targetService;
    private final ProjectAuthorizationService authorization;
    private final ObjectMapper objectMapper;

    public ActionController(
            ActionRepository actionRepository,
            ApprovalRepository approvalRepository,
            IncidentRepository incidentRepository,
            ServiceRepository serviceRepository,
            ClusterTargetRepository targetRepository,
            AuditLogRepository auditLogRepository,
            ClusterRuntime clusterRuntime,
            PolicyEngine policyEngine,
            ActionTransitionService actionTransitionService,
            ClusterTargetService targetService,
            ProjectAuthorizationService authorization,
            ObjectMapper objectMapper) {
        this.actionRepository = actionRepository;
        this.approvalRepository = approvalRepository;
        this.incidentRepository = incidentRepository;
        this.serviceRepository = serviceRepository;
        this.targetRepository = targetRepository;
        this.auditLogRepository = auditLogRepository;
        this.clusterRuntime = clusterRuntime;
        this.policyEngine = policyEngine;
        this.actionTransitionService = actionTransitionService;
        this.targetService = targetService;
        this.authorization = authorization;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/{actionId}")
    public ResponseEntity<IncidentDto.ActionResource> getAction(@PathVariable String actionId) {
        ActionEntity a = findAction(actionId);
        IncidentEntity inc = incidentRepository.findById(a.getIncidentId())
                .orElseThrow(() -> new ApiException("NOT_FOUND", "Incident not found.", HttpStatus.NOT_FOUND));
        authorization.requireRead(inc.getProjectId(), ProjectAuthorizationService.currentUser());
        String incNum = inc.getIncidentNumber();

        IncidentDto.PolicyEvaluation policy = new IncidentDto.PolicyEvaluation(
                a.getPolicyStatus(),
                a.isApprovalRequired(),
                a.getPolicyReason()
        );

        IncidentDto.ActionResource dto = new IncidentDto.ActionResource(
                "action-" + a.getId(),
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
    public ResponseEntity<IncidentDto.ActionResource> executeAction(
            @PathVariable String actionId, HttpServletRequest request) {
        UserEntity user = (UserEntity) request.getAttribute(AuthInterceptor.CURRENT_USER_ATTR);
        requireAuthenticated(user);
        ActionEntity a = findAction(actionId);
        IncidentEntity inc = incidentRepository.findById(a.getIncidentId())
                .orElseThrow(() -> new ApiException("NOT_FOUND", "Incident not found.", HttpStatus.NOT_FOUND));
        authorization.requireOperational(inc.getProjectId(), user);

        ApprovalEntity approval = approvalRepository.findByActionId(a.getId()).orElseThrow(() ->
                new ApiException("APPROVAL_REQUIRED", "No approval is bound to this action.", HttpStatus.FORBIDDEN));
        if (!a.getId().equals(approval.getActionId()) || !"APPROVED".equalsIgnoreCase(approval.getDecision())) {
            throw new ApiException("APPROVAL_REQUIRED", "A matching approved decision is required.", HttpStatus.FORBIDDEN);
        }

        // Security check: Fail closed if BLOCKED
        if ("BLOCKED".equalsIgnoreCase(a.getPolicyStatus())) {
            actionTransitionService.markBlocked(approval, a, "policy_blocked").throwIfFailed();
        }

        // Security check: Must be APPROVED
        if (!"APPROVED".equalsIgnoreCase(a.getStatus())) {
            throw new ApiException(
                    "APPROVAL_REQUIRED",
                    "Action has not been approved by an authorized human operator.",
                    HttpStatus.FORBIDDEN
            );
        }

        ServiceEntity service = serviceRepository.findById(a.getTargetServiceId()).orElse(null);
        if (service == null || service.getClusterTargetId() == null) {
            actionTransitionService.markStale(approval, a, "service_identity_unavailable").throwIfFailed();
        }
        ClusterTargetEntity target = targetRepository.findById(service.getClusterTargetId()).orElse(null);
        if (target == null || !target.isEnabled()) {
            actionTransitionService.markStale(approval, a, "target_unavailable").throwIfFailed();
        }
        ClusterRuntime.WorkloadRegistration registration;
        try {
            registration = targetService.registrationFor(service, target);
        } catch (RuntimeException invalidTarget) {
            actionTransitionService.markStale(approval, a, "target_identity_invalid").throwIfFailed();
            throw new ApiException("APPROVAL_STALE", "Target identity is invalid.", HttpStatus.CONFLICT);
        }
        if (!clusterRuntime.confirmWorkloadIdentity(registration)) {
            actionTransitionService.markStale(approval, a, "workload_identity_mismatch").throwIfFailed();
        }
        if (!actionTransitionService.fingerprintMatches(approval, a, service)) {
            actionTransitionService.markStale(approval, a, "approval_fingerprint_mismatch").throwIfFailed();
        }

        ActionInput input;
        try {
            input = validateActionInput(a);
        } catch (ApiException invalid) {
            if ("ACTION_VALIDATION_FAILED".equals(invalid.getCode())
                    && invalid.getStatus() == HttpStatus.CONFLICT) {
                actionTransitionService.markStale(approval, a, "rollback_history_unavailable").throwIfFailed();
            }
            actionTransitionService.markBlocked(approval, a, "invalid_action_parameters").throwIfFailed();
            throw invalid;
        }
        PolicyEngine.PolicyResult currentPolicy;
        try {
            currentPolicy = policyEngine.evaluatePolicy(input.actionType(), input.parameters());
        } catch (RuntimeException unavailable) {
            actionTransitionService.markStale(approval, a, "policy_unavailable").throwIfFailed();
            throw new ApiException("APPROVAL_STALE", "Current policy is unavailable.", HttpStatus.CONFLICT);
        }
        if ("BLOCKED".equalsIgnoreCase(currentPolicy.getResult())) {
            actionTransitionService.markBlocked(approval, a, "policy_blocked").throwIfFailed();
        }

        String serviceIdStr = a.getTargetServiceId().toString();

        // Execute controlled tool against ClusterRuntime
        try {
            switch (input.actionType()) {
                case "SCALE" -> clusterRuntime.executeScale(serviceIdStr, (Integer) input.parameters().get("replicas"));
                case "RESTART" -> clusterRuntime.executeRestart(serviceIdStr);
                case "ROLLBACK" -> clusterRuntime.executeRollback(
                        serviceIdStr, (Integer) input.parameters().get("targetRevision"));
                default -> throw new IllegalStateException("validated action type was not allow-listed");
            }
        } catch (RuntimeException e) {
            actionTransitionService.markExecutionUncertain(a).throwIfFailed();
        }

        actionTransitionService.markExecuted(a, user).throwIfFailed();

        return getAction(actionId);
    }

    private ActionInput validateActionInput(ActionEntity action) {
        String type = action.getActionType() == null ? ""
                : action.getActionType().trim().toUpperCase(Locale.ROOT);
        JsonNode parameters;
        try {
            parameters = objectMapper.reader()
                    .with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .readTree(action.getParameters());
        } catch (Exception e) {
            throw invalidActionParameters();
        }
        if (parameters == null || !parameters.isObject()) throw invalidActionParameters();

        Map<String, Object> values = new LinkedHashMap<>();
        switch (type) {
            case "RESTART" -> {
                if (!parameters.isEmpty()) throw invalidActionParameters();
            }
            case "SCALE" -> {
                JsonNode replicas = parameters.get("replicas");
                if (parameters.size() != 1 || replicas == null || !replicas.isIntegralNumber()
                        || !replicas.canConvertToInt() || replicas.intValue() < 1 || replicas.intValue() > 5) {
                    throw invalidActionParameters();
                }
                values.put("replicas", replicas.intValue());
            }
            case "ROLLBACK" -> {
                JsonNode targetRevision = parameters.get("targetRevision");
                if (parameters.size() != 1 || targetRevision == null || !targetRevision.isIntegralNumber()
                        || !targetRevision.canConvertToInt() || targetRevision.intValue() < 1) {
                    throw invalidActionParameters();
                }
                ClusterRuntime.RollbackHistory history = clusterRuntime.getRollbackHistory(
                        action.getTargetServiceId().toString()).orElseThrow(() ->
                        new ApiException("ACTION_VALIDATION_FAILED",
                                "Current rollout history is unavailable; rollback is blocked.", HttpStatus.CONFLICT));
                int revision = targetRevision.intValue();
                if (revision >= history.currentRevision() || !history.availableRevisions().contains(revision)) {
                    throw invalidActionParameters();
                }
                values.put("targetRevision", revision);
            }
            default -> throw invalidActionParameters();
        }
        return new ActionInput(type, Map.copyOf(values));
    }

    private ApiException invalidActionParameters() {
        return new ApiException("ACTION_VALIDATION_FAILED",
                "Action type or parameters do not match the exact allow-listed schema.", HttpStatus.BAD_REQUEST);
    }

    private void requireAuthenticated(UserEntity user) {
        if (user == null) {
            throw new ApiException("UNAUTHORIZED", "Authentication required for this action.",
                    HttpStatus.UNAUTHORIZED);
        }
    }

    private record ActionInput(String actionType, Map<String, Object> parameters) { }

    @PostMapping("/{actionId}/verify")
    @Transactional
    public ResponseEntity<Map<String, Object>> verifyAction(
            @PathVariable String actionId,
            @RequestBody(required = false) Map<String, Object> body,
            HttpServletRequest request) {
        UserEntity user = (UserEntity) request.getAttribute(AuthInterceptor.CURRENT_USER_ATTR);
        requireAuthenticated(user);
        ActionEntity a = findAction(actionId);
        IncidentEntity inc = incidentRepository.findById(a.getIncidentId())
                .orElseThrow(() -> new ApiException("NOT_FOUND", "Incident not found.", HttpStatus.NOT_FOUND));
        authorization.requireOperational(inc.getProjectId(), user);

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

        Map<String, Object> verResult;
        try {
            verResult = new LinkedHashMap<>(clusterRuntime.verifyAction(a.getTargetServiceId().toString(), verifyMode));
        } catch (RuntimeException unavailable) {
            verResult = new LinkedHashMap<>();
            verResult.put("status", "INCONCLUSIVE");
            verResult.put("checks", Map.of());
            verResult.put("source", "UNAVAILABLE");
            verResult.put("observedAt", null);
            verResult.put("unavailableReason", "verification_source_unavailable");
        }

        String observedAtValue = Objects.toString(verResult.get("observedAt"), null);
        Instant observedAt = null;
        try {
            if (observedAtValue != null) observedAt = Instant.parse(observedAtValue);
        } catch (RuntimeException ignored) { }
        Instant executedAt = a.getExecutedAt() == null ? null
                : a.getExecutedAt().atZone(java.time.ZoneId.systemDefault()).toInstant();
        String source = Objects.toString(verResult.get("source"), "");
        String status = Objects.toString(verResult.get("status"), "").toUpperCase(Locale.ROOT);
        if (observedAt == null || executedAt == null || !observedAt.isAfter(executedAt)
                || !Set.of("KUBERNETES", "SIMULATOR").contains(source)
                || !Set.of("SUCCESS", "FAILED", "INCONCLUSIVE").contains(status)) {
            status = "INCONCLUSIVE";
            verResult.put("status", status);
            verResult.putIfAbsent("unavailableReason", "fresh_verification_observation_required");
        }
        verResult.put("status", status);
        verResult.put("actionId", "action-" + a.getId());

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

        try {
            Map<String, Object> executionResult = new LinkedHashMap<>();
            if (a.getExecutionResult() != null && !a.getExecutionResult().isBlank()) {
                JsonNode previous = objectMapper.readTree(a.getExecutionResult());
                if (previous.isObject()) previous.fields().forEachRemaining(entry ->
                        executionResult.put(entry.getKey(), objectMapper.convertValue(entry.getValue(), Object.class)));
            }
            executionResult.put("verification", verResult);
            a.setExecutionResult(objectMapper.writeValueAsString(executionResult));
            actionRepository.save(a);
        } catch (Exception persistenceFormatError) {
            throw new IllegalStateException("Could not persist verification result", persistenceFormatError);
        }

        return ResponseEntity.ok(verResult);
    }

    private ActionEntity findAction(String identifier) {
        UUID actionId = parsePrefixedId(identifier, "action-");
        return actionRepository.findById(actionId).orElseThrow(() ->
                new ApiException("NOT_FOUND", "Action not found: " + identifier, HttpStatus.NOT_FOUND));
    }

    private UUID parsePrefixedId(String identifier, String prefix) {
        String pattern = prefix + "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
        if (identifier == null || !identifier.matches(pattern)) {
            throw new ApiException("INVALID_REQUEST", "Identifier must be a canonical lowercase "
                    + prefix + " UUID.", HttpStatus.BAD_REQUEST);
        }
        return UUID.fromString(identifier.substring(prefix.length()));
    }
}
