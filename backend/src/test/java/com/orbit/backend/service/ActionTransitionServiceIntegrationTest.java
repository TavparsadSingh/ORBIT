package com.orbit.backend.service;

import com.orbit.backend.dto.ApiException;
import com.orbit.backend.model.*;
import com.orbit.backend.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.boot.test.context.SpringBootTest;
import jakarta.persistence.EntityManager;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

@SpringBootTest
class ActionTransitionServiceIntegrationTest {

    @Autowired ActionTransitionService transitions;
    @Autowired ProjectRepository projectRepository;
    @Autowired ServiceRepository serviceRepository;
    @Autowired IncidentRepository incidentRepository;
    @Autowired DiagnosisRepository diagnosisRepository;
    @SpyBean ActionRepository actionRepository;
    @Autowired ApprovalRepository approvalRepository;
    @Autowired UserRepository userRepository;
    @Autowired AuditLogRepository auditLogRepository;
    @Autowired EntityManager entityManager;

    private ServiceEntity service;
    private IncidentEntity incident;
    private ActionEntity action;
    private ApprovalEntity approval;
    private UserEntity operator;

    @BeforeEach
    void createPendingAction() {
        String suffix = UUID.randomUUID().toString();
        UUID projectId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();
        UUID incidentId = UUID.randomUUID();
        UUID diagnosisId = UUID.randomUUID();
        UUID actionId = UUID.randomUUID();
        UUID approvalId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        projectRepository.save(new ProjectEntity(projectId, "transition-test-" + suffix, "test"));
        service = serviceRepository.save(new ServiceEntity(serviceId, projectId, UUID.randomUUID(),
                "orders-" + suffix, "orbit-demo", "orders-service", "Deployment",
                "{\"app\":\"orders-service\"}", "UNKNOWN"));
        incident = incidentRepository.save(new IncidentEntity(incidentId, "INC-" + suffix,
                projectId, serviceId, "OPERATOR", "CrashLoopBackOff", "test incident", "PENDING_APPROVAL"));
        diagnosisRepository.save(new DiagnosisEntity(diagnosisId, incidentId, "CRASH_LOOP",
                "test diagnosis", BigDecimal.valueOf(0.95), "[]", "test", "{}"));
        action = actionRepository.save(new ActionEntity(actionId, incidentId, diagnosisId,
                "SCALE", serviceId, "{\"replicas\":2}", "bounded scale", "MEDIUM",
                true, "PENDING_APPROVAL", "PASSED", "allowed", "2 replicas ready"));
        approval = approvalRepository.save(new ApprovalEntity(approvalId, actionId, incidentId));
        operator = userRepository.save(new UserEntity(userId, "operator-" + suffix,
                "test-hash", "OPERATOR", false));
    }

    @Test
    void approvalCommitsFingerprintAndRelatedStateAtomically() {
        ActionTransitionService.TransitionOutcome outcome =
                transitions.decideApproval(approval.getId(), operator, true, "reviewed");

        assertTrue(outcome.succeeded());
        ApprovalEntity savedApproval = approvalRepository.findById(approval.getId()).orElseThrow();
        ActionEntity savedAction = actionRepository.findById(action.getId()).orElseThrow();
        IncidentEntity savedIncident = incidentRepository.findById(incident.getId()).orElseThrow();
        assertEquals("APPROVED", savedApproval.getDecision());
        assertEquals(ActionTransitionService.FINGERPRINT_VERSION, savedApproval.getFingerprintVersion());
        assertTrue(savedApproval.getApprovedFingerprint().contains("\"actionId\":\"" + action.getId() + "\""));
        assertTrue(savedApproval.getApprovedFingerprint().contains(
                "\"clusterTargetId\":\"" + service.getClusterTargetId() + "\""));
        assertTrue(savedApproval.getApprovedFingerprint().contains(
                "\"selector\":{\"app\":\"orders-service\"}"));
        assertTrue(transitions.fingerprintMatches(savedApproval, action, service));
        assertEquals("APPROVED", savedAction.getStatus());
        assertEquals("APPROVED", savedIncident.getStatus());
        assertTrue(auditLogRepository.findByIncidentIdOrderByCreatedAtAsc(incident.getId()).stream()
                .anyMatch(audit -> "ACTION_APPROVED".equals(audit.getEventType())
                        && audit.getEventData().contains("approval_recorded")));
    }

    @Test
    void blockedApprovalCommitsBlockedStateBeforeHttpErrorIsRaised() {
        action.setPolicyStatus("BLOCKED");
        actionRepository.save(action);

        ActionTransitionService.TransitionOutcome outcome =
                transitions.decideApproval(approval.getId(), operator, true, "reviewed");
        assertEquals("ACTION_NOT_ALLOWED", outcome.errorCode());
        assertThrows(ApiException.class, outcome::throwIfFailed);

        assertEquals("BLOCKED", approvalRepository.findById(approval.getId()).orElseThrow().getDecision());
        assertEquals("BLOCKED", actionRepository.findById(action.getId()).orElseThrow().getStatus());
        assertEquals("BLOCKED", incidentRepository.findById(incident.getId()).orElseThrow().getStatus());
        assertTrue(auditLogRepository.findByIncidentIdOrderByCreatedAtAsc(incident.getId()).stream()
                .anyMatch(audit -> "ACTION_BLOCKED".equals(audit.getEventType())));
    }

    @Test
    void repeatedApprovalIsRejectedAndDoesNotAddAnotherAudit() {
        assertTrue(transitions.decideApproval(approval.getId(), operator, true, "first").succeeded());
        int auditCount = auditLogRepository.findByIncidentIdOrderByCreatedAtAsc(incident.getId()).size();

        ActionTransitionService.TransitionOutcome repeated =
                transitions.decideApproval(approval.getId(), operator, true, "second");

        assertEquals("INVALID_APPROVAL_STATE", repeated.errorCode());
        assertEquals(auditCount, auditLogRepository.findByIncidentIdOrderByCreatedAtAsc(incident.getId()).size());
    }

    @Test
    void changingWorkloadIdentityInvalidatesApprovedFingerprint() {
        transitions.decideApproval(approval.getId(), operator, true, "reviewed");
        ApprovalEntity savedApproval = approvalRepository.findById(approval.getId()).orElseThrow();
        service.setWorkloadName("different-deployment");
        ServiceEntity changedService = serviceRepository.save(service);

        assertFalse(transitions.fingerprintMatches(savedApproval, action, changedService));
    }

    @Test
    void changingClusterTargetOrSelectorInvalidatesApprovedFingerprint() {
        transitions.decideApproval(approval.getId(), operator, true, "reviewed");
        ApprovalEntity savedApproval = approvalRepository.findById(approval.getId()).orElseThrow();

        UUID originalTargetId = service.getClusterTargetId();
        service.setClusterTargetId(UUID.randomUUID());
        assertFalse(transitions.fingerprintMatches(savedApproval, action, service));

        service.setClusterTargetId(originalTargetId);
        service.setSelectorJson("{\"app\":\"different-workload\"}");
        assertFalse(transitions.fingerprintMatches(savedApproval, action, service));
    }

    @Test
    void persistenceFailureRollsBackApprovalFingerprintAndRelatedState() {
        doThrow(new IllegalStateException("injected persistence failure"))
                .when(actionRepository).save(any(ActionEntity.class));

        assertThrows(RuntimeException.class,
                () -> transitions.decideApproval(approval.getId(), operator, true, "reviewed"));

        entityManager.clear();
        ApprovalEntity savedApproval = approvalRepository.findById(approval.getId()).orElseThrow();
        ActionEntity savedAction = actionRepository.findById(action.getId()).orElseThrow();
        IncidentEntity savedIncident = incidentRepository.findById(incident.getId()).orElseThrow();
        assertEquals("PENDING", savedApproval.getDecision());
        assertNull(savedApproval.getApprovedFingerprint());
        assertNull(savedApproval.getFingerprintVersion());
        assertEquals("PENDING_APPROVAL", savedAction.getStatus());
        assertEquals("PENDING_APPROVAL", savedIncident.getStatus());
        assertTrue(auditLogRepository.findByIncidentIdOrderByCreatedAtAsc(incident.getId()).isEmpty());
    }
}
