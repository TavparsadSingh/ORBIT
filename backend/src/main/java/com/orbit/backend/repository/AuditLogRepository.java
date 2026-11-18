package com.orbit.backend.repository;

import com.orbit.backend.model.AuditLogEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface AuditLogRepository extends JpaRepository<AuditLogEntity, UUID> {
    List<AuditLogEntity> findByIncidentIdOrderByCreatedAtAsc(UUID incidentId);
}
