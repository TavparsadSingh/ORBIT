package com.orbit.backend.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "services")
public class ServiceEntity {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "project_id", nullable = false)
    private UUID projectId;

    @Column(name = "cluster_target_id")
    private UUID clusterTargetId;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "namespace", nullable = false)
    private String namespace;

    @Column(name = "workload_name", nullable = false)
    private String workloadName;

    @Column(name = "workload_kind", nullable = false)
    private String workloadKind;

    @Column(name = "selector_json", columnDefinition = "TEXT")
    private String selectorJson;

    @Column(name = "status", nullable = false)
    private String status = "HEALTHY";

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public ServiceEntity() {}

    public ServiceEntity(UUID id, UUID projectId, String name, String namespace, String workloadName, String workloadKind, String status) {
        this.id = id;
        this.projectId = projectId;
        this.name = name;
        this.namespace = namespace;
        this.workloadName = workloadName;
        this.workloadKind = workloadKind;
        this.status = status;
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getProjectId() { return projectId; }
    public void setProjectId(UUID projectId) { this.projectId = projectId; }

    public UUID getClusterTargetId() { return clusterTargetId; }
    public void setClusterTargetId(UUID clusterTargetId) { this.clusterTargetId = clusterTargetId; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getNamespace() { return namespace; }
    public void setNamespace(String namespace) { this.namespace = namespace; }

    public String getWorkloadName() { return workloadName; }
    public void setWorkloadName(String workloadName) { this.workloadName = workloadName; }

    public String getWorkloadKind() { return workloadKind; }
    public void setWorkloadKind(String workloadKind) { this.workloadKind = workloadKind; }

    public String getSelectorJson() { return selectorJson; }
    public void setSelectorJson(String selectorJson) { this.selectorJson = selectorJson; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
