package com.orbit.backend.repository;

import com.orbit.backend.model.ClusterTargetEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ClusterTargetRepository extends JpaRepository<ClusterTargetEntity, UUID> {
    List<ClusterTargetEntity> findByProjectIdOrderByNameAsc(UUID projectId);
    Optional<ClusterTargetEntity> findByIdAndProjectId(UUID id, UUID projectId);
    long countByProjectId(UUID projectId);
}
