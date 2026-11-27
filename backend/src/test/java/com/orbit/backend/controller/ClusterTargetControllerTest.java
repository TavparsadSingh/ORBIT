package com.orbit.backend.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orbit.backend.dto.ApiException;
import com.orbit.backend.model.ClusterTargetEntity;
import com.orbit.backend.repository.ClusterTargetRepository;
import com.orbit.backend.service.ClusterTargetService;
import com.orbit.backend.service.ProjectAuthorizationService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ClusterTargetControllerTest {

    private final ClusterTargetRepository repository = mock(ClusterTargetRepository.class);
    private final ClusterTargetService service = mock(ClusterTargetService.class);
    private final ProjectAuthorizationService authorization = mock(ProjectAuthorizationService.class);
    private final ClusterTargetController controller = new ClusterTargetController(
            repository, service, authorization);

    @Test
    void listReturnsOnlyNonsecretFields() throws Exception {
        UUID projectId = UUID.randomUUID();
        ClusterTargetEntity target = target(projectId);
        when(repository.findByProjectIdOrderByNameAsc(projectId)).thenReturn(List.of(target));
        when(service.parseNamespaces(target.getAllowedNamespacesJson())).thenReturn(List.of("orbit-demo"));

        var response = controller.list(projectId.toString());

        assertEquals(200, response.getStatusCode().value());
        assertEquals(1, response.getBody().targets().size());
        String json = new ObjectMapper().writeValueAsString(response.getBody());
        assertFalse(json.contains("kubeconfig"));
        assertFalse(json.contains("credentialPath"));
        assertEquals("local-kind", response.getBody().targets().getFirst().credentialRef());
    }

    @Test
    void createValidatesTargetAndReturnsCreatedResource() {
        UUID projectId = UUID.randomUUID();
        ClusterTargetEntity target = target(projectId);
        when(repository.findByProjectIdOrderByNameAsc(projectId)).thenReturn(List.of());
        when(service.create(projectId, "local-kind", "kind-orbit-cluster", "local-kind",
                List.of("orbit-demo"))).thenReturn(target);
        when(service.parseNamespaces(target.getAllowedNamespacesJson())).thenReturn(List.of("orbit-demo"));

        var response = controller.create(projectId.toString(), new ClusterTargetController.CreateTargetRequest(
                "local-kind", "kind-orbit-cluster", "local-kind", List.of("orbit-demo")));

        assertEquals(201, response.getStatusCode().value());
        assertEquals("local-kind", response.getBody().name());
        verify(authorization).requireProjectAdmin(eq(projectId), any());
    }

    @Test
    void createRejectsDuplicateNameBeforeValidation() {
        UUID projectId = UUID.randomUUID();
        when(repository.findByProjectIdOrderByNameAsc(projectId))
                .thenReturn(List.of(target(projectId)));

        ApiException ex = assertThrows(ApiException.class, () -> controller.create(projectId.toString(),
                new ClusterTargetController.CreateTargetRequest(
                        "local-kind", "kind-orbit-cluster", "local-kind", List.of("orbit-demo"))));

        assertEquals("TARGET_NAME_CONFLICT", ex.getCode());
        verifyNoInteractions(service);
    }

    @Test
    void updateRequiresExistingProjectTargetAndEnabledFlag() {
        UUID projectId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        when(repository.findByIdAndProjectId(targetId, projectId)).thenReturn(Optional.empty());

        ApiException notFound = assertThrows(ApiException.class, () -> controller.update(
                projectId.toString(), targetId.toString(), new ClusterTargetController.UpdateTargetRequest(
                        "x", "kind-orbit-cluster", "local-kind", List.of("orbit-demo"), true)));
        assertEquals("NOT_FOUND", notFound.getCode());

        ClusterTargetEntity target = target(projectId);
        when(repository.findByIdAndProjectId(targetId, projectId)).thenReturn(Optional.of(target));
        when(repository.findByProjectIdOrderByNameAsc(projectId)).thenReturn(List.of(target));
        ApiException missingEnabled = assertThrows(ApiException.class, () -> controller.update(
                projectId.toString(), targetId.toString(), new ClusterTargetController.UpdateTargetRequest(
                        "x", "kind-orbit-cluster", "local-kind", List.of("orbit-demo"), null)));
        assertEquals("INVALID_PARAMETERS", missingEnabled.getCode());

        target.setId(targetId);
        when(service.update(target, "renamed", "kind-orbit-cluster", "local-kind",
                List.of("orbit-demo"), true)).thenReturn(target);
        when(service.parseNamespaces(target.getAllowedNamespacesJson())).thenReturn(List.of("orbit-demo"));
        var updated = controller.update(projectId.toString(), targetId.toString(),
                new ClusterTargetController.UpdateTargetRequest(
                        "renamed", "kind-orbit-cluster", "local-kind", List.of("orbit-demo"), true));

        assertEquals(200, updated.getStatusCode().value());
        verify(authorization, times(3)).requireProjectAdmin(eq(projectId), any());
        verify(service).update(target, "renamed", "kind-orbit-cluster", "local-kind",
                List.of("orbit-demo"), true);
    }

    private ClusterTargetEntity target(UUID projectId) {
        return new ClusterTargetEntity(UUID.randomUUID(), projectId, "local-kind",
                "kind-orbit-cluster", "local-kind", "[\"orbit-demo\"]", true);
    }
}
