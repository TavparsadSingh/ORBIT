package com.orbit.backend.controller;

import com.orbit.backend.dto.ApiException;
import com.orbit.backend.dto.ProjectServiceDto;
import com.orbit.backend.model.*;
import com.orbit.backend.repository.*;
import com.orbit.backend.service.ClusterRuntime;
import com.orbit.backend.service.ClusterRuntimeService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1")
public class ServiceController {

    private final ServiceRepository serviceRepository;
    private final DeploymentRepository deploymentRepository;
    private final IncidentRepository incidentRepository;
    private final AuditLogRepository auditLogRepository;
    private final ClusterRuntime clusterRuntime;

    public ServiceController(
            ServiceRepository serviceRepository,
            DeploymentRepository deploymentRepository,
            IncidentRepository incidentRepository,
            AuditLogRepository auditLogRepository,
            ClusterRuntime clusterRuntime) {
        this.serviceRepository = serviceRepository;
        this.deploymentRepository = deploymentRepository;
        this.incidentRepository = incidentRepository;
        this.auditLogRepository = auditLogRepository;
        this.clusterRuntime = clusterRuntime;
    }

    @GetMapping("/projects/{projectId}/services")
    public ResponseEntity<ProjectServiceDto.ServiceListResponse> listServices(@PathVariable String projectId) {
        UUID pId = parseUuid(projectId);
        List<ServiceEntity> services = serviceRepository.findByProjectId(pId);
        if (services.isEmpty()) {
            services = serviceRepository.findAll();
        }

        List<ProjectServiceDto.ServiceSummaryDto> dtos = services.stream().map(s -> {
            ClusterRuntimeService.ClusterWorkload w = clusterRuntime.getWorkload(s.getId().toString());
            String status = (w != null) ? w.getStatus() : s.getStatus();
            if (w == null) {
                return new ProjectServiceDto.ServiceSummaryDto(s.getId().toString(), s.getName(), s.getNamespace(), status);
            }
            return new ProjectServiceDto.ServiceSummaryDto(
                    s.getId().toString(),
                    s.getName(),
                    s.getNamespace(),
                    status,
                    w.getCpuPercent(),
                    w.getMemoryUsageMb(),
                    w.getMemoryLimitMb(),
                    w.getRestartCount(),
                    w.getReadyReplicas(),
                    w.getDesiredReplicas()
            );
        }).collect(Collectors.toList());

        return ResponseEntity.ok(new ProjectServiceDto.ServiceListResponse(dtos));
    }

    @GetMapping("/services/{serviceId}")
    public ResponseEntity<ProjectServiceDto.ServiceDetailsDto> getService(@PathVariable String serviceId) {
        UUID sId = parseUuid(serviceId);
        ServiceEntity s = serviceRepository.findById(sId)
                .orElseThrow(() -> new ApiException("NOT_FOUND", "Service not found.", HttpStatus.NOT_FOUND));

        ClusterRuntimeService.ClusterWorkload w = clusterRuntime.getWorkload(s.getId().toString());
        String currentStatus = (w != null) ? w.getStatus() : s.getStatus();
        int replicas = (w != null) ? w.getDesiredReplicas() : 1;
        int readyReplicas = (w != null) ? w.getReadyReplicas() : 1;
        String image = (w != null) ? w.getImage() : "registry.orbit.internal/" + s.getName() + ":v1.0";
        int revision = (w != null) ? w.getDeploymentRevision() : 1;
        int restarts = (w != null) ? w.getRestartCount() : 0;

        ProjectServiceDto.DeploymentInfoDto deploymentDto = new ProjectServiceDto.DeploymentInfoDto(
                s.getWorkloadName(),
                image,
                revision,
                revision > 1 ? revision - 1 : null,
                replicas,
                readyReplicas,
                DateTimeFormatter.ISO_INSTANT.format(Instant.now())
        );

        ProjectServiceDto.ServiceHealthDto healthDto = new ProjectServiceDto.ServiceHealthDto(
                readyReplicas,
                restarts,
                DateTimeFormatter.ISO_INSTANT.format(Instant.now())
        );

        ProjectServiceDto.ServiceDetailsDto dto = new ProjectServiceDto.ServiceDetailsDto(
                s.getId().toString(),
                s.getName(),
                s.getNamespace(),
                currentStatus,
                s.getProjectId().toString(),
                s.getWorkloadKind() + " / " + s.getWorkloadName(),
                deploymentDto,
                healthDto
        );
        if (w != null) {
            dto.setCpuPercent(w.getCpuPercent());
            dto.setMemoryUsageMb(w.getMemoryUsageMb());
            dto.setMemoryLimitMb(w.getMemoryLimitMb());
            dto.setRestartCount(w.getRestartCount());
            dto.setReadyReplicas(w.getReadyReplicas());
            dto.setDesiredReplicas(w.getDesiredReplicas());
        }

        return ResponseEntity.ok(dto);
    }

    @PostMapping("/projects/{projectId}/services")
    public ResponseEntity<ProjectServiceDto.ServiceDetailsDto> registerService(
            @PathVariable String projectId,
            @RequestBody ProjectServiceDto.RegisterServiceRequest req) {
        if (req.getName() == null || req.getName().trim().isEmpty()) {
            throw new ApiException("INVALID_PARAMETERS", "Service name is required.", HttpStatus.BAD_REQUEST);
        }

        UUID pId = parseUuid(projectId);
        UUID sId = UUID.randomUUID();
        String name = req.getName().trim().toLowerCase().replaceAll("[^a-z0-9-]", "-");
        String namespace = (req.getNamespace() != null && !req.getNamespace().trim().isEmpty()) ? req.getNamespace().trim() : "orbit-demo";
        String image = (req.getImage() != null && !req.getImage().trim().isEmpty()) ? req.getImage().trim() : "registry.orbit.internal/" + name + ":v1.0";
        int replicas = Math.max(1, req.getReplicas());

        // Kubernetes object name and app label both use the service name, matching
        // infrastructure/k8s/deployments.yaml.
        ServiceEntity s = new ServiceEntity(sId, pId, name, namespace, name, "Deployment", "HEALTHY");
        serviceRepository.save(s);

        DeploymentEntity d = new DeploymentEntity(UUID.randomUUID(), sId, 1, null, image, replicas, replicas);
        deploymentRepository.save(d);

        clusterRuntime.registerWorkload(sId.toString(), name, name, namespace, image, replicas);

        return getService(sId.toString());
    }

    @PostMapping("/services/{serviceId}/inject-fault")
    public ResponseEntity<Map<String, Object>> injectFault(
            @PathVariable String serviceId,
            @RequestBody ProjectServiceDto.InjectFaultRequest req) {
        UUID sId = parseUuid(serviceId);
        ServiceEntity s = serviceRepository.findById(sId)
                .orElseThrow(() -> new ApiException("NOT_FOUND", "Service not found.", HttpStatus.NOT_FOUND));

        String faultType = (req.getFaultType() != null) ? req.getFaultType().trim().toUpperCase() : "CRASH_LOOP_BACKOFF";
        ClusterRuntimeService.ClusterWorkload w = clusterRuntime.injectFault(s.getId().toString(), faultType);
        if (w == null) {
            throw new ApiException("NOT_FOUND", "Workload not found in cluster runtime.", HttpStatus.NOT_FOUND);
        }

        s.setStatus(w.getStatus());
        s.setUpdatedAt(LocalDateTime.now());
        serviceRepository.save(s);

        // Automatically create open Incident and Audit entry
        String incNum = "INC-" + String.format("%03d", (incidentRepository.count() + 1));
        UUID incId = UUID.randomUUID();
        String desc = "Fault injection (" + faultType + ") triggered on service " + s.getName() + " in namespace " + s.getNamespace();
        IncidentEntity incident = new IncidentEntity(
                incId,
                incNum,
                s.getProjectId(),
                s.getId(),
                "OPERATOR",
                faultType,
                desc,
                "INVESTIGATING"
        );
        incidentRepository.save(incident);

        AuditLogEntity audit = new AuditLogEntity(
                UUID.randomUUID(),
                incId,
                null,
                null,
                "INCIDENT_DETECTED",
                "Incident Detected: " + incNum,
                "Cluster monitoring detected " + faultType + " on pod " + w.getPodName()
        );
        auditLogRepository.save(audit);

        return ResponseEntity.ok(Map.of(
                "incidentId", incId.toString(),
                "incidentNumber", incNum,
                "serviceId", sId.toString(),
                "faultType", faultType,
                "serviceStatus", s.getStatus()
        ));
    }

    private UUID parseUuid(String str) {
        try {
            return UUID.fromString(str);
        } catch (IllegalArgumentException e) {
            throw new ApiException("NOT_FOUND", "Invalid ID: " + str, HttpStatus.NOT_FOUND);
        }
    }
}
