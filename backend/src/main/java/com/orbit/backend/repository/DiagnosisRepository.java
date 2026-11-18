package com.orbit.backend.repository;

import com.orbit.backend.model.DiagnosisEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface DiagnosisRepository extends JpaRepository<DiagnosisEntity, UUID> {
    Optional<DiagnosisEntity> findByIncidentId(UUID incidentId);
}
