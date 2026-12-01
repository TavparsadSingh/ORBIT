package com.orbit.backend.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orbit.backend.dto.ApiException;
import com.orbit.backend.dto.ProjectServiceDto;
import com.orbit.backend.model.*;
import com.orbit.backend.repository.*;
import com.orbit.backend.service.ClusterRuntime;
import com.orbit.backend.service.ClusterRuntimeService;
import com.orbit.backend.service.ServiceHealthSnapshot;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1")
public class ServiceController {

    private final ServiceRepository serviceRepository;
    private final DeploymentRepository deploymentRepository;
    private final IncidentRepository incidentRepository;
    private final AuditLogRepository auditLogRepository;
    private final ClusterTargetRepository clusterTargetRepository;
    private final ClusterRuntime clusterRuntime;
    private final ObjectMapper objectMapper;

    public ServiceController(
            ServiceRepository serviceRepository,
            DeploymentRepository deploymentRepository,
            IncidentRepository incidentRepository,
            AuditLogRepository auditLogRepository,
            ClusterTargetRepository clusterTargetRepository,
            ClusterRuntime clusterRuntime,
            ObjectMapper objectMapper) {
        this.serviceRepository = serviceRepository;
        this.deploymentRepository = deploymentRepository;
        this.incidentRepository = incidentRepository;
        this.auditLogRepository = auditLogRepository;
        this.clusterTargetRepository = clusterTargetRepository;
        this.clusterRuntime = clusterRuntime;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/projects/{projectId}/services")
    public ResponseEntity<ProjectServiceDto.ServiceListResponse> listServices(@PathVariable String projectId) {
        UUID pId = parseUuid(projectId);
        List<ServiceEntity> services = serviceRepository.findByProjectId(pId);
        // No fallback to all services - return only project services

        List<ProjectServiceDto.ServiceSummaryDto> dtos = services.stream()
                .map(s -> new ProjectServiceDto.ServiceSummaryDto(
                        s.getId().toString(), s.getName(), s.getNamespace(),
                        clusterRuntime.getHealthSnapshot(s.getId().toString())))
                .collect(Collectors.toList());

        return ResponseEntity.ok(new ProjectServiceDto.ServiceListResponse(dtos));
    }

    @GetMapping("/services/{serviceId}")
    public ResponseEntity<ProjectServiceDto.ServiceDetailsDto> getService(@PathVariable String serviceId) {
        UUID sId = parseUuid(serviceId);
        ServiceEntity s = serviceRepository.findById(sId)
                .orElseThrow(() -> new ApiException("NOT_FOUND", "Service not found.", HttpStatus.NOT_FOUND));

        ClusterRuntimeService.ClusterWorkload w = clusterRuntime.getWorkload(s.getId().toString());
        ServiceHealthSnapshot health = clusterRuntime.getHealthSnapshot(s.getId().toString());
        DeploymentEntity deployment = deploymentRepository
                .findTopByServiceIdOrderByRevisionDesc(s.getId()).orElse(null);
        String image = deployment != null ? deployment.getImage() : (w == null ? null : w.getImage());
        int revision = deployment != null ? deployment.getRevision() : (w == null ? 0 : w.getDeploymentRevision());
        Integer previousRevision = deployment != null ? deployment.getPreviousRevision() : null;
        String observedAt = health.observedAt() == null ? null : health.observedAt().toString();

        ProjectServiceDto.DeploymentInfoDto deploymentDto = new ProjectServiceDto.DeploymentInfoDto(
                s.getWorkloadName(),
                image,
                revision,
                previousRevision,
                health.desiredReplicas(),
                health.readyReplicas(),
                observedAt
        );

        ProjectServiceDto.ServiceHealthDto healthDto = new ProjectServiceDto.ServiceHealthDto(
                health.readyReplicas(),
                health.restartCount(),
                observedAt
        );

        ProjectServiceDto.ServiceDetailsDto dto = new ProjectServiceDto.ServiceDetailsDto(
                s.getId().toString(),
                s.getName(),
                s.getNamespace(),
                health.status(),
                s.getProjectId().toString(),
                s.getWorkloadKind() + " / " + s.getWorkloadName(),
                deploymentDto,
                healthDto
        );
        dto.setCpuPercent(health.cpuPercent());
        dto.setMemoryUsageMb(health.memoryUsageMb());
        dto.setMemoryLimitMb(health.memoryLimitMb());
        dto.setRestartCount(health.restartCount());
        dto.setReadyReplicas(health.readyReplicas());
        dto.setDesiredReplicas(health.desiredReplicas());
        dto.setSource(health.source());
        dto.setObservedAt(observedAt);
        dto.setStale(health.stale());
        dto.setReason(health.reason());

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

        // Validate targetId
        if (req.getTargetId() == null || req.getTargetId().trim().isEmpty()) {
            throw new ApiException("INVALID_PARAMETERS", "Target ID is required for service registration.", HttpStatus.BAD_REQUEST);
        }
        UUID targetId = parseUuid(req.getTargetId().trim());

        ClusterTargetEntity target = clusterTargetRepository.findById(targetId)
                .orElseThrow(() -> new ApiException("NOT_FOUND", "Cluster target not found.", HttpStatus.NOT_FOUND));

        if (!target.getProjectId().equals(pId)) {
            throw new ApiException("FORBIDDEN", "Target does not belong to this project.", HttpStatus.FORBIDDEN);
        }

        if (!target.isEnabled()) {
            throw new ApiException("TARGET_DISABLED", "Cluster target is not enabled.", HttpStatus.FORBIDDEN);
        }

        String name = req.getName().trim().toLowerCase().replaceAll("[^a-z0-9-]", "-");

        // Use namespace from request or target's allowed namespaces
        String namespace = (req.getNamespace() != null && !req.getNamespace().trim().isEmpty())
                ? req.getNamespace().trim() : target.getAllowedNamespacesJson().replace("[", "").replace("]", "").replace("\"", "").split(",")[0].trim();

        // Validate namespace is in target's allowed namespaces
        List<String> allowedNamespaces = parseJsonArray(target.getAllowedNamespacesJson());
        if (!allowedNamespaces.contains(namespace)) {
            throw new ApiException("INVALID_PARAMETERS", "Namespace '" + namespace + "' is not allowed for this target.", HttpStatus.BAD_REQUEST);
        }

        String workloadName = (req.getWorkloadName() != null && !req.getWorkloadName().trim().isEmpty())
                ? req.getWorkloadName().trim() : name;

        String workloadKind = (req.getWorkloadKind() != null && !req.getWorkloadKind().trim().isEmpty())
                ? req.getWorkloadKind().trim() : "Deployment";

        if (!"Deployment".equalsIgnoreCase(workloadKind)) {
            throw new ApiException("INVALID_PARAMETERS", "Only Deployment workload kind is supported.", HttpStatus.BAD_REQUEST);
        }

        // Validate selector
        Map<String, String> selector = req.getSelector();
        if (selector == null || selector.isEmpty()) {
            throw new ApiException("INVALID_PARAMETERS", "Selector (matchLabels) is required.", HttpStatus.BAD_REQUEST);
        }
        if (selector.size() > 32) {
            throw new ApiException("INVALID_PARAMETERS", "Selector cannot have more than 32 label pairs.", HttpStatus.BAD_REQUEST);
        }
        for (Map.Entry<String, String> entry : selector.entrySet()) {
            if (!isValidLabelKey(entry.getKey()) || !isValidLabelValue(entry.getValue())) {
                throw new ApiException("INVALID_PARAMETERS", "Invalid label key or value in selector.", HttpStatus.BAD_REQUEST);
            }
        }
        String selectorJson;
        try {
            selectorJson = objectMapper.writeValueAsString(selector);
        } catch (Exception e) {
            throw new ApiException("INVALID_PARAMETERS", "Selector serialization failed.", HttpStatus.BAD_REQUEST);
        }

        String image = (req.getImage() != null && !req.getImage().trim().isEmpty()) ? req.getImage().trim() : "registry.orbit.internal/" + name + ":v1.0";
        int replicas = Math.max(1, req.getReplicas());

        UUID sId = UUID.randomUUID();
        ServiceEntity s = new ServiceEntity(sId, pId, name, namespace, workloadName, workloadKind, "UNKNOWN");
        s.setClusterTargetId(targetId);
        s.setSelectorJson(selectorJson);
        serviceRepository.save(s);

        DeploymentEntity d = new DeploymentEntity(UUID.randomUUID(), sId, 1, null, image, replicas, replicas);
        deploymentRepository.save(d);

        clusterRuntime.registerWorkload(sId.toString(), name, workloadName, namespace, image, replicas);

        return getService(sId.toString());
    }

    private boolean isValidLabelKey(String key) {
        // Kubernetes label key: optional prefix/name, max 253 chars total, prefix DNS subdomain
        if (key == null || key.isEmpty() || key.length() > 253) return false;
        if (key.contains("/")) {
            String[] parts = key.split("/", 2);
            if (!isValidDnsSubdomain(parts[0]) || !isValidLabelName(parts[1])) return false;
        } else {
            if (!isValidLabelName(key)) return false;
        }
        return true;
    }

    private boolean isValidLabelValue(String value) {
        // Kubernetes label value: max 63 chars, alphanumeric, -, _, .
        return value != null && value.length() <= 63 && value.matches("^[-_a-zA-Z0-9.]*$");
    }

    private boolean isValidDnsSubdomain(String subdomain) {
        return subdomain != null && subdomain.length() <= 253 && subdomain.matches("^[a-z0-9]([-a-z0-9]*[a-z0-9])?(\\.[a-z0-9]([-a-z0-9]*[a-z0-9])?)*$");
    }

    private boolean isValidLabelName(String name) {
        return name != null && name.length() <= 63 && name.matches("^[a-zA-Z0-9]([-_a-zA-Z0-9]*[a-zA-Z0-9])?$");
    }

    private List<String> parseJsonArray(String json) {
        if (json == null || json.isBlank() || json.equals("[]")) {
            return List.of();
        }
        String trimmed = json.trim();
        if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
            String inner = trimmed.substring(1, trimmed.length() - 1).trim();
            if (inner.isEmpty()) return List.of();
            return List.of(inner.split("\\s*,\\s*")).stream()
                    .map(s -> s.replace("\"", "").replace("'", "").trim())
                    .filter(s -> !s.isEmpty())
                    .collect(Collectors.toList());
        }
        return List.of();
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
