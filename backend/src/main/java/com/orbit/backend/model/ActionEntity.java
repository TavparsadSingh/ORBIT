package com.orbit.backend.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "actions")
public class ActionEntity {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "incident_id", nullable = false)
    private UUID incidentId;

    @Column(name = "diagnosis_id")
    private UUID diagnosisId;

    @Column(name = "action_type", nullable = false)
    private String actionType;

    @Column(name = "target_service_id", nullable = false)
    private UUID targetServiceId;

    @Column(name = "parameters", nullable = false, columnDefinition = "TEXT")
    private String parameters;

    @Column(name = "reason", nullable = false, columnDefinition = "TEXT")
    private String reason;

    @Column(name = "risk_level", nullable = false)
    private String riskLevel;

    @Column(name = "approval_required", nullable = false)
    private boolean approvalRequired = true;

    @Column(name = "status", nullable = false)
    private String status = "PENDING_APPROVAL";

    @Column(name = "policy_status", nullable = false)
    private String policyStatus = "PASSED";

    @Column(name = "policy_reason", columnDefinition = "TEXT")
    private String policyReason;

    @Column(name = "expected_verification", columnDefinition = "TEXT")
    private String expectedVerification;

    @Column(name = "execution_result", columnDefinition = "TEXT")
    private String executionResult;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "executed_at")
    private LocalDateTime executedAt;

    public ActionEntity() {}

    public ActionEntity(UUID id, UUID incidentId, UUID diagnosisId, String actionType, UUID targetServiceId, String parameters, String reason, String riskLevel, boolean approvalRequired, String status, String policyStatus, String policyReason, String expectedVerification) {
        this.id = id;
        this.incidentId = incidentId;
        this.diagnosisId = diagnosisId;
        this.actionType = actionType;
        this.targetServiceId = targetServiceId;
        this.parameters = parameters;
        this.reason = reason;
        this.riskLevel = riskLevel;
        this.approvalRequired = approvalRequired;
        this.status = status;
        this.policyStatus = policyStatus;
        this.policyReason = policyReason;
        this.expectedVerification = expectedVerification;
        this.createdAt = LocalDateTime.now();
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getIncidentId() { return incidentId; }
    public void setIncidentId(UUID incidentId) { this.incidentId = incidentId; }

    public UUID getDiagnosisId() { return diagnosisId; }
    public void setDiagnosisId(UUID diagnosisId) { this.diagnosisId = diagnosisId; }

    public String getActionType() { return actionType; }
    public void setActionType(String actionType) { this.actionType = actionType; }

    public UUID getTargetServiceId() { return targetServiceId; }
    public void setTargetServiceId(UUID targetServiceId) { this.targetServiceId = targetServiceId; }

    public String getParameters() { return parameters; }
    public void setParameters(String parameters) { this.parameters = parameters; }

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }

    public String getRiskLevel() { return riskLevel; }
    public void setRiskLevel(String riskLevel) { this.riskLevel = riskLevel; }

    public boolean isApprovalRequired() { return approvalRequired; }
    public void setApprovalRequired(boolean approvalRequired) { this.approvalRequired = approvalRequired; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getPolicyStatus() { return policyStatus; }
    public void setPolicyStatus(String policyStatus) { this.policyStatus = policyStatus; }

    public String getPolicyReason() { return policyReason; }
    public void setPolicyReason(String policyReason) { this.policyReason = policyReason; }

    public String getExpectedVerification() { return expectedVerification; }
    public void setExpectedVerification(String expectedVerification) { this.expectedVerification = expectedVerification; }

    public String getExecutionResult() { return executionResult; }
    public void setExecutionResult(String executionResult) { this.executionResult = executionResult; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDateTime getExecutedAt() { return executedAt; }
    public void setExecutedAt(LocalDateTime executedAt) { this.executedAt = executedAt; }
}
