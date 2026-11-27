package com.orbit.backend.controller;

import com.orbit.backend.auth.AuthInterceptor;
import com.orbit.backend.dto.AiDto;
import com.orbit.backend.dto.ApiException;
import com.orbit.backend.model.ServiceEntity;
import com.orbit.backend.model.UserEntity;
import com.orbit.backend.repository.ProjectRepository;
import com.orbit.backend.repository.ServiceRepository;
import com.orbit.backend.service.AiClientService;
import com.orbit.backend.service.ClusterRuntime;
import com.orbit.backend.service.ServiceHealthSnapshot;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AiControllerTest {

    private final AiClientService aiClientService = mock(AiClientService.class);
    private final ServiceRepository serviceRepository = mock(ServiceRepository.class);
    private final ProjectRepository projectRepository = mock(ProjectRepository.class);
    private final ClusterRuntime clusterRuntime = mock(ClusterRuntime.class);

    private final AiController controller = new AiController(
            aiClientService,
            serviceRepository,
            projectRepository,
            clusterRuntime
    );

    private MockHttpServletRequest authenticatedRequest() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        UserEntity user = new UserEntity(UUID.randomUUID(), "operator", "hash", "OPERATOR", false);
        req.setAttribute(AuthInterceptor.CURRENT_USER_ATTR, user);
        return req;
    }

    @Test
    void getProvidersRequiresAuthentication() {
        MockHttpServletRequest unauthReq = new MockHttpServletRequest();
        ApiException ex = assertThrows(ApiException.class, () -> controller.getProviders(unauthReq));
        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
    }

    @Test
    void getProvidersReturnsConfiguredProvidersWithoutSecrets() {
        AiDto.ProvidersResponse expected = new AiDto.ProvidersResponse(
                List.of(
                        new AiDto.ProviderInfo("ollama", "Local Ollama", "qwen2.5-coder:7b", true, true),
                        new AiDto.ProviderInfo("openai", "OpenAI-Compatible API", "deepseek-chat", true, false)
                ),
                "ollama"
        );
        when(aiClientService.getProviders()).thenReturn(expected);

        ResponseEntity<AiDto.ProvidersResponse> resp = controller.getProviders(authenticatedRequest());
        assertEquals(HttpStatus.OK, resp.getStatusCode());
        assertNotNull(resp.getBody());
        assertEquals("ollama", resp.getBody().getDefaultProvider());
        assertEquals(2, resp.getBody().getProviders().size());
    }

    @Test
    void chatAuthorizesUserAgainstServiceProjectAndRejectsMissingProject() {
        UUID serviceId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        ServiceEntity svc = new ServiceEntity(serviceId, projectId, "orders", "orbit-demo", "orders", "Deployment", "HEALTHY");
        when(serviceRepository.findById(serviceId)).thenReturn(Optional.of(svc));
        when(projectRepository.existsById(projectId)).thenReturn(false);

        AiDto.AgentChatRequest req = new AiDto.AgentChatRequest(serviceId.toString(), "ollama", null, "Check health");

        ApiException ex = assertThrows(ApiException.class, () -> controller.chat(req, authenticatedRequest()));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
        verifyNoInteractions(clusterRuntime);
        verifyNoInteractions(aiClientService);
    }

    @Test
    void chatReadsHealthAndEvidenceOnlyAndNeverMutatesRuntime() {
        UUID serviceId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        ServiceEntity svc = new ServiceEntity(serviceId, projectId, "orders", "orbit-demo", "orders", "Deployment", "UNHEALTHY");
        when(serviceRepository.findById(serviceId)).thenReturn(Optional.of(svc));
        when(projectRepository.existsById(projectId)).thenReturn(true);

        Instant observedAt = Instant.parse("2026-11-27T18:00:00Z");
        when(clusterRuntime.getHealthSnapshot(serviceId.toString())).thenReturn(
                ServiceHealthSnapshot.limitReason("KUBERNETES", observedAt, 2, 0, 5, 10, 128, 512, "UNHEALTHY", false, "CrashLoopBackOff")
        );
        when(clusterRuntime.gatherEvidenceBundle(serviceId.toString())).thenReturn(
                Map.of("kubernetes", Map.of("pods", List.of(Map.of("name", "orders-1", "reason", "CrashLoopBackOff"))))
        );

        when(aiClientService.chat(eq(serviceId.toString()), eq("openai"), isNull(), eq("Why is orders failing?"), anyMap()))
                .thenReturn(Map.of(
                        "conversationId", "conv-123",
                        "providerId", "openai",
                        "model", "openai/deepseek-chat",
                        "answer", "Pod orders-1 is in CrashLoopBackOff.",
                        "proposal", Map.of(
                                "actionType", "ROLLBACK",
                                "parameters", Map.of("targetRevision", 1),
                                "reason", "Revert crashing deployment"
                        )
                ));

        AiDto.AgentChatRequest req = new AiDto.AgentChatRequest(serviceId.toString(), "openai", null, "Why is orders failing?");
        ResponseEntity<AiDto.AgentChatResponse> resp = controller.chat(req, authenticatedRequest());

        assertEquals(HttpStatus.OK, resp.getStatusCode());
        AiDto.AgentChatResponse body = resp.getBody();
        assertNotNull(body);
        assertEquals("conv-123", body.getConversationId());
        assertEquals("openai", body.getProviderId());
        assertEquals("KUBERNETES", body.getEvidence().getSource());
        assertEquals("UNHEALTHY", body.getEvidence().getStatus());
        assertEquals("2026-11-27T18:00:00Z", body.getEvidence().getObservedAt());
        assertFalse(body.getEvidence().isStale());
        assertEquals("ROLLBACK", body.getProposal().getActionType());

        // Proof of read-only boundary: only getHealthSnapshot and gatherEvidenceBundle are called
        verify(clusterRuntime).getHealthSnapshot(serviceId.toString());
        verify(clusterRuntime).gatherEvidenceBundle(serviceId.toString());
        verify(clusterRuntime, never()).executeRestart(anyString());
        verify(clusterRuntime, never()).executeRollback(anyString(), anyInt());
        verify(clusterRuntime, never()).executeScale(anyString(), anyInt());
        verify(clusterRuntime, never()).injectFault(anyString(), anyString());
    }

    @Test
    void chatDoesNotFabricateHealthyStateWhenEvidenceUnavailable() {
        UUID serviceId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        ServiceEntity svc = new ServiceEntity(serviceId, projectId, "orders", "orbit-demo", "orders", "Deployment", "UNKNOWN");
        when(serviceRepository.findById(serviceId)).thenReturn(Optional.of(svc));
        when(projectRepository.existsById(projectId)).thenReturn(true);

        when(clusterRuntime.getHealthSnapshot(serviceId.toString())).thenReturn(
                ServiceHealthSnapshot.unknown("KUBERNETES", "cluster health read failed")
        );
        when(clusterRuntime.gatherEvidenceBundle(serviceId.toString()))
                .thenThrow(new ApiException("KUBERNETES_UNAVAILABLE", "kubectl timed out", HttpStatus.SERVICE_UNAVAILABLE));

        when(aiClientService.chat(eq(serviceId.toString()), eq("ollama"), isNull(), eq("Is orders healthy?"), anyMap()))
                .thenReturn(Map.of(
                        "conversationId", "conv-456",
                        "providerId", "ollama",
                        "model", "ollama/qwen2.5-coder:7b",
                        "answer", "Evidence is currently unavailable from Kubernetes."
                ));

        AiDto.AgentChatRequest req = new AiDto.AgentChatRequest(serviceId.toString(), "ollama", null, "Is orders healthy?");
        ResponseEntity<AiDto.AgentChatResponse> resp = controller.chat(req, authenticatedRequest());

        assertEquals(HttpStatus.OK, resp.getStatusCode());
        AiDto.AgentChatResponse body = resp.getBody();
        assertNotNull(body);
        assertEquals("UNKNOWN", body.getEvidence().getStatus());
        assertEquals("cluster health read failed", body.getEvidence().getReason());
        assertNull(body.getProposal());
    }
}
