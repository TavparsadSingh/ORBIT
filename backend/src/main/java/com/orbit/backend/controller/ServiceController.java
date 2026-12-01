package com.orbit.backend.controller;

import com.orbit.backend.dto.ApiException;
import com.orbit.backend.dto.ProjectServiceDto;
import com.orbit.backend.model.*;
import com.orbit.backend.repository.*;
import com.orbit.backend.service.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@RestController
@RequestMapping("/api/v1")
public class ServiceController {

    private final ServiceRepository serviceRepository;
    private final IncidentRepository incidentRepository;
    private final AuditLogRepository auditLogRepository;
    private final ClusterTargetRepository targetRepository;
    private final ClusterRuntime clusterRuntime;
    private final ClusterTargetService targetService;
    private final ProjectAuthorizationService authorization;

    public ServiceController(
            ServiceRepository serviceRepository,
            IncidentRepository incidentRepository,
            AuditLogRepository auditLogRepository,
            ClusterTargetRepository targetRepository,
            ClusterRuntime clusterRuntime,
            ClusterTargetService targetService,
            ProjectAuthorizationService authorization) {
        this.serviceRepository = serviceRepository;
        this.incidentRepository = incidentRepository;
        this.auditLogRepository = auditLogRepository;
        this.targetRepository = targetRepository;
        this.clusterRuntime = clusterRuntime;
        this.targetService = targetService;
        this.authorization = authorization;
    }

    @GetMapping("/projects/{projectId}/services")
    public ResponseEntity<ProjectServiceDto.ServiceListResponse> listServices(@PathVariable String projectId) {
        UUID pId = parseUuid(projectId);
        authorization.requireRead(pId, ProjectAuthorizationService.currentUser());
        List<ProjectServiceDto.ServiceSummaryDto> dtos = serviceRepository.findByProjectId(pId).stream()
                .map(this::toSummary)
                .toList();
        return ResponseEntity.ok(new ProjectServiceDto.ServiceListResponse(new ArrayList<>(dtos)));
    }

    @GetMapping("/services/{serviceId}")
    public ResponseEntity<ProjectServiceDto.ServiceDetailsDto> getService(@PathVariable String serviceId) {
        ServiceEntity service = findService(serviceId);
        authorization.requireRead(service.getProjectId(), ProjectAuthorizationService.currentUser());
        return ResponseEntity.ok(toDetails(service));
    }

    @PostMapping("/projects/{projectId}/services")
    public ResponseEntity<ProjectServiceDto.ServiceDetailsDto> registerService(
            @PathVariable String projectId,
            @RequestBody(required = false) ProjectServiceDto.RegisterServiceRequest request) {
        UUID pId = parseUuid(projectId);
        authorization.requireOperational(pId, ProjectAuthorizationService.currentUser());
        if (request == null) throw invalid("Request body is required.");

        String displayName = requireDisplayName(request.getName());
        if (serviceRepository.findByProjectIdAndName(pId, displayName).isPresent()) {
            throw new ApiException("SERVICE_NAME_CONFLICT",
                    "A service with this display name already exists in the project.", HttpStatus.CONFLICT);
        }

        UUID targetId = parseUuid(request.getTargetId());
        ClusterTargetEntity target = targetRepository.findByIdAndProjectId(targetId, pId)
                .orElseThrow(() -> new ApiException("TARGET_NOT_FOUND",
                        "Cluster target not found in this project.", HttpStatus.NOT_FOUND));
        if (!target.isEnabled()) {
            throw new ApiException("TARGET_DISABLED",
                    "Cluster target is disabled; enable and validate it before registering workloads.",
                    HttpStatus.FORBIDDEN);
        }

        List<String> allowedNamespaces = targetService.parseNamespaces(target.getAllowedNamespacesJson());
        String namespace = ClusterTargetService.requireNamespace(request.getNamespace());
        ClusterTargetService.requireNamespaceAllowed(allowedNamespaces, namespace);
        String workloadName = ClusterTargetService.requireWorkloadName(request.getWorkloadName());
        String workloadKind = ClusterTargetService.requireWorkloadKind(request.getWorkloadKind());
        Map<String, String> selector = ClusterTargetService.validateSelector(request.getSelector());

        ClusterRuntime.WorkloadRegistration registration = new ClusterRuntime.WorkloadRegistration(
                UUID.randomUUID().toString(), displayName, target.getId().toString(),
                target.getContextName(), target.getCredentialRef(), Set.copyOf(allowedNamespaces),
                namespace, workloadKind, workloadName, selector, null, 0);

        try {
            clusterRuntime.validateWorkload(registration);
        } catch (ApiException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new ApiException("KUBERNETES_UNAVAILABLE",
                    "The target could not verify the Deployment; nothing was saved.", HttpStatus.SERVICE_UNAVAILABLE);
        }

        ServiceEntity service = new ServiceEntity(
                UUID.fromString(registration.serviceId()), pId, target.getId(), displayName, namespace,
                workloadName, workloadKind, targetService.serializeSelector(selector), "UNKNOWN");
        serviceRepository.save(service);
        clusterRuntime.registerWorkload(new ClusterRuntime.WorkloadRegistration(
                service.getId().toString(), service.getName(), target.getId().toString(),
                target.getContextName(), target.getCredentialRef(), Set.copyOf(allowedNamespaces),
                namespace, workloadKind, workloadName, selector, null, 0));
        return ResponseEntity.ok(toDetails(service));
    }

    @PostMapping("/services/{serviceId}/inject-fault")
    public ResponseEntity<Map<String, Object>> injectFault(
            @PathVariable String serviceId,
            @RequestBody ProjectServiceDto.InjectFaultRequest req) {
        ServiceEntity service = findService(serviceId);
        authorization.requireOperational(service.getProjectId(), ProjectAuthorizationService.currentUser());
        throw new ApiException("LIVE_FAULT_INJECTION_DISABLED",
                "Live fault injection is disabled. Cause failures in a disposable cluster workload, then investigate its observed Kubernetes state.",
                HttpStatus.NOT_IMPLEMENTED);
    }

    private ProjectServiceDto.ServiceSummaryDto toSummary(ServiceEntity service) {
        ServiceHealthSnapshot snapshot = clusterRuntime.getHealthSnapshot(service.getId().toString());
        ProjectServiceDto.ServiceSummaryDto dto = new ProjectServiceDto.ServiceSummaryDto(
                service.getId().toString(), service.getName(), service.getNamespace(), snapshot.status());
        dto.setTargetId(service.getClusterTargetId() == null ? null : service.getClusterTargetId().toString());
        dto.setSource(snapshot.source());
        dto.setObservedAt(snapshot.observedAt() == null ? null : DateTimeFormatter.ISO_INSTANT.format(snapshot.observedAt()));
        dto.setStale(snapshot.stale());
        dto.setReason(snapshot.reason());
        dto.setCpuPercent(snapshot.cpuPercent());
        dto.setMemoryUsageMb(snapshot.memoryUsageMb());
        dto.setMemoryLimitMb(snapshot.memoryLimitMb());
        dto.setRestartCount(snapshot.restartCount());
        dto.setReadyReplicas(snapshot.readyReplicas());
        dto.setDesiredReplicas(snapshot.desiredReplicas());
        return dto;
    }

    private ProjectServiceDto.ServiceDetailsDto toDetails(ServiceEntity service) {
        ServiceHealthSnapshot snapshot = clusterRuntime.getHealthSnapshot(service.getId().toString());
        ClusterRuntimeService.ClusterWorkload workload = clusterRuntime.getWorkload(service.getId().toString());
        String observedAt = snapshot.observedAt() == null ? null
                : DateTimeFormatter.ISO_INSTANT.format(snapshot.observedAt());

        ProjectServiceDto.DeploymentInfoDto deployment = null;
        if (workload != null) {
            int revision = workload.getDeploymentRevision();
            deployment = new ProjectServiceDto.DeploymentInfoDto(
                    service.getWorkloadName(), workload.getImage(), revision,
                    revision > 1 ? revision - 1 : null,
                    workload.getDesiredReplicas(), workload.getReadyReplicas(),
                    observedAt == null ? DateTimeFormatter.ISO_INSTANT.format(Instant.now()) : observedAt);
        }
        ProjectServiceDto.ServiceHealthDto health = null;
        if (snapshot.observedAt() != null) {
            health = new ProjectServiceDto.ServiceHealthDto(
                    snapshot.readyReplicas() == null ? 0 : snapshot.readyReplicas(),
                    snapshot.restartCount() == null ? 0 : snapshot.restartCount(),
                    observedAt);
        }

        ProjectServiceDto.ServiceDetailsDto dto = new ProjectServiceDto.ServiceDetailsDto(
                service.getId().toString(), service.getName(), service.getNamespace(), snapshot.status(),
                service.getProjectId().toString(),
                service.getWorkloadKind() + " / " + service.getWorkloadName(),
                deployment, health);
        dto.setTargetId(service.getClusterTargetId() == null ? null : service.getClusterTargetId().toString());
        dto.setSource(snapshot.source());
        dto.setObservedAt(observedAt);
        dto.setStale(snapshot.stale());
        dto.setReason(snapshot.reason());
        dto.setCpuPercent(snapshot.cpuPercent());
        dto.setMemoryUsageMb(snapshot.memoryUsageMb());
        dto.setMemoryLimitMb(snapshot.memoryLimitMb());
        dto.setRestartCount(snapshot.restartCount());
        dto.setReadyReplicas(snapshot.readyReplicas());
        dto.setDesiredReplicas(snapshot.desiredReplicas());
        return dto;
    }

    private ServiceEntity findService(String identifier) {
        UUID id = parseUuid(identifier);
        return serviceRepository.findById(id)
                .orElseThrow(() -> new ApiException("NOT_FOUND", "Service not found.", HttpStatus.NOT_FOUND));
    }

    private String requireDisplayName(String name) {
        if (name == null) throw invalid("Service display name is required.");
        String value = name.trim();
        if (value.isEmpty() || value.length() > 120) throw invalid("Service display name is invalid.");
        return value;
    }

    private UUID parseUuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (RuntimeException e) {
            throw new ApiException("INVALID_REQUEST", "Identifier must be a UUID.", HttpStatus.BAD_REQUEST);
        }
    }

    private ApiException invalid(String message) {
        return new ApiException("INVALID_PARAMETERS", message, HttpStatus.BAD_REQUEST);
    }
}
