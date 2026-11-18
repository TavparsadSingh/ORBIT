package com.orbit.backend.controller;

import com.orbit.backend.dto.ApiException;
import com.orbit.backend.dto.ProjectServiceDto;
import com.orbit.backend.model.ProjectEntity;
import com.orbit.backend.repository.ProjectRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/projects")
public class ProjectController {

    private final ProjectRepository projectRepository;

    public ProjectController(ProjectRepository projectRepository) {
        this.projectRepository = projectRepository;
    }

    @GetMapping
    public ResponseEntity<ProjectServiceDto.ProjectListResponse> listProjects() {
        List<ProjectEntity> projects = projectRepository.findAll();
        List<ProjectServiceDto.ProjectDto> dtos = projects.stream()
                .map(p -> new ProjectServiceDto.ProjectDto(p.getId().toString(), p.getName()))
                .collect(Collectors.toList());
        return ResponseEntity.ok(new ProjectServiceDto.ProjectListResponse(dtos));
    }

    @GetMapping("/{projectId}")
    public ResponseEntity<ProjectServiceDto.ProjectDto> getProject(@PathVariable String projectId) {
        UUID id = parseUuidOrNotFound(projectId);
        ProjectEntity p = projectRepository.findById(id)
                .orElseThrow(() -> new ApiException("NOT_FOUND", "Project not found.", HttpStatus.NOT_FOUND));
        return ResponseEntity.ok(new ProjectServiceDto.ProjectDto(p.getId().toString(), p.getName()));
    }

    private UUID parseUuidOrNotFound(String str) {
        try {
            return UUID.fromString(str);
        } catch (IllegalArgumentException e) {
            throw new ApiException("NOT_FOUND", "Resource not found: " + str, HttpStatus.NOT_FOUND);
        }
    }
}
