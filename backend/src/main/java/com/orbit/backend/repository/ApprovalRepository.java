package com.orbit.backend.repository;

import com.orbit.backend.model.ApprovalEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ApprovalRepository extends JpaRepository<ApprovalEntity, UUID> {
    Optional<ApprovalEntity> findByActionId(UUID actionId);
    List<ApprovalEntity> findByDecision(String decision);
}
