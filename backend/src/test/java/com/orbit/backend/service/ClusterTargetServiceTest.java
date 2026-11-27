package com.orbit.backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orbit.backend.config.ClusterTargetProperties;
import com.orbit.backend.dto.ApiException;
import com.orbit.backend.model.ClusterTargetEntity;
import com.orbit.backend.repository.ClusterTargetRepository;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ClusterTargetServiceTest {

    private final ClusterTargetRepository repository = mock(ClusterTargetRepository.class);
    private final KubeconfigResolver resolver = mock(KubeconfigResolver.class);
    private final ClusterTargetService service = new ClusterTargetService(
            repository, resolver, new ObjectMapper());

    @Test
    void createsNormalizedTargetOnlyAfterCredentialAndContextValidation() {
        UUID projectId = UUID.randomUUID();
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        ClusterTargetEntity target = service.create(projectId, " local-kind ",
                "kind-orbit-cluster", "local-kind", List.of("orbit-demo", "orbit-demo"));

        assertEquals("local-kind", target.getName());
        assertEquals("[\"orbit-demo\"]", target.getAllowedNamespacesJson());
        assertTrue(target.isEnabled());
        verify(resolver).validate("local-kind", "kind-orbit-cluster");
    }

    @Test
    void rejectsInvalidNamespacesRefsAndContextsBeforeSaving() {
        assertThrows(ApiException.class, () -> service.create(UUID.randomUUID(), "x",
                "kind-orbit-cluster", "local-kind", List.of("Bad_Namespace")));
        assertThrows(ApiException.class, () -> service.create(UUID.randomUUID(), "x",
                "kind-orbit-cluster", "Local", List.of("orbit-demo")));
        assertThrows(ApiException.class, () -> service.create(UUID.randomUUID(), "x",
                "bad context", "local-kind", List.of("orbit-demo")));
        assertThrows(ApiException.class, () -> service.create(UUID.randomUUID(), "x",
                "kind-orbit-cluster", "local-kind", List.of()));
        verify(repository, never()).save(any());
    }

    @Test
    void selectorGrammarRequiresOneToThirtyTwoPlainLabelPairs() {
        assertDoesNotThrow(() -> ClusterTargetService.validateSelector(
                java.util.Map.of("app", "orders-service")));
        assertThrows(ApiException.class, () -> ClusterTargetService.validateSelector(java.util.Map.of()));
        assertThrows(ApiException.class, () -> ClusterTargetService.validateSelector(
                java.util.Map.of("bad key", "value")));
        assertThrows(ApiException.class, () -> ClusterTargetService.validateSelector(
                java.util.Map.of("app", "bad value")));
        java.util.Map<String, String> tooMany = new java.util.LinkedHashMap<>();
        for (int i = 0; i < 33; i++) tooMany.put("k" + i, "v");
        assertThrows(ApiException.class, () -> ClusterTargetService.validateSelector(tooMany));
    }

    @Test
    void workloadNameAndKindContractIsExplicit() {
        assertEquals("orders-service", ClusterTargetService.requireWorkloadName("orders-service"));
        assertEquals("Deployment", ClusterTargetService.requireWorkloadKind("Deployment"));
        assertThrows(ApiException.class, () -> ClusterTargetService.requireWorkloadName("Bad_Name"));
        assertThrows(ApiException.class, () -> ClusterTargetService.requireWorkloadName("a..b"));
        assertThrows(ApiException.class, () -> ClusterTargetService.requireWorkloadKind("StatefulSet"));
    }

    @Test
    void disabledUpdateSkipsCredentialProbeButStillValidatesSyntax() {
        ClusterTargetEntity target = new ClusterTargetEntity(UUID.randomUUID(), UUID.randomUUID(),
                "old", "kind-orbit-cluster", "local-kind", "[\"orbit-demo\"]", true);
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        ClusterTargetEntity updated = service.update(target, "new", "kind-orbit-cluster",
                "local-kind", List.of("orbit-demo"), false);

        assertFalse(updated.isEnabled());
        verifyNoInteractions(resolver);
        assertThrows(ApiException.class, () -> service.update(target, "new", "kind-orbit-cluster",
                "local-kind", List.of("BAD"), false));
    }

    @Test
    void enablingUpdateValidatesCredentialAndContextBeforeSaving() {
        ClusterTargetEntity target = new ClusterTargetEntity(UUID.randomUUID(), UUID.randomUUID(),
                "local-kind", "kind-orbit-cluster", "local-kind", "[\"orbit-demo\"]", false);
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        ClusterTargetEntity enabled = service.update(target, "local-kind", "kind-orbit-cluster",
                "local-kind", List.of("orbit-demo"), true);

        assertTrue(enabled.isEnabled());
        verify(resolver).validate("local-kind", "kind-orbit-cluster");
        verify(repository).save(target);

        reset(repository, resolver);
        doThrow(new ApiException("INVALID_PARAMETERS", "missing credential", 
                org.springframework.http.HttpStatus.BAD_REQUEST))
                .when(resolver).validate("local-kind", "kind-orbit-cluster");
        assertThrows(ApiException.class, () -> service.update(target, "local-kind", "kind-orbit-cluster",
                "local-kind", List.of("orbit-demo"), true));
        verify(repository, never()).save(any());
    }
}
