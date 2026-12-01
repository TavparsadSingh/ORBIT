package com.orbit.backend.controller;

import com.orbit.backend.dto.ApiException;
import com.orbit.backend.model.ClusterTargetEntity;
import com.orbit.backend.repository.ClusterTargetRepository;
import com.orbit.backend.repository.ProjectRepository;
import com.orbit.backend.service.KubeconfigResolver;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1")
public class ClusterTargetController {

    private final ClusterTargetRepository targetRepository;
    private final ProjectRepository projectRepository;
    private final KubeconfigResolver kubeconfigResolver;

    public ClusterTargetController(ClusterTargetRepository targetRepository,
                                   ProjectRepository projectRepository,
                                   KubeconfigResolver kubeconfigResolver) {
        this.targetRepository = targetRepository;
        this.projectRepository = projectRepository;
        this.kubeconfigResolver = kubeconfigResolver;
    }

    @GetMapping("/projects/{projectId}/cluster-targets")
    public ResponseEntity<List<ClusterTargetDto>> listTargets(@PathVariable String projectId) {
        UUID pId = parseUuid(projectId);
        projectRepository.findById(pId).orElseThrow(() ->
                new ApiException("NOT_FOUND", "Project not found", HttpStatus.NOT_FOUND));

        List<ClusterTargetEntity> targets = targetRepository.findByProjectId(pId);
        return ResponseEntity.ok(targets.stream().map(this::toDto).collect(Collectors.toList()));
    }

    @PostMapping("/projects/{projectId}/cluster-targets")
    public ResponseEntity<ClusterTargetDto> createTarget(@PathVariable String projectId,
                                                          @RequestBody CreateTargetRequest req) {
        UUID pId = parseUuid(projectId);
        projectRepository.findById(pId).orElseThrow(() ->
                new ApiException("NOT_FOUND", "Project not found", HttpStatus.NOT_FOUND));

        // Validate required fields
        if (req.name() == null || req.name().trim().isEmpty()) {
            throw new ApiException("INVALID_PARAMETERS", "Target name is required", HttpStatus.BAD_REQUEST);
        }
        if (req.contextName() == null || req.contextName().trim().isEmpty()) {
            throw new ApiException("INVALID_PARAMETERS", "Context name is required", HttpStatus.BAD_REQUEST);
        }
        if (req.credentialRef() == null || req.credentialRef().trim().isEmpty()) {
            throw new ApiException("INVALID_PARAMETERS", "Credential reference is required", HttpStatus.BAD_REQUEST);
        }
        if (req.allowedNamespaces() == null || req.allowedNamespaces().isEmpty()) {
            throw new ApiException("INVALID_PARAMETERS", "At least one allowed namespace is required", HttpStatus.BAD_REQUEST);
        }

        // Check name uniqueness
        if (targetRepository.findByProjectIdAndName(pId, req.name().trim()).isPresent()) {
            throw new ApiException("CONFLICT", "Target with this name already exists", HttpStatus.CONFLICT);
        }

        // Validate kubeconfig and context
        File kubeconfigFile = kubeconfigResolver.resolve(req.credentialRef().trim());
        kubeconfigResolver.validateContext(kubeconfigFile, req.contextName().trim());
        kubeconfigResolver.validateExecPlugins(kubeconfigFile);

        // Validate namespaces are valid Kubernetes DNS labels
        for (String ns : req.allowedNamespaces()) {
            if (!isValidNamespace(ns)) {
                throw new ApiException("INVALID_NAMESPACE",
                        "Namespace '" + ns + "' is not a valid Kubernetes DNS label", HttpStatus.BAD_REQUEST);
            }
        }

        // Create target
        UUID targetId = UUID.randomUUID();
        String allowedNamespacesJson = toJsonArray(req.allowedNamespaces());
        ClusterTargetEntity target = new ClusterTargetEntity(
                targetId, pId, req.name().trim(), req.contextName().trim(),
                req.credentialRef().trim(), allowedNamespacesJson, req.enabled() != null && req.enabled()
        );
        targetRepository.save(target);

        return ResponseEntity.ok(toDto(target));
    }

    @PutMapping("/projects/{projectId}/cluster-targets/{targetId}")
    public ResponseEntity<ClusterTargetDto> updateTarget(@PathVariable String projectId,
                                                          @PathVariable String targetId,
                                                          @RequestBody UpdateTargetRequest req) {
        UUID pId = parseUuid(projectId);
        UUID tId = parseUuid(targetId);

        ClusterTargetEntity target = targetRepository.findById(tId)
                .orElseThrow(() -> new ApiException("NOT_FOUND", "Cluster target not found", HttpStatus.NOT_FOUND));

        if (!target.getProjectId().equals(pId)) {
            throw new ApiException("FORBIDDEN", "Target does not belong to this project", HttpStatus.FORBIDDEN);
        }

        // Validate fields if provided
        if (req.name() != null && !req.name().trim().isEmpty()) {
            String newName = req.name().trim();
            if (!newName.equals(target.getName()) &&
                    targetRepository.findByProjectIdAndName(pId, newName).isPresent()) {
                throw new ApiException("CONFLICT", "Target with this name already exists", HttpStatus.CONFLICT);
            }
            target.setName(newName);
        }

        if (req.contextName() != null && !req.contextName().trim().isEmpty()) {
            // Re-validate context with existing or new credential ref
            String credentialRef = req.credentialRef() != null ? req.credentialRef().trim() : target.getCredentialRef();
            File kubeconfigFile = kubeconfigResolver.resolve(credentialRef);
            kubeconfigResolver.validateContext(kubeconfigFile, req.contextName().trim());
            target.setContextName(req.contextName().trim());
        }

        if (req.credentialRef() != null && !req.credentialRef().trim().isEmpty()) {
            // Re-validate with new credential ref
            File kubeconfigFile = kubeconfigResolver.resolve(req.credentialRef().trim());
            kubeconfigResolver.validateContext(kubeconfigFile, target.getContextName());
            kubeconfigResolver.validateExecPlugins(kubeconfigFile);
            target.setCredentialRef(req.credentialRef().trim());
        }

        if (req.allowedNamespaces() != null) {
            if (req.allowedNamespaces().isEmpty()) {
                throw new ApiException("INVALID_PARAMETERS", "At least one allowed namespace is required", HttpStatus.BAD_REQUEST);
            }
            for (String ns : req.allowedNamespaces()) {
                if (!isValidNamespace(ns)) {
                    throw new ApiException("INVALID_NAMESPACE",
                            "Namespace '" + ns + "' is not a valid Kubernetes DNS label", HttpStatus.BAD_REQUEST);
                }
            }
            target.setAllowedNamespacesJson(toJsonArray(req.allowedNamespaces()));
        }

        if (req.enabled() != null) {
            target.setEnabled(req.enabled());
        }

        target.setUpdatedAt(java.time.LocalDateTime.now());
        targetRepository.save(target);

        return ResponseEntity.ok(toDto(target));
    }

    private ClusterTargetDto toDto(ClusterTargetEntity target) {
        return new ClusterTargetDto(
                target.getId().toString(),
                target.getName(),
                target.getContextName(),
                target.getCredentialRef(),
                parseJsonArray(target.getAllowedNamespacesJson()),
                target.isEnabled(),
                target.getCreatedAt().toString(),
                target.getUpdatedAt().toString()
        );
    }

    private boolean isValidNamespace(String ns) {
        // Kubernetes DNS label: lowercase alphanumeric and '-', 1-63 chars, start/end with alphanumeric
        return ns != null && ns.matches("^[a-z0-9]([-a-z0-9]*[a-z0-9])?$") && ns.length() <= 63;
    }

    private String toJsonArray(List<String> namespaces) {
        return "[" + namespaces.stream().map(ns -> "\"" + ns + "\"").collect(Collectors.joining(",")) + "]";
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

    private UUID parseUuid(String str) {
        try {
            return UUID.fromString(str);
        } catch (IllegalArgumentException e) {
            throw new ApiException("INVALID_ID", "Invalid UUID: " + str, HttpStatus.BAD_REQUEST);
        }
    }

    // Request/Response DTOs
    public record CreateTargetRequest(
            String name,
            String contextName,
            String credentialRef,
            List<String> allowedNamespaces,
            Boolean enabled
    ) {}

    public record UpdateTargetRequest(
            String name,
            String contextName,
            String credentialRef,
            List<String> allowedNamespaces,
            Boolean enabled
    ) {}

    public record ClusterTargetDto(
            String id,
            String name,
            String contextName,
            String credentialRef,
            List<String> allowedNamespaces,
            boolean enabled,
            String createdAt,
            String updatedAt
    ) {}
}