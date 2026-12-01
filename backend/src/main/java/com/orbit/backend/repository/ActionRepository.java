package com.orbit.backend.repository;

import com.orbit.backend.model.ActionEntity;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ActionRepository extends JpaRepository<ActionEntity, UUID> {
    Optional<ActionEntity> findByIncidentId(UUID incidentId);
    List<ActionEntity> findByStatus(String status);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional
    @Query("update ActionEntity action set action.status = :claimedStatus "
            + "where action.id = :actionId and action.status = :expectedStatus")
    int claimStatus(@Param("actionId") UUID actionId,
                    @Param("expectedStatus") String expectedStatus,
                    @Param("claimedStatus") String claimedStatus);
}
