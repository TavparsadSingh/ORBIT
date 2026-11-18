package com.orbit.backend.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "deployments")
public class DeploymentEntity {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "service_id", nullable = false)
    private UUID serviceId;

    @Column(name = "revision", nullable = false)
    private int revision;

    @Column(name = "previous_revision")
    private Integer previousRevision;

    @Column(name = "image", nullable = false)
    private String image;

    @Column(name = "replicas", nullable = false)
    private int replicas = 1;

    @Column(name = "available_replicas", nullable = false)
    private int availableReplicas = 1;

    @Column(name = "status", nullable = false)
    private String status = "AVAILABLE";

    @Column(name = "deployed_at", nullable = false)
    private LocalDateTime deployedAt;

    @Column(name = "metadata", columnDefinition = "TEXT")
    private String metadata;

    public DeploymentEntity() {}

    public DeploymentEntity(UUID id, UUID serviceId, int revision, Integer previousRevision, String image, int replicas, int availableReplicas) {
        this.id = id;
        this.serviceId = serviceId;
        this.revision = revision;
        this.previousRevision = previousRevision;
        this.image = image;
        this.replicas = replicas;
        this.availableReplicas = availableReplicas;
        this.status = "AVAILABLE";
        this.deployedAt = LocalDateTime.now();
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getServiceId() { return serviceId; }
    public void setServiceId(UUID serviceId) { this.serviceId = serviceId; }

    public int getRevision() { return revision; }
    public void setRevision(int revision) { this.revision = revision; }

    public Integer getPreviousRevision() { return previousRevision; }
    public void setPreviousRevision(Integer previousRevision) { this.previousRevision = previousRevision; }

    public String getImage() { return image; }
    public void setImage(String image) { this.image = image; }

    public int getReplicas() { return replicas; }
    public void setReplicas(int replicas) { this.replicas = replicas; }

    public int getAvailableReplicas() { return availableReplicas; }
    public void setAvailableReplicas(int availableReplicas) { this.availableReplicas = availableReplicas; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public LocalDateTime getDeployedAt() { return deployedAt; }
    public void setDeployedAt(LocalDateTime deployedAt) { this.deployedAt = deployedAt; }

    public String getMetadata() { return metadata; }
    public void setMetadata(String metadata) { this.metadata = metadata; }
}
