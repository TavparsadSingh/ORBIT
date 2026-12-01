package com.orbit.backend.controller;

import com.orbit.backend.dto.ApiException;
import com.orbit.backend.dto.ProjectServiceDto;
import com.orbit.backend.model.ProjectEntity;
import com.orbit.backend.model.ProjectMembershipEntity;
import com.orbit.backend.model.UserEntity;
import com.orbit.backend.repository.ProjectMembershipRepository;
import com.orbit.backend.repository.ProjectRepository;
import com.orbit.backend.repository.UserRepository;
import com.orbit.backend.service.ProjectAuthorizationService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects")
public class ProjectController {

    private final ProjectRepository projectRepository;
    private final ProjectMembershipRepository membershipRepository;
    private final UserRepository userRepository;
    private final ProjectAuthorizationService authorization;

    public ProjectController(ProjectRepository projectRepository,
                             ProjectMembershipRepository membershipRepository,
                             UserRepository userRepository,
                             ProjectAuthorizationService authorization) {
        this.projectRepository = projectRepository;
        this.membershipRepository = membershipRepository;
        this.userRepository = userRepository;
        this.authorization = authorization;
    }

    @GetMapping
    public ResponseEntity<ProjectServiceDto.ProjectListResponse> listProjects() {
        UserEntity user = ProjectAuthorizationService.currentUser();
        authorization.requireAuthenticated(user);
        List<ProjectEntity> projects;
        if (authorization.isGlobalAdmin(user)) {
            projects = projectRepository.findAll();
        } else {
            Set<UUID> ids = new LinkedHashSet<>();
            for (ProjectMembershipEntity membership : membershipRepository.findByIdUserId(user.getId())) {
                ids.add(membership.getId().getProjectId());
            }
            projects = ids.isEmpty() ? List.of() : projectRepository.findAllById(ids);
        }
        List<ProjectServiceDto.ProjectDto> dtos = projects.stream()
                .map(p -> new ProjectServiceDto.ProjectDto(p.getId().toString(), p.getName()))
                .toList();
        return ResponseEntity.ok(new ProjectServiceDto.ProjectListResponse(new ArrayList<>(dtos)));
    }

    @GetMapping("/{projectId}")
    public ResponseEntity<ProjectServiceDto.ProjectDto> getProject(@PathVariable String projectId) {
        UUID id = parseUuid(projectId);
        authorization.requireRead(id, ProjectAuthorizationService.currentUser());
        ProjectEntity project = projectRepository.findById(id)
                .orElseThrow(() -> new ApiException("NOT_FOUND", "Project not found.", HttpStatus.NOT_FOUND));
        return ResponseEntity.ok(new ProjectServiceDto.ProjectDto(
                project.getId().toString(), project.getName()));
    }

    @PostMapping
    @Transactional
    public ResponseEntity<ProjectServiceDto.ProjectDto> createProject(
            @RequestBody(required = false) CreateProjectRequest request) {
        UserEntity user = ProjectAuthorizationService.currentUser();
        authorization.requireAuthenticated(user);
        if (request == null || request.name() == null || request.name().trim().isEmpty()) {
            throw new ApiException("INVALID_PARAMETERS", "Project name is required.", HttpStatus.BAD_REQUEST);
        }
        String name = request.name().trim();
        if (name.length() > 120) {
            throw new ApiException("INVALID_PARAMETERS", "Project name is too long.", HttpStatus.BAD_REQUEST);
        }
        if (projectRepository.findByName(name).isPresent()) {
            throw new ApiException("PROJECT_NAME_CONFLICT", "Project name is already in use.", HttpStatus.CONFLICT);
        }
        ProjectEntity project = new ProjectEntity(UUID.randomUUID(), name,
                request.description() == null ? null : request.description().trim());
        projectRepository.save(project);
        membershipRepository.save(new ProjectMembershipEntity(
                project.getId(), user.getId(), ProjectAuthorizationService.PROJECT_ADMIN));
        return ResponseEntity.status(HttpStatus.CREATED).body(
                new ProjectServiceDto.ProjectDto(project.getId().toString(), project.getName()));
    }

    @GetMapping("/{projectId}/members")
    public ResponseEntity<MembershipListResponse> listMembers(@PathVariable String projectId) {
        UUID pId = parseUuid(projectId);
        authorization.requireRead(pId, ProjectAuthorizationService.currentUser());
        List<MembershipDto> members = membershipRepository.findByIdProjectId(pId).stream()
                .map(m -> new MembershipDto(m.getId().getUserId().toString(), m.getRole()))
                .toList();
        return ResponseEntity.ok(new MembershipListResponse(new ArrayList<>(members)));
    }

    @PostMapping("/{projectId}/members/{userId}")
    @Transactional
    public ResponseEntity<MembershipDto> grantMember(@PathVariable String projectId,
                                                     @PathVariable String userId,
                                                     @RequestBody(required = false) MembershipRequest request) {
        UUID pId = parseUuid(projectId);
        UserEntity actor = ProjectAuthorizationService.currentUser();
        authorization.requireProjectAdmin(pId, actor);
        String role = ProjectAuthorizationService.requireMembershipRole(
                request == null ? null : request.role());
        if (ProjectAuthorizationService.PROJECT_ADMIN.equals(role)
                && !authorization.isGlobalAdmin(actor)) {
            throw new ApiException("ROLE_NOT_AUTHORIZED",
                    "Only a global ADMIN may grant PROJECT_ADMIN.", HttpStatus.FORBIDDEN);
        }
        UUID memberId = parseUuid(userId);
        UserEntity member = userRepository.findById(memberId)
                .orElseThrow(() -> new ApiException("USER_NOT_FOUND", "User not found.", HttpStatus.NOT_FOUND));
        ProjectMembershipEntity membership = membershipRepository
                .findByIdProjectIdAndIdUserId(pId, member.getId())
                .orElseGet(() -> new ProjectMembershipEntity(pId, member.getId(), role));
        membership.setRole(role);
        membership.setUpdatedAt(LocalDateTime.now());
        membershipRepository.save(membership);
        return ResponseEntity.ok(new MembershipDto(member.getId().toString(), role));
    }

    @DeleteMapping("/{projectId}/members/{userId}")
    @Transactional
    public ResponseEntity<Void> removeMember(@PathVariable String projectId,
                                             @PathVariable String userId) {
        UUID pId = parseUuid(projectId);
        authorization.requireProjectAdmin(pId, ProjectAuthorizationService.currentUser());
        UUID memberId = parseUuid(userId);
        ProjectMembershipEntity membership = membershipRepository
                .findByIdProjectIdAndIdUserId(pId, memberId)
                .orElseThrow(() -> new ApiException("NOT_FOUND", "Membership not found.", HttpStatus.NOT_FOUND));
        if (ProjectAuthorizationService.PROJECT_ADMIN.equals(membership.getRole())
                && membershipRepository.countByIdProjectIdAndRole(pId, ProjectAuthorizationService.PROJECT_ADMIN) <= 1) {
            throw new ApiException("LAST_PROJECT_ADMIN",
                    "The last PROJECT_ADMIN membership cannot be removed.", HttpStatus.CONFLICT);
        }
        membershipRepository.delete(membership);
        return ResponseEntity.noContent().build();
    }

    private UUID parseUuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (RuntimeException e) {
            throw new ApiException("INVALID_REQUEST", "Identifier must be a UUID.", HttpStatus.BAD_REQUEST);
        }
    }

    public record CreateProjectRequest(String name, String description) { }

    public record MembershipRequest(String role) { }

    public record MembershipDto(String userId, String role) { }

    public record MembershipListResponse(List<MembershipDto> members) { }
}
