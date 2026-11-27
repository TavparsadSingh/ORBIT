package com.orbit.backend.controller;

import com.orbit.backend.dto.ApiException;
import com.orbit.backend.model.ClusterTargetEntity;
import com.orbit.backend.model.UserEntity;
import com.orbit.backend.repository.ClusterTargetRepository;
import com.orbit.backend.service.ClusterTargetService;
import com.orbit.backend.service.ProjectAuthorizationService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/cluster-targets")
public class ClusterTargetController {

    private final ClusterTargetRepository targetRepository;
    private final ClusterTargetService targetService;
    private final ProjectAuthorizationService authorization;

    public ClusterTargetController(ClusterTargetRepository targetRepository,
                                   ClusterTargetService targetService,
                                   ProjectAuthorizationService authorization) {
        this.targetRepository = targetRepository;
        this.targetService = targetService;
        this.authorization = authorization;
    }

    @GetMapping
    public ResponseEntity<TargetListResponse> list(@PathVariable String projectId) {
        UUID pId = parseUuid(projectId);
        authorization.requireRead(pId, ProjectAuthorizationService.currentUser());
        List<TargetDto> targets = targetRepository.findByProjectIdOrderByNameAsc(pId).stream()
                .map(this::toDto)
                .toList();
        return ResponseEntity.ok(new TargetListResponse(new ArrayList<>(targets)));
    }

    @PostMapping
    public ResponseEntity<TargetDto> create(@PathVariable String projectId,
                                            @RequestBody(required = false) CreateTargetRequest request) {
        UUID pId = parseUuid(projectId);
        authorization.requireProjectAdmin(pId, ProjectAuthorizationService.currentUser());
        if (request == null) throw invalid("Request body is required.");
        requireUniqueName(pId, request.name(), null);
        ClusterTargetEntity target = targetService.create(pId, request.name(), request.contextName(),
                request.credentialRef(), request.allowedNamespaces());
        return ResponseEntity.status(HttpStatus.CREATED).body(toDto(target));
    }

    @PutMapping("/{targetId}")
    public ResponseEntity<TargetDto> update(@PathVariable String projectId,
                                            @PathVariable String targetId,
                                            @RequestBody(required = false) UpdateTargetRequest request) {
        UUID pId = parseUuid(projectId);
        authorization.requireProjectAdmin(pId, ProjectAuthorizationService.currentUser());
        if (request == null) throw invalid("Request body is required.");
        ClusterTargetEntity target = targetRepository.findByIdAndProjectId(parseUuid(targetId), pId)
                .orElseThrow(() -> new ApiException("NOT_FOUND", "Cluster target not found.", HttpStatus.NOT_FOUND));
        if (request.enabled() == null) throw invalid("enabled is required.");
        requireUniqueName(pId, request.name(), target.getId());
        ClusterTargetEntity updated = targetService.update(target, request.name(), request.contextName(),
                request.credentialRef(), request.allowedNamespaces(), request.enabled());
        return ResponseEntity.ok(toDto(updated));
    }

    private void requireUniqueName(UUID projectId, String name, UUID currentId) {
        if (name == null || name.isBlank()) return;
        String normalized = name.trim();
        boolean duplicate = targetRepository.findByProjectIdOrderByNameAsc(projectId).stream()
                .anyMatch(target -> target.getName().equals(normalized)
                        && (currentId == null || !target.getId().equals(currentId)));
        if (duplicate) {
            throw new ApiException("TARGET_NAME_CONFLICT",
                    "A cluster target with this name already exists in the project.", HttpStatus.CONFLICT);
        }
    }

    private TargetDto toDto(ClusterTargetEntity target) {
        return new TargetDto(
                target.getId().toString(),
                target.getName(),
                target.getContextName(),
                target.getCredentialRef(),
                targetService.parseNamespaces(target.getAllowedNamespacesJson()),
                target.isEnabled());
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

    public record TargetDto(String id, String name, String contextName, String credentialRef,
                            List<String> allowedNamespaces, boolean enabled) { }

    public record TargetListResponse(List<TargetDto> targets) { }

    public record CreateTargetRequest(String name, String contextName, String credentialRef,
                                      List<String> allowedNamespaces) { }

    public record UpdateTargetRequest(String name, String contextName, String credentialRef,
                                      List<String> allowedNamespaces, Boolean enabled) { }
}
