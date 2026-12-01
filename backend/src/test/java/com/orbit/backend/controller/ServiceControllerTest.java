package com.orbit.backend.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orbit.backend.dto.ApiException;
import com.orbit.backend.dto.ProjectServiceDto;
import com.orbit.backend.model.ClusterTargetEntity;
import com.orbit.backend.model.ServiceEntity;
import com.orbit.backend.repository.AuditLogRepository;
import com.orbit.backend.repository.ClusterTargetRepository;
import com.orbit.backend.repository.IncidentRepository;
import com.orbit.backend.repository.ServiceRepository;
import com.orbit.backend.service.ClusterRuntime;
import com.orbit.backend.service.ClusterTargetService;
import com.orbit.backend.service.KubeconfigResolver;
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

class ServiceControllerTest {

    private final ServiceRepository serviceRepository = mock(ServiceRepository.class);
    private final IncidentRepository incidentRepository = mock(IncidentRepository.class);
    private final AuditLogRepository auditLogRepository = mock(AuditLogRepository.class);
    private final ClusterTargetRepository targetRepository = mock(ClusterTargetRepository.class);
    private final ClusterRuntime clusterRuntime = mock(ClusterRuntime.class);
    private final ProjectAuthorizationService authorization = mock(ProjectAuthorizationService.class);
    private final ClusterTargetService targetService = new ClusterTargetService(
            targetRepository, mock(KubeconfigResolver.class), new ObjectMapper());
    private final ServiceController controller = new ServiceController(
            serviceRepository, incidentRepository, auditLogRepository, targetRepository,
            clusterRuntime, targetService, authorization);

    @Test
    void emptyProjectReturnsEmptyArrayAndNoRuntimeCalls() {
        UUID projectId = UUID.randomUUID();
        when(serviceRepository.findByProjectId(projectId)).thenReturn(List.of());

        var response = controller.listServices(projectId.toString());

        assertTrue(response.getBody().getServices().isEmpty());
        verify(serviceRepository, never()).findAll();
        verifyNoInteractions(clusterRuntime);
    }

    @Test
    void listUsesLiveSnapshotSourceAndNeverPersistedHealthyStatus() {
        UUID projectId = UUID.randomUUID();
        ServiceEntity service = service(projectId, "orders");
        when(serviceRepository.findByProjectId(projectId)).thenReturn(List.of(service));
        when(clusterRuntime.getHealthSnapshot(service.getId().toString()))
                .thenReturn(ServiceHealthSnapshot.unknown("KUBERNETES", "cluster unavailable"));

        var dto = controller.listServices(projectId.toString()).getBody().getServices().getFirst();

        assertEquals("UNKNOWN", dto.getStatus());
        assertEquals("KUBERNETES", dto.getSource());
        assertEquals("cluster unavailable", dto.getReason());
        assertNull(dto.getCpuPercent());
    }

    @Test
    void registrationPersistsOnlyAfterLiveDeploymentAndSelectorValidation() {
        UUID projectId = UUID.randomUUID();
        ClusterTargetEntity target = target(projectId);
        when(targetRepository.findByIdAndProjectId(target.getId(), projectId)).thenReturn(Optional.of(target));
        when(serviceRepository.findByProjectIdAndName(projectId, "Display Orders")).thenReturn(Optional.empty());
        when(serviceRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(clusterRuntime.getHealthSnapshot(anyString()))
                .thenReturn(ServiceHealthSnapshot.unknown("KUBERNETES", "not yet observed"));

        var response = controller.registerService(projectId.toString(), new ProjectServiceDto.RegisterServiceRequest(
                "Display Orders", target.getId().toString(), "orbit-demo", "orders-service",
                "Deployment", Map.of("app", "orders-service")));

        assertEquals(200, response.getStatusCode().value());
        assertEquals("UNKNOWN", response.getBody().getStatus());
        assertEquals(target.getId().toString(), response.getBody().getTargetId());
        verify(clusterRuntime).validateWorkload(any());
        verify(clusterRuntime).registerWorkload(any());
        verify(serviceRepository).save(any());
    }

    @Test
    void namespaceOutsideTargetAllowlistIsDeniedWithoutPersistence() {
        UUID projectId = UUID.randomUUID();
        ClusterTargetEntity target = target(projectId);
        when(targetRepository.findByIdAndProjectId(target.getId(), projectId)).thenReturn(Optional.of(target));

        ApiException ex = assertThrows(ApiException.class, () -> controller.registerService(
                projectId.toString(), new ProjectServiceDto.RegisterServiceRequest(
                        "Display", target.getId().toString(), "default", "orders-service",
                        "Deployment", Map.of("app", "orders-service"))));

        assertEquals("TARGET_NAMESPACE_DENIED", ex.getCode());
        assertEquals(403, ex.getStatus().value());
        verify(serviceRepository, never()).save(any());
        verifyNoInteractions(clusterRuntime);
    }

    @Test
    void disabledTargetCannotRegisterWorkloads() {
        UUID projectId = UUID.randomUUID();
        ClusterTargetEntity target = target(projectId);
        target.setEnabled(false);
        when(targetRepository.findByIdAndProjectId(target.getId(), projectId)).thenReturn(Optional.of(target));

        ApiException ex = assertThrows(ApiException.class, () -> controller.registerService(
                projectId.toString(), new ProjectServiceDto.RegisterServiceRequest(
                        "Display", target.getId().toString(), "orbit-demo", "orders-service",
                        "Deployment", Map.of("app", "orders-service"))));

        assertEquals("TARGET_DISABLED", ex.getCode());
        verify(serviceRepository, never()).save(any());
    }

    @Test
    void liveSelectorMismatchRejectsRegistrationWithNoPersistence() {
        UUID projectId = UUID.randomUUID();
        ClusterTargetEntity target = target(projectId);
        when(targetRepository.findByIdAndProjectId(target.getId(), projectId)).thenReturn(Optional.of(target));
        when(serviceRepository.findByProjectIdAndName(projectId, "Display")).thenReturn(Optional.empty());
        doThrow(new ApiException("INVALID_PARAMETERS", "selector mismatch", HttpStatus.BAD_REQUEST))
                .when(clusterRuntime).validateWorkload(any());

        ApiException ex = assertThrows(ApiException.class, () -> controller.registerService(
                projectId.toString(), new ProjectServiceDto.RegisterServiceRequest(
                        "Display", target.getId().toString(), "orbit-demo", "orders-service",
                        "Deployment", Map.of("app", "orders-service"))));

        assertEquals("INVALID_PARAMETERS", ex.getCode());
        verify(serviceRepository, never()).save(any());
        verify(clusterRuntime, never()).registerWorkload(any());
    }

    @Test
    void crossProjectServiceReadIsDeniedBeforeRuntimeAccess() {
        ServiceEntity service = service(UUID.randomUUID(), "orders");
        when(serviceRepository.findById(service.getId())).thenReturn(Optional.of(service));
        doThrow(new ApiException("PROJECT_ACCESS_DENIED", "denied", HttpStatus.FORBIDDEN))
                .when(authorization).requireRead(any(), any());

        ApiException ex = assertThrows(ApiException.class,
                () -> controller.getService(service.getId().toString()));

        assertEquals("PROJECT_ACCESS_DENIED", ex.getCode());
        verifyNoInteractions(clusterRuntime);
    }

    @Test
    void liveFaultInjectionEndpointIsDisabledAndDoesNotCreateShadowIncident() {
        ServiceEntity service = service(UUID.randomUUID(), "orders");
        when(serviceRepository.findById(service.getId())).thenReturn(Optional.of(service));

        ApiException ex = assertThrows(ApiException.class, () -> controller.injectFault(
                service.getId().toString(), new ProjectServiceDto.InjectFaultRequest("CRASH_LOOP_BACKOFF")));

        assertEquals("LIVE_FAULT_INJECTION_DISABLED", ex.getCode());
        assertEquals(501, ex.getStatus().value());
        verify(clusterRuntime, never()).injectFault(anyString(), anyString());
        verify(incidentRepository, never()).save(any());
        verify(serviceRepository, never()).save(any());
    }

    private ServiceEntity service(UUID projectId, String name) {
        return new ServiceEntity(UUID.randomUUID(), projectId, UUID.randomUUID(), name, "orbit-demo",
                name + "-deployment", "Deployment", "{\"app\":\"" + name + "-deployment\"}", "UNKNOWN");
    }

    private ClusterTargetEntity target(UUID projectId) {
        return new ClusterTargetEntity(UUID.randomUUID(), projectId, "local-kind",
                "kind-orbit-cluster", "local-kind", "[\"orbit-demo\"]", true);
    }
}
