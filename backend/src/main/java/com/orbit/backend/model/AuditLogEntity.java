package com.orbit.backend.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "audit_logs")
public class AuditLogEntity {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "incident_id")
    private UUID incidentId;

    @Column(name = "action_id")
    private UUID actionId;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "event_type", nullable = false)
    private String eventType;

    @Column(name = "label", nullable = false)
    private String label;

    @Column(name = "detail", columnDefinition = "TEXT")
    private String detail;

    @Column(name = "event_data", columnDefinition = "TEXT")
    private String eventData;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public AuditLogEntity() {}

    public AuditLogEntity(UUID id, UUID incidentId, UUID actionId, UUID userId, String eventType, String label, String detail) {
        this.id = id;
        this.incidentId = incidentId;
        this.actionId = actionId;
        this.userId = userId;
        this.eventType = eventType;
        this.label = label;
        this.detail = detail;
        this.createdAt = LocalDateTime.now();
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getIncidentId() { return incidentId; }
    public void setIncidentId(UUID incidentId) { this.incidentId = incidentId; }

    public UUID getActionId() { return actionId; }
    public void setActionId(UUID actionId) { this.actionId = actionId; }

    public UUID getUserId() { return userId; }
    public void setUserId(UUID userId) { this.userId = userId; }

    public String getEventType() { return eventType; }
    public void setEventType(String eventType) { this.eventType = eventType; }

    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }

    public String getDetail() { return detail; }
    public void setDetail(String detail) { this.detail = detail; }

    public String getEventData() { return eventData; }
    public void setEventData(String eventData) { this.eventData = eventData; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
