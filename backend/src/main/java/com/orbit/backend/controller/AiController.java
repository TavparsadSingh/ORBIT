package com.orbit.backend.controller;

import com.orbit.backend.auth.AuthInterceptor;
import com.orbit.backend.dto.AiDto;
import com.orbit.backend.dto.ApiException;
import com.orbit.backend.model.ServiceEntity;
import com.orbit.backend.model.UserEntity;
import com.orbit.backend.repository.ProjectRepository;
import com.orbit.backend.repository.ServiceRepository;
import com.orbit.backend.service.AiClientService;
import com.orbit.backend.service.ClusterRuntime;
import com.orbit.backend.service.ServiceHealthSnapshot;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Exposes AI provider discovery and the read-only conversational investigation endpoint.
 *
 * Safety boundaries:
 *  - Authorizes the authenticated user against the service's project.
 *  - Gathers fresh health/evidence from the registered ClusterRuntime.
 *  - Never exposes API keys or secrets.
 *  - Never executes kubectl mutations, creates approvals, or calls action endpoints.
 */
@RestController
@RequestMapping("/api/v1")
public class AiController {

    private static final Logger log = LoggerFactory.getLogger(AiController.class);
    private static final Set<String> ALLOWED_PROPOSAL_TYPES = Set.of("RESTART", "ROLLBACK", "SCALE");

    private final AiClientService aiClientService;
    private final ServiceRepository serviceRepository;
    private final ProjectRepository projectRepository;
    private final ClusterRuntime clusterRuntime;

    public AiController(
            AiClientService aiClientService,
            ServiceRepository serviceRepository,
            ProjectRepository projectRepository,
            ClusterRuntime clusterRuntime) {
        this.aiClientService = aiClientService;
        this.serviceRepository = serviceRepository;
        this.projectRepository = projectRepository;
        this.clusterRuntime = clusterRuntime;
    }

    @GetMapping("/ai/providers")
    public ResponseEntity<AiDto.ProvidersResponse> getProviders(HttpServletRequest request) {
        requireAuthenticatedUser(request);
        return ResponseEntity.ok(aiClientService.getProviders());
    }

    @PostMapping("/agent/chat")
    public ResponseEntity<AiDto.AgentChatResponse> chat(
            @RequestBody AiDto.AgentChatRequest req,
            HttpServletRequest request) {
        UserEntity user = requireAuthenticatedUser(request);

        if (req.getServiceId() == null || req.getServiceId().isBlank()) {
            throw new ApiException("INVALID_REQUEST", "serviceId is required.", HttpStatus.BAD_REQUEST);
        }
        if (req.getMessage() == null || req.getMessage().isBlank()) {
            throw new ApiException("INVALID_REQUEST", "message is required.", HttpStatus.BAD_REQUEST);
        }

        ServiceEntity svc = findService(req.getServiceId());
        authorizeUserForProject(user, svc.getProjectId());

        // Obtain fresh health and evidence from the registered runtime
        ServiceHealthSnapshot health = clusterRuntime.getHealthSnapshot(svc.getId().toString());
        Map<String, Object> evidenceBundle = gatherRuntimeEvidence(svc.getId().toString(), health);

        String observedAtStr = health.observedAt() != null
                ? DateTimeFormatter.ISO_INSTANT.format(health.observedAt())
                : null;

        AiDto.EvidenceSummary authoritativeEvidence = new AiDto.EvidenceSummary(
                health.source(),
                health.status(),
                observedAtStr,
                health.stale(),
                health.reason()
        );

        // Call Python AI service conversational agent
        Map<String, Object> aiResult = aiClientService.chat(
                svc.getId().toString(),
                req.getProviderId(),
                req.getConversationId(),
                req.getMessage(),
                evidenceBundle
        );

        String conversationId = stringOrNull(aiResult.get("conversationId"));
        String providerId = stringOrNull(aiResult.get("providerId"));
        String model = stringOrNull(aiResult.get("model"));
        String answer = stringOrNull(aiResult.get("answer"));
        if (answer == null || answer.isBlank()) {
            throw new ApiException(
                    "AI_SERVICE_UNAVAILABLE",
                    "AI provider returned an empty response. Failing closed.",
                    HttpStatus.SERVICE_UNAVAILABLE
            );
        }

        // Parse typed proposal if present; validate against allow-list
        AiDto.ActionProposal proposal = extractSafeProposal(aiResult.get("proposal"));

        return ResponseEntity.ok(new AiDto.AgentChatResponse(
                conversationId,
                providerId,
                model,
                answer,
                authoritativeEvidence,
                proposal
        ));
    }

    private UserEntity requireAuthenticatedUser(HttpServletRequest request) {
        UserEntity user = (UserEntity) request.getAttribute(AuthInterceptor.CURRENT_USER_ATTR);
        if (user == null) {
            throw new ApiException("UNAUTHORIZED", "Authentication required.", HttpStatus.UNAUTHORIZED);
        }
        if (!user.isActive()) {
            throw new ApiException("FORBIDDEN", "User account is inactive.", HttpStatus.FORBIDDEN);
        }
        return user;
    }

    private void authorizeUserForProject(UserEntity user, UUID projectId) {
        if (projectId == null || !projectRepository.existsById(projectId)) {
            throw new ApiException(
                    "FORBIDDEN",
                    "Service project is not accessible or does not exist.",
                    HttpStatus.FORBIDDEN
            );
        }
    }

    private ServiceEntity findService(String identifier) {
        try {
            UUID id = UUID.fromString(identifier);
            return serviceRepository.findById(id)
                    .orElseThrow(() -> new ApiException("NOT_FOUND", "Service not found: " + identifier, HttpStatus.NOT_FOUND));
        } catch (IllegalArgumentException e) {
            return serviceRepository.findByName(identifier)
                    .orElseThrow(() -> new ApiException("NOT_FOUND", "Service not found: " + identifier, HttpStatus.NOT_FOUND));
        }
    }

    private Map<String, Object> gatherRuntimeEvidence(String serviceId, ServiceHealthSnapshot health) {
        Map<String, Object> bundle = new LinkedHashMap<>();
        try {
            Map<String, Object> raw = clusterRuntime.gatherEvidenceBundle(serviceId);
            if (raw != null) {
                bundle.putAll(raw);
            }
        } catch (Exception e) {
            log.warn("Failed to gather evidence bundle for service {}: {}", serviceId, e.getMessage());
            bundle.put("error", "Evidence unavailable: " + e.getMessage());
        }

        // Always attach authoritative health metadata
        bundle.put("source", health.source());
        if (health.observedAt() != null) {
            bundle.put("observedAt", DateTimeFormatter.ISO_INSTANT.format(health.observedAt()));
        }
        bundle.put("stale", health.stale());
        if (health.reason() != null) {
            bundle.put("reason", health.reason());
        }
        bundle.put("health", Map.of(
                "status", health.status(),
                "desiredReplicas", health.desiredReplicas() != null ? health.desiredReplicas() : 0,
                "readyReplicas", health.readyReplicas() != null ? health.readyReplicas() : 0,
                "restartCount", health.restartCount() != null ? health.restartCount() : 0
        ));
        return bundle;
    }

    @SuppressWarnings("unchecked")
    private AiDto.ActionProposal extractSafeProposal(Object rawProposal) {
        if (!(rawProposal instanceof Map<?, ?> map)) {
            return null;
        }
        String actionType = stringOrNull(map.get("actionType"));
        if (actionType == null || !ALLOWED_PROPOSAL_TYPES.contains(actionType.toUpperCase())) {
            return null;
        }
        Map<String, Object> params = new LinkedHashMap<>();
        if (map.get("parameters") instanceof Map<?, ?> rawParams) {
            rawParams.forEach((k, v) -> {
                if (k != null) params.put(k.toString(), v);
            });
        }
        String reason = stringOrNull(map.get("reason"));
        return new AiDto.ActionProposal(
                actionType.toUpperCase(),
                params,
                reason != null ? reason : ""
        );
    }

    private String stringOrNull(Object value) {
        return value != null ? value.toString() : null;
    }
}
