package com.orbit.backend.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "approvals")
public class ApprovalEntity {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "action_id", nullable = false)
    private UUID actionId;

    @Column(name = "incident_id", nullable = false)
    private UUID incidentId;

    @Column(name = "decision", nullable = false)
    private String decision = "PENDING";

    @Column(name = "requested_at", nullable = false)
    private LocalDateTime requestedAt;

    @Column(name = "decided_at")
    private LocalDateTime decidedAt;

    @Column(name = "decided_by")
    private UUID decidedBy;

    @Column(name = "comment", columnDefinition = "TEXT")
    private String comment;

    @Column(name = "approved_fingerprint", columnDefinition = "TEXT")
    private String approvedFingerprint;

    @Column(name = "fingerprint_version")
    private Integer fingerprintVersion;

    public ApprovalEntity() {}

    public ApprovalEntity(UUID id, UUID actionId, UUID incidentId) {
        this.id = id;
        this.actionId = actionId;
        this.incidentId = incidentId;
        this.decision = "PENDING";
        this.requestedAt = LocalDateTime.now();
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getActionId() { return actionId; }
    public void setActionId(UUID actionId) { this.actionId = actionId; }

    public UUID getIncidentId() { return incidentId; }
    public void setIncidentId(UUID incidentId) { this.incidentId = incidentId; }

    public String getDecision() { return decision; }
    public void setDecision(String decision) { this.decision = decision; }

    public LocalDateTime getRequestedAt() { return requestedAt; }
    public void setRequestedAt(LocalDateTime requestedAt) { this.requestedAt = requestedAt; }

    public LocalDateTime getDecidedAt() { return decidedAt; }
    public void setDecidedAt(LocalDateTime decidedAt) { this.decidedAt = decidedAt; }

    public UUID getDecidedBy() { return decidedBy; }
    public void setDecidedBy(UUID decidedBy) { this.decidedBy = decidedBy; }

    public String getComment() { return comment; }
    public void setComment(String comment) { this.comment = comment; }

    public String getApprovedFingerprint() { return approvedFingerprint; }
    public void setApprovedFingerprint(String approvedFingerprint) { this.approvedFingerprint = approvedFingerprint; }

    public Integer getFingerprintVersion() { return fingerprintVersion; }
    public void setFingerprintVersion(Integer fingerprintVersion) { this.fingerprintVersion = fingerprintVersion; }
}
