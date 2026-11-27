package com.orbit.backend.dto;

import java.util.List;
import java.util.Map;

public class IncidentDto {

    public static class CreateIncidentRequest {
        private String projectId;
        private String serviceId;
        private String source = "OPERATOR";
        private String description;

        public CreateIncidentRequest() {}
        public CreateIncidentRequest(String projectId, String serviceId, String source, String description) {
            this.projectId = projectId;
            this.serviceId = serviceId;
            this.source = source;
            this.description = description;
        }

        public String getProjectId() { return projectId; }
        public void setProjectId(String projectId) { this.projectId = projectId; }
        public String getServiceId() { return serviceId; }
        public void setServiceId(String serviceId) { this.serviceId = serviceId; }
        public String getSource() { return source; }
        public void setSource(String source) { this.source = source; }
        public String getDescription() { return description; }
        public void setDescription(String description) { this.description = description; }
    }

    public static class CreateIncidentResponse {
        private String incidentId;
        private String status;

        public CreateIncidentResponse() {}
        public CreateIncidentResponse(String incidentId, String status) {
            this.incidentId = incidentId;
            this.status = status;
        }

        public String getIncidentId() { return incidentId; }
        public void setIncidentId(String incidentId) { this.incidentId = incidentId; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
    }

    public static class IncidentSummary {
        private String id;
        private String serviceId;
        private String serviceName;
        private String namespace;
        private String failureType;
        private String source;
        private String status;
        private String createdAt;
        private String outcome;

        public IncidentSummary() {}
        public IncidentSummary(String id, String serviceId, String serviceName, String namespace, String failureType, String source, String status, String createdAt, String outcome) {
            this.id = id;
            this.serviceId = serviceId;
            this.serviceName = serviceName;
            this.namespace = namespace;
            this.failureType = failureType;
            this.source = source;
            this.status = status;
            this.createdAt = createdAt;
            this.outcome = outcome;
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getServiceId() { return serviceId; }
        public void setServiceId(String serviceId) { this.serviceId = serviceId; }
        public String getServiceName() { return serviceName; }
        public void setServiceName(String serviceName) { this.serviceName = serviceName; }
        public String getNamespace() { return namespace; }
        public void setNamespace(String namespace) { this.namespace = namespace; }
        public String getFailureType() { return failureType; }
        public void setFailureType(String failureType) { this.failureType = failureType; }
        public String getSource() { return source; }
        public void setSource(String source) { this.source = source; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public String getCreatedAt() { return createdAt; }
        public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }
        public String getOutcome() { return outcome; }
        public void setOutcome(String outcome) { this.outcome = outcome; }
    }

    public static class IncidentListResponse {
        private List<IncidentSummary> incidents;

        public IncidentListResponse() {}
        public IncidentListResponse(List<IncidentSummary> incidents) {
            this.incidents = incidents;
        }

        public List<IncidentSummary> getIncidents() { return incidents; }
        public void setIncidents(List<IncidentSummary> incidents) { this.incidents = incidents; }
    }

    public static class EvidenceResponse {
        private String incidentId;
        private Map<String, Object> evidence;

        public EvidenceResponse() {}
        public EvidenceResponse(String incidentId, Map<String, Object> evidence) {
            this.incidentId = incidentId;
            this.evidence = evidence;
        }

        public String getIncidentId() { return incidentId; }
        public void setIncidentId(String incidentId) { this.incidentId = incidentId; }
        public Map<String, Object> getEvidence() { return evidence; }
        public void setEvidence(Map<String, Object> evidence) { this.evidence = evidence; }
    }

    public static class AgentTraceStep {
        private String node;
        private int durationMs;
        private String summary;

        public AgentTraceStep() {}
        public AgentTraceStep(String node, int durationMs, String summary) {
            this.node = node;
            this.durationMs = durationMs;
            this.summary = summary;
        }

        public String getNode() { return node; }
        public void setNode(String node) { this.node = node; }
        public int getDurationMs() { return durationMs; }
        public void setDurationMs(int durationMs) { this.durationMs = durationMs; }
        public String getSummary() { return summary; }
        public void setSummary(String summary) { this.summary = summary; }
    }

    public static class SecurityFlags {
        private boolean promptInjectionDetected;
        private List<String> sanitizedInputs;

        public SecurityFlags() {}
        public SecurityFlags(boolean promptInjectionDetected, List<String> sanitizedInputs) {
            this.promptInjectionDetected = promptInjectionDetected;
            this.sanitizedInputs = sanitizedInputs;
        }

        public boolean isPromptInjectionDetected() { return promptInjectionDetected; }
        public void setPromptInjectionDetected(boolean promptInjectionDetected) { this.promptInjectionDetected = promptInjectionDetected; }
        public List<String> getSanitizedInputs() { return sanitizedInputs; }
        public void setSanitizedInputs(List<String> sanitizedInputs) { this.sanitizedInputs = sanitizedInputs; }
    }

    public static class DiagnosisDetail {
        private String category;
        private String summary;
        private double confidence;
        private List<String> evidenceReferences;
        private String explanation;
        private String modelUsed = "ollama/qwen2.5-coder:7b";
        private List<AgentTraceStep> agentTrace;
        private SecurityFlags securityFlags;
        private Map<String, Object> aiRequest;
        private Map<String, Object> aiResponse;

        public DiagnosisDetail() {}
        public DiagnosisDetail(String category, String summary, double confidence, List<String> evidenceReferences, String explanation) {
            this.category = category;
            this.summary = summary;
            this.confidence = confidence;
            this.evidenceReferences = evidenceReferences;
            this.explanation = explanation;
            this.modelUsed = "ollama/qwen2.5-coder:7b";
        }

        public DiagnosisDetail(String category, String summary, double confidence, List<String> evidenceReferences, String explanation, String modelUsed) {
            this.category = category;
            this.summary = summary;
            this.confidence = confidence;
            this.evidenceReferences = evidenceReferences;
            this.explanation = explanation;
            this.modelUsed = modelUsed != null ? modelUsed : "ollama/qwen2.5-coder:7b";
        }

        public String getCategory() { return category; }
        public void setCategory(String category) { this.category = category; }
        public String getSummary() { return summary; }
        public void setSummary(String summary) { this.summary = summary; }
        public double getConfidence() { return confidence; }
        public void setConfidence(double confidence) { this.confidence = confidence; }
        public List<String> getEvidenceReferences() { return evidenceReferences; }
        public void setEvidenceReferences(List<String> evidenceReferences) { this.evidenceReferences = evidenceReferences; }
        public String getExplanation() { return explanation; }
        public void setExplanation(String explanation) { this.explanation = explanation; }
        public String getModelUsed() { return modelUsed; }
        public void setModelUsed(String modelUsed) { this.modelUsed = modelUsed; }
        public List<AgentTraceStep> getAgentTrace() { return agentTrace; }
        public void setAgentTrace(List<AgentTraceStep> agentTrace) { this.agentTrace = agentTrace; }
        public SecurityFlags getSecurityFlags() { return securityFlags; }
        public void setSecurityFlags(SecurityFlags securityFlags) { this.securityFlags = securityFlags; }
        public Map<String, Object> getAiRequest() { return aiRequest; }
        public void setAiRequest(Map<String, Object> aiRequest) { this.aiRequest = aiRequest; }
        public Map<String, Object> getAiResponse() { return aiResponse; }
        public void setAiResponse(Map<String, Object> aiResponse) { this.aiResponse = aiResponse; }
    }

    public static class DiagnosisResponse {
        private String diagnosisId;
        private String incidentId;
        private String status = "COMPLETED";
        private DiagnosisDetail diagnosis;

        public DiagnosisResponse() {}
        public DiagnosisResponse(String diagnosisId, String incidentId, DiagnosisDetail diagnosis) {
            this.diagnosisId = diagnosisId;
            this.incidentId = incidentId;
            this.status = "COMPLETED";
            this.diagnosis = diagnosis;
        }

        public String getDiagnosisId() { return diagnosisId; }
        public void setDiagnosisId(String diagnosisId) { this.diagnosisId = diagnosisId; }
        public String getIncidentId() { return incidentId; }
        public void setIncidentId(String incidentId) { this.incidentId = incidentId; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public DiagnosisDetail getDiagnosis() { return diagnosis; }
        public void setDiagnosis(DiagnosisDetail diagnosis) { this.diagnosis = diagnosis; }
    }

    public static class PolicyEvaluation {
        private String result; // PASSED, BLOCKED, PENDING
        private boolean approvalRequired = true;
        private String reason;

        public PolicyEvaluation() {}
        public PolicyEvaluation(String result, boolean approvalRequired, String reason) {
            this.result = result;
            this.approvalRequired = approvalRequired;
            this.reason = reason;
        }

        public String getResult() { return result; }
        public void setResult(String result) { this.result = result; }
        public boolean isApprovalRequired() { return approvalRequired; }
        public void setApprovalRequired(boolean approvalRequired) { this.approvalRequired = approvalRequired; }
        public String getReason() { return reason; }
        public void setReason(String reason) { this.reason = reason; }
    }

    public static class ActionProposal {
        private String type; // RESTART, ROLLBACK, SCALE
        private String targetServiceId;
        private String riskLevel = "MEDIUM";
        private boolean approvalRequired = true;
        private String reason;

        public ActionProposal() {}
        public ActionProposal(String type, String targetServiceId, String riskLevel, boolean approvalRequired, String reason) {
            this.type = type;
            this.targetServiceId = targetServiceId;
            this.riskLevel = riskLevel;
            this.approvalRequired = approvalRequired;
            this.reason = reason;
        }

        public String getType() { return type; }
        public void setType(String type) { this.type = type; }
        public String getTargetServiceId() { return targetServiceId; }
        public void setTargetServiceId(String targetServiceId) { this.targetServiceId = targetServiceId; }
        public String getRiskLevel() { return riskLevel; }
        public void setRiskLevel(String riskLevel) { this.riskLevel = riskLevel; }
        public boolean isApprovalRequired() { return approvalRequired; }
        public void setApprovalRequired(boolean approvalRequired) { this.approvalRequired = approvalRequired; }
        public String getReason() { return reason; }
        public void setReason(String reason) { this.reason = reason; }
    }

    public static class ActionResource extends ActionProposal {
        private String id;
        private String incidentId;
        private String state; // PROPOSED, PENDING_APPROVAL, APPROVED, REJECTED, EXECUTED, VERIFIED
        private PolicyEvaluation policy;
        private String expectedVerification;
        private String createdAt;
        private String updatedAt;

        public ActionResource() {}
        public ActionResource(String id, String incidentId, String type, String targetServiceId, String riskLevel, boolean approvalRequired, String reason, String state, PolicyEvaluation policy, String expectedVerification, String createdAt, String updatedAt) {
            super(type, targetServiceId, riskLevel, approvalRequired, reason);
            this.id = id;
            this.incidentId = incidentId;
            this.state = state;
            this.policy = policy;
            this.expectedVerification = expectedVerification;
            this.createdAt = createdAt;
            this.updatedAt = updatedAt;
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getIncidentId() { return incidentId; }
        public void setIncidentId(String incidentId) { this.incidentId = incidentId; }
        public String getState() { return state; }
        public void setState(String state) { this.state = state; }
        public PolicyEvaluation getPolicy() { return policy; }
        public void setPolicy(PolicyEvaluation policy) { this.policy = policy; }
        public String getExpectedVerification() { return expectedVerification; }
        public void setExpectedVerification(String expectedVerification) { this.expectedVerification = expectedVerification; }
        public String getCreatedAt() { return createdAt; }
        public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }
        public String getUpdatedAt() { return updatedAt; }
        public void setUpdatedAt(String updatedAt) { this.updatedAt = updatedAt; }
    }

    public static class RecommendationResponse {
        private String actionId;
        private ActionProposal action;

        public RecommendationResponse() {}
        public RecommendationResponse(String actionId, ActionProposal action) {
            this.actionId = actionId;
            this.action = action;
        }

        public String getActionId() { return actionId; }
        public void setActionId(String actionId) { this.actionId = actionId; }
        public ActionProposal getAction() { return action; }
        public void setAction(ActionProposal action) { this.action = action; }
    }

    public static class ApprovalDto {
        private String id;
        private String actionId;
        private String incidentId;
        private String status; // PENDING, APPROVED, REJECTED
        private String requestedAt;
        private String comment;
        private String decidedBy;
        private String decidedAt;

        public ApprovalDto() {}
        public ApprovalDto(String id, String actionId, String incidentId, String status, String requestedAt, String comment, String decidedBy, String decidedAt) {
            this.id = id;
            this.actionId = actionId;
            this.incidentId = incidentId;
            this.status = status;
            this.requestedAt = requestedAt;
            this.comment = comment;
            this.decidedBy = decidedBy;
            this.decidedAt = decidedAt;
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getActionId() { return actionId; }
        public void setActionId(String actionId) { this.actionId = actionId; }
        public String getIncidentId() { return incidentId; }
        public void setIncidentId(String incidentId) { this.incidentId = incidentId; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public String getRequestedAt() { return requestedAt; }
        public void setRequestedAt(String requestedAt) { this.requestedAt = requestedAt; }
        public String getComment() { return comment; }
        public void setComment(String comment) { this.comment = comment; }
        public String getDecidedBy() { return decidedBy; }
        public void setDecidedBy(String decidedBy) { this.decidedBy = decidedBy; }
        public String getDecidedAt() { return decidedAt; }
        public void setDecidedAt(String decidedAt) { this.decidedAt = decidedAt; }
    }

    public static class PendingApprovalsResponse {
        private List<ApprovalDto> approvals;

        public PendingApprovalsResponse() {}
        public PendingApprovalsResponse(List<ApprovalDto> approvals) {
            this.approvals = approvals;
        }

        public List<ApprovalDto> getApprovals() { return approvals; }
        public void setApprovals(List<ApprovalDto> approvals) { this.approvals = approvals; }
    }

    public static class VerificationDto {
        private String verificationId;
        private String status; // SUCCESS, FAILED, INCONCLUSIVE
        private Map<String, String> checks;
        private String actionId;
        private String source;
        private String observedAt;
        private String startedAt;
        private String completedAt;

        public VerificationDto() {}
        public VerificationDto(String verificationId, String status, Map<String, String> checks, String actionId, String startedAt, String completedAt) {
            this.verificationId = verificationId;
            this.status = status;
            this.checks = checks;
            this.actionId = actionId;
            this.startedAt = startedAt;
            this.completedAt = completedAt;
        }

        public String getVerificationId() { return verificationId; }
        public void setVerificationId(String verificationId) { this.verificationId = verificationId; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public Map<String, String> getChecks() { return checks; }
        public void setChecks(Map<String, String> checks) { this.checks = checks; }
        public String getActionId() { return actionId; }
        public void setActionId(String actionId) { this.actionId = actionId; }
        public String getSource() { return source; }
        public void setSource(String source) { this.source = source; }
        public String getObservedAt() { return observedAt; }
        public void setObservedAt(String observedAt) { this.observedAt = observedAt; }
        public String getStartedAt() { return startedAt; }
        public void setStartedAt(String startedAt) { this.startedAt = startedAt; }
        public String getCompletedAt() { return completedAt; }
        public void setCompletedAt(String completedAt) { this.completedAt = completedAt; }
    }

    public static class AuditEventDto {
        private String id;
        private String timestamp;
        private String label;
        private String detail;

        public AuditEventDto() {}
        public AuditEventDto(String id, String timestamp, String label, String detail) {
            this.id = id;
            this.timestamp = timestamp;
            this.label = label;
            this.detail = detail;
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getTimestamp() { return timestamp; }
        public void setTimestamp(String timestamp) { this.timestamp = timestamp; }
        public String getLabel() { return label; }
        public void setLabel(String label) { this.label = label; }
        public String getDetail() { return detail; }
        public void setDetail(String detail) { this.detail = detail; }
    }

    public static class AuditResponse {
        private List<AuditEventDto> events;

        public AuditResponse() {}
        public AuditResponse(List<AuditEventDto> events) {
            this.events = events;
        }

        public List<AuditEventDto> getEvents() { return events; }
        public void setEvents(List<AuditEventDto> events) { this.events = events; }
    }

    public static class FullIncidentDto extends IncidentSummary {
        private String description;
        private Map<String, Object> evidence;
        private DiagnosisResponse diagnosis;
        private ActionResource action;
        private ApprovalDto approval;
        private VerificationDto verification;

        public FullIncidentDto() {}

        public String getDescription() { return description; }
        public void setDescription(String description) { this.description = description; }
        public Map<String, Object> getEvidence() { return evidence; }
        public void setEvidence(Map<String, Object> evidence) { this.evidence = evidence; }
        public DiagnosisResponse getDiagnosis() { return diagnosis; }
        public void setDiagnosis(DiagnosisResponse diagnosis) { this.diagnosis = diagnosis; }
        public ActionResource getAction() { return action; }
        public void setAction(ActionResource action) { this.action = action; }
        public ApprovalDto getApproval() { return approval; }
        public void setApproval(ApprovalDto approval) { this.approval = approval; }
        public VerificationDto getVerification() { return verification; }
        public void setVerification(VerificationDto verification) { this.verification = verification; }
    }
}
