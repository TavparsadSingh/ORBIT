package com.orbit.backend.repository;

import com.orbit.backend.model.DeploymentEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface DeploymentRepository extends JpaRepository<DeploymentEntity, UUID> {
    List<DeploymentEntity> findByServiceIdOrderByRevisionDesc(UUID serviceId);
    Optional<DeploymentEntity> findTopByServiceIdOrderByRevisionDesc(UUID serviceId);
}
