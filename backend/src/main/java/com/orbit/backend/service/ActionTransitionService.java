package com.orbit.backend.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.orbit.backend.dto.ApiException;
import com.orbit.backend.model.*;
import com.orbit.backend.repository.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;

/** Owns database-only action state transitions. Runtime calls must stay outside its transactions. */
@Service
public class ActionTransitionService {

    public static final int FINGERPRINT_VERSION = 1;

    private final ApprovalRepository approvalRepository;
    private final ActionRepository actionRepository;
    private final IncidentRepository incidentRepository;
    private final ServiceRepository serviceRepository;
    private final AuditLogRepository auditLogRepository;
    private final PolicyEngine policyEngine;
    private final ObjectMapper objectMapper;

    public ActionTransitionService(ApprovalRepository approvalRepository,
                                   ActionRepository actionRepository,
                                   IncidentRepository incidentRepository,
                                   ServiceRepository serviceRepository,
                                   AuditLogRepository auditLogRepository,
                                   PolicyEngine policyEngine,
                                   ObjectMapper objectMapper) {
        this.approvalRepository = approvalRepository;
        this.actionRepository = actionRepository;
        this.incidentRepository = incidentRepository;
        this.serviceRepository = serviceRepository;
        this.auditLogRepository = auditLogRepository;
        this.policyEngine = policyEngine;
        this.objectMapper = objectMapper;
    }

    public record TransitionOutcome(ApprovalEntity approval, ActionEntity action,
                                    IncidentEntity incident, String errorCode,
                                    String errorMessage, HttpStatus errorStatus) {
        public boolean succeeded() { return errorCode == null; }

        public void throwIfFailed() {
            if (!succeeded()) throw new ApiException(errorCode, errorMessage, errorStatus);
        }
    }

    @Transactional
    public TransitionOutcome decideApproval(UUID approvalId, UserEntity user,
                                            boolean approve, String comment) {
        ApprovalEntity approval = approvalRepository.findById(approvalId).orElse(null);
        if (approval == null) return failure("NOT_FOUND", "Approval not found.", HttpStatus.NOT_FOUND);
        ActionEntity action = actionRepository.findById(approval.getActionId()).orElse(null);
        if (action == null) return failure("NOT_FOUND", "Action not found.", HttpStatus.NOT_FOUND);
        if (!approval.getActionId().equals(action.getId())
                || !approval.getIncidentId().equals(action.getIncidentId())) {
            return stale(approval, action, "approval_binding_mismatch", user);
        }
        if (!"PENDING".equalsIgnoreCase(approval.getDecision())) {
            return failure("INVALID_APPROVAL_STATE", "Approval is no longer pending.", HttpStatus.CONFLICT);
        }
        IncidentEntity incident = incidentRepository.findById(action.getIncidentId()).orElse(null);
        if (incident == null) return stale(approval, action, "incident_missing", user);

        if (!approve) {
            approval.setDecision("REJECTED");
            approval.setComment(comment);
            approval.setDecidedBy(user.getId());
            approval.setDecidedAt(LocalDateTime.now());
            action.setStatus("REJECTED");
            incident.setStatus("REJECTED");
            incident.setOutcome("REJECTED");
            incident.setUpdatedAt(LocalDateTime.now());
            approvalRepository.save(approval);
            actionRepository.save(action);
            incidentRepository.save(incident);
            saveAudit(incident, action, user, "ACTION_REJECTED", "approval_rejected", null);
            return success(approval, action, incident);
        }

        Map<String, Object> parameters;
        try {
            parameters = validateAndNormalizeParameters(action);
        } catch (RuntimeException invalid) {
            return blocked(approval, action, incident, "invalid_action_parameters", user);
        }
        PolicyEngine.PolicyResult policy;
        try {
            policy = policyEngine.evaluatePolicy(action.getActionType(), parameters);
        } catch (RuntimeException unavailable) {
            return stale(approval, action, "policy_unavailable", user);
        }
        if ("BLOCKED".equalsIgnoreCase(action.getPolicyStatus())
                || "BLOCKED".equalsIgnoreCase(policy.getResult())) {
            return blocked(approval, action, incident, "policy_blocked", user);
        }

        ServiceEntity service = serviceRepository.findById(action.getTargetServiceId()).orElse(null);
        if (service == null || !service.getId().equals(action.getTargetServiceId())
                || !service.getId().equals(incident.getServiceId())) {
            return stale(approval, action, "service_identity_unavailable", user);
        }

        String fingerprint;
        try {
            fingerprint = canonicalFingerprint(action, service, parameters);
        } catch (Exception e) {
            return stale(approval, action, "fingerprint_unavailable", user);
        }
        approval.setApprovedFingerprint(fingerprint);
        approval.setFingerprintVersion(FINGERPRINT_VERSION);
        approval.setDecision("APPROVED");
        approval.setComment(comment);
        approval.setDecidedBy(user.getId());
        approval.setDecidedAt(LocalDateTime.now());
        action.setStatus("APPROVED");
        incident.setStatus("APPROVED");
        incident.setUpdatedAt(LocalDateTime.now());
        approvalRepository.save(approval);
        actionRepository.save(action);
        incidentRepository.save(incident);
        saveAudit(incident, action, user, "ACTION_APPROVED", "approval_recorded", FINGERPRINT_VERSION);
        return success(approval, action, incident);
    }

    @Transactional
    public TransitionOutcome markStale(ApprovalEntity approval, ActionEntity action, String reasonCode) {
        ApprovalEntity storedApproval = approvalRepository.findById(approval.getId()).orElse(null);
        ActionEntity storedAction = actionRepository.findById(action.getId()).orElse(null);
        if (storedApproval == null || storedAction == null) {
            return failure("NOT_FOUND", "Approval or action not found.", HttpStatus.NOT_FOUND);
        }
        IncidentEntity incident = incidentRepository.findById(storedAction.getIncidentId()).orElse(null);
        return stale(storedApproval, storedAction, reasonCode, null, incident);
    }

    @Transactional
    public TransitionOutcome markBlocked(ApprovalEntity approval, ActionEntity action, String reasonCode) {
        ApprovalEntity storedApproval = approvalRepository.findById(approval.getId()).orElse(null);
        ActionEntity storedAction = actionRepository.findById(action.getId()).orElse(null);
        if (storedApproval == null || storedAction == null) {
            return failure("NOT_FOUND", "Approval or action not found.", HttpStatus.NOT_FOUND);
        }
        IncidentEntity incident = incidentRepository.findById(storedAction.getIncidentId()).orElse(null);
        if (incident == null) return failure("NOT_FOUND", "Incident not found.", HttpStatus.NOT_FOUND);
        return blocked(storedApproval, storedAction, incident, reasonCode, null);
    }

    @Transactional
    public TransitionOutcome markExecutionUncertain(ActionEntity action) {
        ActionEntity storedAction = actionRepository.findById(action.getId()).orElse(null);
        if (storedAction == null) return failure("NOT_FOUND", "Action not found.", HttpStatus.NOT_FOUND);
        if (!"EXECUTING".equalsIgnoreCase(storedAction.getStatus())) {
            return failure("ACTION_EXECUTION_NOT_CLAIMED",
                    "Only a claimed action can be marked uncertain.", HttpStatus.CONFLICT);
        }
        IncidentEntity incident = incidentRepository.findById(storedAction.getIncidentId()).orElse(null);
        if (incident == null) return failure("NOT_FOUND", "Incident not found.", HttpStatus.NOT_FOUND);
        storedAction.setStatus("INCONCLUSIVE");
        storedAction.setExecutedAt(LocalDateTime.now());
        incident.setStatus("INCONCLUSIVE");
        incident.setOutcome("INCONCLUSIVE");
        incident.setUpdatedAt(LocalDateTime.now());
        actionRepository.save(storedAction);
        incidentRepository.save(incident);
        saveAudit(incident, storedAction, null, "ACTION_EXECUTION_UNCERTAIN", "runtime_outcome_uncertain", null);
        return new TransitionOutcome(null, storedAction, incident, "ACTION_EXECUTION_UNCERTAIN",
                "Runtime outcome is uncertain; collect fresh state before retrying.", HttpStatus.SERVICE_UNAVAILABLE);
    }

    @Transactional
    public TransitionOutcome markExecuted(ActionEntity action, UserEntity user) {
        ActionEntity storedAction = actionRepository.findById(action.getId()).orElse(null);
        if (storedAction == null) return failure("NOT_FOUND", "Action not found.", HttpStatus.NOT_FOUND);
        if (!"EXECUTING".equalsIgnoreCase(storedAction.getStatus())) {
            return failure("ACTION_EXECUTION_NOT_CLAIMED",
                    "Only a claimed action can be marked executed.", HttpStatus.CONFLICT);
        }
        IncidentEntity incident = incidentRepository.findById(storedAction.getIncidentId()).orElse(null);
        if (incident == null) return failure("NOT_FOUND", "Incident not found.", HttpStatus.NOT_FOUND);
        storedAction.setStatus("EXECUTED");
        storedAction.setExecutedAt(LocalDateTime.now());
        incident.setStatus("EXECUTED");
        incident.setUpdatedAt(LocalDateTime.now());
        actionRepository.save(storedAction);
        incidentRepository.save(incident);
        saveAudit(incident, storedAction, user, "ACTION_EXECUTED", "controlled_action_applied", FINGERPRINT_VERSION);
        return success(null, storedAction, incident);
    }

    /** Atomically consumes a single approved action before any external runtime call. */
    @Transactional
    public TransitionOutcome claimExecution(UUID actionId, UserEntity user) {
        int claimed = actionRepository.claimStatus(actionId, "APPROVED", "EXECUTING");
        if (claimed != 1) {
            return failure("ACTION_ALREADY_CLAIMED",
                    "This approved action has already been claimed or is no longer executable.",
                    HttpStatus.CONFLICT);
        }

        ActionEntity action = actionRepository.findById(actionId)
                .orElseThrow(() -> new IllegalStateException("Claimed action could not be reloaded"));
        IncidentEntity incident = incidentRepository.findById(action.getIncidentId())
                .orElseThrow(() -> new IllegalStateException("Claimed action incident could not be reloaded"));
        incident.setStatus("EXECUTING");
        incident.setUpdatedAt(LocalDateTime.now());
        incidentRepository.save(incident);
        saveAudit(incident, action, user, "ACTION_EXECUTION_STARTED",
                "approved_action_claimed", FINGERPRINT_VERSION);
        return success(null, action, incident);
    }

    public boolean fingerprintMatches(ApprovalEntity approval, ActionEntity action, ServiceEntity service) {
        if (approval == null || action == null || service == null
                || approval.getFingerprintVersion() == null
                || approval.getFingerprintVersion() != FINGERPRINT_VERSION
                || approval.getApprovedFingerprint() == null) return false;
        try {
            Map<String, Object> parameters = validateAndNormalizeParameters(action);
            return approval.getApprovedFingerprint().equals(canonicalFingerprint(action, service, parameters));
        } catch (Exception e) {
            return false;
        }
    }

    private Map<String, Object> validateAndNormalizeParameters(ActionEntity action) {
        JsonNode root;
        try {
            root = objectMapper.reader()
                    .with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .readTree(action.getParameters());
        } catch (Exception e) {
            throw new IllegalArgumentException("invalid parameters");
        }
        if (root == null || !root.isObject()) throw new IllegalArgumentException("parameters must be an object");
        String type = action.getActionType() == null ? "" : action.getActionType().trim().toUpperCase(Locale.ROOT);
        Map<String, Object> values = new LinkedHashMap<>();
        switch (type) {
            case "RESTART" -> {
                if (!root.isEmpty()) throw new IllegalArgumentException("RESTART accepts no parameters");
            }
            case "SCALE" -> {
                JsonNode replicas = root.get("replicas");
                if (root.size() != 1 || replicas == null || !replicas.isIntegralNumber()
                        || !replicas.canConvertToInt() || replicas.intValue() < 1 || replicas.intValue() > 5) {
                    throw new IllegalArgumentException("invalid SCALE parameters");
                }
                values.put("replicas", replicas.intValue());
            }
            case "ROLLBACK" -> {
                JsonNode revision = root.get("targetRevision");
                if (root.size() != 1 || revision == null || !revision.isIntegralNumber()
                        || !revision.canConvertToInt() || revision.intValue() < 1) {
                    throw new IllegalArgumentException("invalid ROLLBACK parameters");
                }
                values.put("targetRevision", revision.intValue());
            }
            default -> throw new IllegalArgumentException("unknown action type");
        }
        return Map.copyOf(values);
    }

    private String canonicalFingerprint(ActionEntity action, ServiceEntity service,
                                        Map<String, Object> parameters) throws Exception {
        Map<String, Object> canonical = new TreeMap<>();
        canonical.put("actionId", action.getId().toString());
        canonical.put("actionType", action.getActionType().trim().toUpperCase(Locale.ROOT));
        canonical.put("clusterTargetId", null);
        canonical.put("namespace", service.getNamespace());
        canonical.put("parameters", canonicalValue(objectMapper.valueToTree(parameters)));
        canonical.put("selector", null);
        canonical.put("serviceId", service.getId().toString());
        canonical.put("workloadKind", service.getWorkloadKind());
        canonical.put("workloadName", service.getWorkloadName());
        return objectMapper.writeValueAsString(canonical);
    }

    private Object canonicalValue(JsonNode node) {
        if (node == null || node.isNull()) return null;
        if (node.isObject()) {
            Map<String, Object> sorted = new TreeMap<>();
            node.fields().forEachRemaining(field -> sorted.put(field.getKey(), canonicalValue(field.getValue())));
            return sorted;
        }
        if (node.isArray()) {
            List<Object> values = new ArrayList<>();
            node.forEach(value -> values.add(canonicalValue(value)));
            return values;
        }
        if (node.isBoolean()) return node.booleanValue();
        if (node.isNumber()) return node.numberValue();
        return node.textValue();
    }

    private TransitionOutcome blocked(ApprovalEntity approval, ActionEntity action,
                                     IncidentEntity incident, String reasonCode, UserEntity user) {
        approval.setDecision("BLOCKED");
        approval.setDecidedBy(user == null ? null : user.getId());
        approval.setDecidedAt(LocalDateTime.now());
        action.setStatus("BLOCKED");
        incident.setStatus("BLOCKED");
        incident.setUpdatedAt(LocalDateTime.now());
        approvalRepository.save(approval);
        actionRepository.save(action);
        incidentRepository.save(incident);
        saveAudit(incident, action, user, "ACTION_BLOCKED", reasonCode, approval.getFingerprintVersion());
        boolean invalidParameters = "invalid_action_parameters".equals(reasonCode);
        return new TransitionOutcome(approval, action, incident,
                invalidParameters ? "ACTION_VALIDATION_FAILED" : "ACTION_NOT_ALLOWED",
                "Action is blocked by current policy or validation.",
                invalidParameters ? HttpStatus.BAD_REQUEST : HttpStatus.FORBIDDEN);
    }

    private TransitionOutcome stale(ApprovalEntity approval, ActionEntity action,
                                    String reasonCode, UserEntity user) {
        IncidentEntity incident = incidentRepository.findById(action.getIncidentId()).orElse(null);
        return stale(approval, action, reasonCode, user, incident);
    }

    private TransitionOutcome stale(ApprovalEntity approval, ActionEntity action,
                                    String reasonCode, UserEntity user, IncidentEntity incident) {
        if (incident == null) return failure("NOT_FOUND", "Incident not found.", HttpStatus.NOT_FOUND);
        approval.setDecision("STALE");
        approval.setDecidedBy(user == null ? null : user.getId());
        approval.setDecidedAt(LocalDateTime.now());
        action.setStatus("STALE");
        incident.setStatus("INCONCLUSIVE");
        incident.setOutcome("INCONCLUSIVE");
        incident.setUpdatedAt(LocalDateTime.now());
        approvalRepository.save(approval);
        actionRepository.save(action);
        incidentRepository.save(incident);
        saveAudit(incident, action, user, "APPROVAL_STALE", reasonCode, approval.getFingerprintVersion());
        return new TransitionOutcome(approval, action, incident, "APPROVAL_STALE",
                "Approval is stale; create a fresh recommendation after re-observing the service.", HttpStatus.CONFLICT);
    }

    private void saveAudit(IncidentEntity incident, ActionEntity action, UserEntity user,
                           String eventType, String reasonCode, Integer fingerprintVersion) {
        AuditLogEntity audit = new AuditLogEntity(UUID.randomUUID(), incident.getId(), action.getId(),
                user == null ? null : user.getId(), eventType, eventType, reasonCode);
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("actionId", action.getId().toString());
        event.put("approvalId", approvalRepository.findByActionId(action.getId())
                .map(item -> item.getId().toString()).orElse(null));
        event.put("fingerprintVersion", fingerprintVersion);
        event.put("reasonCode", reasonCode);
        event.put("timestamp", LocalDateTime.now().toString());
        try {
            audit.setEventData(objectMapper.writeValueAsString(event));
        } catch (Exception e) {
            throw new IllegalStateException("Unable to serialize audit event", e);
        }
        auditLogRepository.save(audit);
    }

    private TransitionOutcome success(ApprovalEntity approval, ActionEntity action, IncidentEntity incident) {
        return new TransitionOutcome(approval, action, incident, null, null, null);
    }

    private TransitionOutcome failure(String code, String message, HttpStatus status) {
        return new TransitionOutcome(null, null, null, code, message, status);
    }
}
