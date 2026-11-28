package com.orbit.backend.repository;

import com.orbit.backend.model.ProjectMembershipEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.UUID;

@Repository
public interface ProjectMembershipRepository extends JpaRepository<ProjectMembershipEntity, UUID> {

    @Query("SELECT pm FROM ProjectMembershipEntity pm WHERE pm.projectId = ?1 AND pm.userId = ?2")
    List<ProjectMembershipEntity> findByIdProjectIdAndIdUserId(UUID projectId, UUID userId);

    @Query("SELECT pm FROM ProjectMembershipEntity pm WHERE pm.projectId = ?1")
    List<ProjectMembershipEntity> findByIdProjectId(UUID projectId);

    @Query("SELECT pm FROM ProjectMembershipEntity pm WHERE pm.userId = ?1")
    List<ProjectMembershipEntity> findByIdUserId(UUID userId);

    long countByProjectIdAndRole(UUID projectId, String role);
}