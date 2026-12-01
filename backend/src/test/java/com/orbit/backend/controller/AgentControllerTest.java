package com.orbit.backend.controller;

import com.orbit.backend.dto.ApiException;
import com.orbit.backend.model.ServiceEntity;
import com.orbit.backend.repository.ServiceRepository;
import com.orbit.backend.service.AiClientService;
import com.orbit.backend.service.ClusterRuntime;
import com.orbit.backend.service.ProjectAuthorizationService;
import com.orbit.backend.service.ServiceHealthSnapshot;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AgentControllerTest {
    private final ServiceRepository serviceRepository = mock(ServiceRepository.class);
    private final ClusterRuntime clusterRuntime = mock(ClusterRuntime.class);
    private final AiClientService aiClientService = mock(AiClientService.class);
    private final ProjectAuthorizationService authorization = mock(ProjectAuthorizationService.class);
    private final AgentController controller = new AgentController(
            serviceRepository, clusterRuntime, aiClientService, authorization);

    @Test
    void chatUsesFreshLiveEvidenceAndOnlyReturnsAnAdvisoryProposal() {
        UUID projectId = UUID.randomUUID();
        ServiceEntity service = service(projectId);
        when(serviceRepository.findById(service.getId())).thenReturn(Optional.of(service));
        when(clusterRuntime.getHealthSnapshot(service.getId().toString())).thenReturn(freshHealth());
        when(clusterRuntime.gatherEvidenceBundle(service.getId().toString())).thenReturn(
                Map.of("rawPods", "raw dump", "kubernetes", Map.of("pods", List.of()),
                        "adapter", Map.of("clusterReachable", true)));
        when(aiClientService.chat(eq("ollama"), anyList(), anyMap())).thenReturn(Map.of(
                "providerId", "ollama", "model", "local-model", "answer", "The deployment is degraded.",
                "proposal", Map.of("actionType", "ROLLBACK"), "securityFlags", Map.of()));
        AgentController.AgentChatRequest request = request(service, "ollama");

        var response = controller.chat(request);

        assertEquals(200, response.getStatusCode().value());
        assertEquals("The deployment is degraded.", response.getBody().get("answer"));
        assertEquals("KUBERNETES", ((Map<?, ?>) response.getBody().get("evidence")).get("source"));
        assertEquals("ollama", response.getBody().get("providerId"));
        verify(aiClientService).chat(eq("ollama"), anyList(), argThat(evidence -> !evidence.containsKey("rawPods")));
        verify(clusterRuntime, never()).executeRestart(anyString());
        verify(clusterRuntime, never()).executeRollback(anyString(), anyInt());
        verify(clusterRuntime, never()).executeScale(anyString(), anyInt());
    }

    @Test
    void chatRejectsStaleOrUnavailableHealthBeforeEvidenceOrProviderCalls() {
        ServiceEntity service = service(UUID.randomUUID());
        when(serviceRepository.findById(service.getId())).thenReturn(Optional.of(service));
        when(clusterRuntime.getHealthSnapshot(service.getId().toString())).thenReturn(
                ServiceHealthSnapshot.limitReason("KUBERNETES", Instant.now().minusSeconds(300),
                        2, 1, 0, null, null, null, "DEGRADED", true, "expired"));

        ApiException error = assertThrows(ApiException.class, () -> controller.chat(request(service, "ollama")));

        assertEquals("LIVE_HEALTH_UNAVAILABLE", error.getCode());
        verify(clusterRuntime, never()).gatherEvidenceBundle(anyString());
        verifyNoInteractions(aiClientService);
    }

    @Test
    void externalProviderRequiresExplicitEvidenceDisclosure() {
        ServiceEntity service = service(UUID.randomUUID());
        when(serviceRepository.findById(service.getId())).thenReturn(Optional.of(service));
        when(clusterRuntime.getHealthSnapshot(service.getId().toString())).thenReturn(freshHealth());
        when(clusterRuntime.gatherEvidenceBundle(service.getId().toString())).thenReturn(
                Map.of("adapter", Map.of("clusterReachable", true)));
        AgentController.AgentChatRequest request = request(service, "openai-compatible");

        ApiException error = assertThrows(ApiException.class, () -> controller.chat(request));

        assertEquals("EXTERNAL_EVIDENCE_CONSENT_REQUIRED", error.getCode());
        assertEquals(HttpStatus.PRECONDITION_REQUIRED, error.getStatus());
        verifyNoInteractions(aiClientService);
    }

    @Test
    void crossProjectAccessStopsBeforeLiveEvidenceOrProviderUse() {
        ServiceEntity service = service(UUID.randomUUID());
        when(serviceRepository.findById(service.getId())).thenReturn(Optional.of(service));
        doThrow(new ApiException("PROJECT_ACCESS_DENIED", "denied", HttpStatus.FORBIDDEN))
                .when(authorization).requireRead(eq(service.getProjectId()), any());

        ApiException error = assertThrows(ApiException.class, () -> controller.chat(request(service, "ollama")));

        assertEquals("PROJECT_ACCESS_DENIED", error.getCode());
        verifyNoInteractions(clusterRuntime, aiClientService);
    }

    @Test
    void evidenceBundleWithoutReachableClusterFailsClosed() {
        ServiceEntity service = service(UUID.randomUUID());
        when(serviceRepository.findById(service.getId())).thenReturn(Optional.of(service));
        when(clusterRuntime.getHealthSnapshot(service.getId().toString())).thenReturn(freshHealth());
        when(clusterRuntime.gatherEvidenceBundle(service.getId().toString())).thenReturn(
                Map.of("adapter", Map.of("clusterReachable", false)));

        ApiException error = assertThrows(ApiException.class, () -> controller.chat(request(service, "ollama")));

        assertEquals("LIVE_EVIDENCE_UNAVAILABLE", error.getCode());
        verifyNoInteractions(aiClientService);
    }

    private ServiceHealthSnapshot freshHealth() {
        return ServiceHealthSnapshot.limitReason("KUBERNETES", Instant.now(), 2, 1, 0,
                null, null, null, "DEGRADED", false, "rollout incomplete");
    }

    private AgentController.AgentChatRequest request(ServiceEntity service, String providerId) {
        AgentController.AgentChatRequest request = new AgentController.AgentChatRequest();
        request.setServiceId(service.getId().toString());
        request.setProviderId(providerId);
        request.setMessage("Explain the current rollout.");
        return request;
    }

    private ServiceEntity service(UUID projectId) {
        return new ServiceEntity(UUID.randomUUID(), projectId, UUID.randomUUID(), "orders",
                "orbit-demo", "orders-service", "Deployment", "{\"app\":\"orders-service\"}", "UNKNOWN");
    }
}
