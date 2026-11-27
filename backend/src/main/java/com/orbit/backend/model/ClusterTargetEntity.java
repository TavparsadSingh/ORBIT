package com.orbit.backend.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.UUID;

/** A project-scoped Kubernetes target. The kubeconfig path is never persisted here. */
@Entity
@Table(name = "cluster_targets",
        uniqueConstraints = @UniqueConstraint(name = "uk_cluster_targets_project_name",
                columnNames = {"project_id", "name"}))
public class ClusterTargetEntity {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "project_id", nullable = false)
    private UUID projectId;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "context_name", nullable = false, length = 253)
    private String contextName;

    @Column(name = "credential_ref", nullable = false, length = 32)
    private String credentialRef;

    @Column(name = "allowed_namespaces_json", nullable = false, columnDefinition = "TEXT")
    private String allowedNamespacesJson;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public ClusterTargetEntity() {}

    public ClusterTargetEntity(UUID id, UUID projectId, String name, String contextName,
                               String credentialRef, String allowedNamespacesJson, boolean enabled) {
        this.id = id;
        this.projectId = projectId;
        this.name = name;
        this.contextName = contextName;
        this.credentialRef = credentialRef;
        this.allowedNamespacesJson = allowedNamespacesJson;
        this.enabled = enabled;
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getProjectId() { return projectId; }
    public void setProjectId(UUID projectId) { this.projectId = projectId; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getContextName() { return contextName; }
    public void setContextName(String contextName) { this.contextName = contextName; }

    public String getCredentialRef() { return credentialRef; }
    public void setCredentialRef(String credentialRef) { this.credentialRef = credentialRef; }

    public String getAllowedNamespacesJson() { return allowedNamespacesJson; }
    public void setAllowedNamespacesJson(String allowedNamespacesJson) {
        this.allowedNamespacesJson = allowedNamespacesJson;
    }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
