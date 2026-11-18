package com.orbit.backend.repository;

import com.orbit.backend.model.IncidentEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface IncidentRepository extends JpaRepository<IncidentEntity, UUID> {
    List<IncidentEntity> findByProjectIdOrderByCreatedAtDesc(UUID projectId);
    Optional<IncidentEntity> findByIncidentNumber(String incidentNumber);
}
