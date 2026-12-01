package com.orbit.backend.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orbit.backend.dto.ApiException;
import com.orbit.backend.dto.ProjectServiceDto;
import com.orbit.backend.model.ClusterTargetEntity;
import com.orbit.backend.model.ServiceEntity;
import com.orbit.backend.repository.AuditLogRepository;
import com.orbit.backend.repository.ClusterTargetRepository;
import com.orbit.backend.repository.DeploymentRepository;
import com.orbit.backend.repository.IncidentRepository;
import com.orbit.backend.repository.ServiceRepository;
import com.orbit.backend.service.ClusterRuntime;
import com.orbit.backend.service.ServiceHealthSnapshot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ServiceControllerTest {

    @Mock ServiceRepository serviceRepository;
    @Mock DeploymentRepository deploymentRepository;
    @Mock IncidentRepository incidentRepository;
    @Mock AuditLogRepository auditLogRepository;
    @Mock ClusterTargetRepository clusterTargetRepository;
    @Mock ClusterRuntime clusterRuntime;
    @Mock ObjectMapper objectMapper;

    private ServiceController controller() {
        return new ServiceController(serviceRepository, deploymentRepository,
                incidentRepository, auditLogRepository, clusterTargetRepository, clusterRuntime, objectMapper);
    }

    private ClusterTargetEntity mockTarget(UUID projectId) {
        ClusterTargetEntity target = new ClusterTargetEntity(
                UUID.randomUUID(), projectId, "default", "kind-default",
                "kind-config", "[\"default\", \"production\"]", true);
        return target;
    }

    @Test
    void serviceListUsesRuntimeHealthAndDoesNotFallBackToPersistedHealthyStatus() {
        UUID projectId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();
        ServiceEntity persistedHealthy = new ServiceEntity(
                serviceId, projectId, "orders-service", "default",
                "orders-service", "Deployment", "HEALTHY");
        when(serviceRepository.findByProjectId(projectId)).thenReturn(List.of(persistedHealthy));
        when(clusterRuntime.getHealthSnapshot(serviceId.toString()))
                .thenReturn(ServiceHealthSnapshot.unknown("KUBERNETES", "cluster unavailable"));

        ProjectServiceDto.ServiceSummaryDto result = controller().listServices(projectId.toString())
                .getBody().getServices().getFirst();

        assertEquals("UNKNOWN", result.getStatus());
        assertEquals("KUBERNETES", result.getSource());
        assertEquals("cluster unavailable", result.getReason());
        assertNull(result.getObservedAt());
        assertNull(result.getCpuPercent());
        assertNull(result.getMemoryUsageMb());
        assertNull(result.getDesiredReplicas());
        verify(clusterRuntime, never()).getWorkload(serviceId.toString());
    }

    @Test
    void serviceListPreservesSimulatorSourceAndMeasuredValues() {
        UUID projectId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();
        ServiceEntity service = new ServiceEntity(serviceId, projectId,
                "orders-service", "default", "orders-service", "Deployment", "UNKNOWN");
        Instant observedAt = Instant.parse("2026-11-26T10:00:00Z");
        when(serviceRepository.findByProjectId(projectId)).thenReturn(List.of(service));
        when(clusterRuntime.getHealthSnapshot(serviceId.toString())).thenReturn(
                new ServiceHealthSnapshot("HEALTHY", "SIMULATOR", observedAt, false,
                        2, 2, 0, 14, 210, 512, "simulated runtime state"));

        ProjectServiceDto.ServiceSummaryDto result = controller().listServices(projectId.toString())
                .getBody().getServices().getFirst();

        assertEquals("SIMULATOR", result.getSource());
        assertEquals("HEALTHY", result.getStatus());
        assertEquals("2026-11-26T10:00:00Z", result.getObservedAt());
        assertEquals(14, result.getCpuPercent());
        assertEquals(210, result.getMemoryUsageMb());
    }

    @Test
    void serviceRegistrationRejectsNamespaceNotAllowedByTarget() {
        UUID projectId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        ClusterTargetEntity target = mockTarget(projectId);
        when(clusterTargetRepository.findById(targetId)).thenReturn(java.util.Optional.of(target));

        ProjectServiceDto.RegisterServiceRequest request =
                new ProjectServiceDto.RegisterServiceRequest("orders", targetId.toString(), "not-allowed", "orders-service", "Deployment", Map.of("app", "orders"), "image:v1", 1);

        ApiException exception = assertThrows(ApiException.class,
                () -> controller().registerService(projectId.toString(), request));

        assertEquals("INVALID_PARAMETERS", exception.getCode());
        verify(serviceRepository, never()).save(any());
        verify(deploymentRepository, never()).save(any());
        verify(clusterRuntime, never()).registerWorkload(anyString(), anyString(),
                anyString(), anyString(), anyString(), anyInt());
    }

    @Test
    void serviceRegistrationAcceptsNamespaceAllowedByTarget() throws com.fasterxml.jackson.core.JsonProcessingException {
        UUID projectId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        ClusterTargetEntity target = mockTarget(projectId);
        when(clusterTargetRepository.findById(targetId)).thenReturn(java.util.Optional.of(target));
        when(objectMapper.writeValueAsString(Map.of("app", "orders"))).thenReturn("{\"app\":\"orders\"}");

        // Capture the saved service to mock findById in getService
        var savedService = new java.util.concurrent.atomic.AtomicReference<ServiceEntity>();
        when(serviceRepository.save(any(ServiceEntity.class))).thenAnswer(inv -> {
            ServiceEntity s = inv.getArgument(0);
            savedService.set(s);
            return s;
        });
        when(serviceRepository.findById(any(UUID.class))).thenAnswer(inv -> java.util.Optional.ofNullable(savedService.get()));

        // Mock health snapshot to avoid NPE in getService
        when(clusterRuntime.getHealthSnapshot(anyString())).thenReturn(ServiceHealthSnapshot.unknown("KUBERNETES", "test"));

        ProjectServiceDto.RegisterServiceRequest request =
                new ProjectServiceDto.RegisterServiceRequest("orders", targetId.toString(), "default", "orders-service", "Deployment", Map.of("app", "orders"), "image:v1", 1);

        // Should not throw
        controller().registerService(projectId.toString(), request);

        verify(serviceRepository, times(1)).save(any());
        verify(deploymentRepository, times(1)).save(any());
        verify(clusterRuntime, times(1)).registerWorkload(anyString(), anyString(),
                anyString(), anyString(), anyString(), anyInt());
    }
}
