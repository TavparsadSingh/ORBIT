package com.orbit.backend.repository;

import com.orbit.backend.model.ProjectMembershipEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ProjectMembershipRepository
        extends JpaRepository<ProjectMembershipEntity, ProjectMembershipEntity.Id> {
    List<ProjectMembershipEntity> findByIdProjectId(UUID projectId);
    List<ProjectMembershipEntity> findByIdUserId(UUID userId);
    Optional<ProjectMembershipEntity> findByIdProjectIdAndIdUserId(UUID projectId, UUID userId);
    long countByIdProjectIdAndRole(UUID projectId, String role);
}
