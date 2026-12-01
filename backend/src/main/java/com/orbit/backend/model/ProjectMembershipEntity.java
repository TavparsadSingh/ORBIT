package com.orbit.backend.model;

import jakarta.persistence.*;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.UUID;

/** Project membership. V5 uses the composite (project_id, user_id) primary key. */
@Entity
@Table(name = "project_memberships")
public class ProjectMembershipEntity {

    @Embeddable
    public static class Id implements Serializable {
        @Column(name = "project_id", nullable = false)
        private UUID projectId;

        @Column(name = "user_id", nullable = false)
        private UUID userId;

        public Id() {}

        public Id(UUID projectId, UUID userId) {
            this.projectId = projectId;
            this.userId = userId;
        }

        public UUID getProjectId() { return projectId; }
        public void setProjectId(UUID projectId) { this.projectId = projectId; }
        public UUID getUserId() { return userId; }
        public void setUserId(UUID userId) { this.userId = userId; }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof Id that)) return false;
            return Objects.equals(projectId, that.projectId) && Objects.equals(userId, that.userId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(projectId, userId);
        }
    }

    @EmbeddedId
    private Id id;

    @Column(name = "role", nullable = false, length = 20)
    private String role;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public ProjectMembershipEntity() {}

    public ProjectMembershipEntity(UUID projectId, UUID userId, String role) {
        this.id = new Id(projectId, userId);
        this.role = role;
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
    }

    public Id getId() { return id; }
    public void setId(Id id) { this.id = id; }

    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
