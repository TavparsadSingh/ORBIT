package com.orbit.backend.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "diagnoses")
public class DiagnosisEntity {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "incident_id", nullable = false)
    private UUID incidentId;

    @Column(name = "category", nullable = false)
    private String category;

    @Column(name = "summary", nullable = false, columnDefinition = "TEXT")
    private String summary;

    @Column(name = "confidence", precision = 4, scale = 2)
    private BigDecimal confidence;

    @Column(name = "evidence_references", nullable = false, columnDefinition = "TEXT")
    private String evidenceReferences;

    @Column(name = "explanation", columnDefinition = "TEXT")
    private String explanation;

    @Column(name = "model_metadata", columnDefinition = "TEXT")
    private String modelMetadata;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public DiagnosisEntity() {}

    public DiagnosisEntity(UUID id, UUID incidentId, String category, String summary, BigDecimal confidence, String evidenceReferences, String explanation, String modelMetadata) {
        this.id = id;
        this.incidentId = incidentId;
        this.category = category;
        this.summary = summary;
        this.confidence = confidence;
        this.evidenceReferences = evidenceReferences;
        this.explanation = explanation;
        this.modelMetadata = modelMetadata;
        this.createdAt = LocalDateTime.now();
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getIncidentId() { return incidentId; }
    public void setIncidentId(UUID incidentId) { this.incidentId = incidentId; }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }

    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }

    public BigDecimal getConfidence() { return confidence; }
    public void setConfidence(BigDecimal confidence) { this.confidence = confidence; }

    public String getEvidenceReferences() { return evidenceReferences; }
    public void setEvidenceReferences(String evidenceReferences) { this.evidenceReferences = evidenceReferences; }

    public String getExplanation() { return explanation; }
    public void setExplanation(String explanation) { this.explanation = explanation; }

    public String getModelMetadata() { return modelMetadata; }
    public void setModelMetadata(String modelMetadata) { this.modelMetadata = modelMetadata; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
