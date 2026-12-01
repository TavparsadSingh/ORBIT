package com.orbit.backend.repository;

import com.orbit.backend.model.ServiceEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ServiceRepository extends JpaRepository<ServiceEntity, UUID> {
    List<ServiceEntity> findByProjectId(UUID projectId);
    Optional<ServiceEntity> findByName(String name);
    List<ServiceEntity> findByClusterTargetId(UUID clusterTargetId);
    Optional<ServiceEntity> findByProjectIdAndName(UUID projectId, String name);
}
