package com.orbit.backend.service;

import com.orbit.backend.model.ClusterTargetEntity;
import com.orbit.backend.model.ServiceEntity;
import com.orbit.backend.model.UserEntity;
import com.orbit.backend.repository.ClusterTargetRepository;
import com.orbit.backend.repository.DeploymentRepository;
import com.orbit.backend.repository.ProjectMembershipRepository;
import com.orbit.backend.repository.ProjectRepository;
import com.orbit.backend.repository.ServiceRepository;
import com.orbit.backend.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class DataInitializerTest {

    @Test
    void startupDoesNotRepairServiceToAnotherProjectsTargetOrRegisterIt() {
        UserRepository users = mock(UserRepository.class);
        ProjectRepository projects = mock(ProjectRepository.class);
        ServiceRepository services = mock(ServiceRepository.class);
        DeploymentRepository deployments = mock(DeploymentRepository.class);
        ClusterTargetRepository targets = mock(ClusterTargetRepository.class);
        ProjectMembershipRepository memberships = mock(ProjectMembershipRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        ClusterRuntime runtime = mock(ClusterRuntime.class);
        ClusterTargetService targetService = mock(ClusterTargetService.class);
        KubeconfigResolver resolver = mock(KubeconfigResolver.class);

        UserEntity operator = new UserEntity(UUID.randomUUID(), "operator", "hash", "OPERATOR", false);
        when(users.findByUsername("operator")).thenReturn(Optional.of(operator));
        when(projects.count()).thenReturn(1L);
        when(services.count()).thenReturn(1L);

        ClusterTargetEntity otherProjectsTarget = new ClusterTargetEntity(
                UUID.randomUUID(), DataInitializer.DEFAULT_PROJECT_ID, "local-kind", "kind-orbit-cluster",
                "local-kind", "[\"orbit-demo\"]", false);
        when(targets.findByProjectIdOrderByNameAsc(DataInitializer.DEFAULT_PROJECT_ID))
                .thenReturn(List.of(otherProjectsTarget));

        UUID serviceProjectId = UUID.randomUUID();
        ServiceEntity service = new ServiceEntity(
                UUID.randomUUID(), serviceProjectId, otherProjectsTarget.getId(), "orders",
                "orbit-demo", "orders", "Deployment", "{\"app\":\"orders\"}", "HEALTHY");
        when(services.findAll()).thenReturn(List.of(service));
        when(targets.findByIdAndProjectId(otherProjectsTarget.getId(), serviceProjectId))
                .thenReturn(Optional.empty());
        when(targets.findAll()).thenReturn(List.of(otherProjectsTarget));

        DataInitializer initializer = new DataInitializer(users, projects, services, deployments,
                targets, memberships, encoder, runtime, targetService, resolver);
        initializer.run(null);

        assertEquals("UNKNOWN", service.getStatus());
        verify(services).save(service);
        verify(targets).findByIdAndProjectId(otherProjectsTarget.getId(), serviceProjectId);
        verifyNoInteractions(runtime, resolver);
        verify(memberships, never()).save(any());
    }
}
