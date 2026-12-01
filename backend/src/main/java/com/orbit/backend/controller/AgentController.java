package com.orbit.backend.controller;

import com.orbit.backend.dto.ApiException;
import com.orbit.backend.model.ServiceEntity;
import com.orbit.backend.repository.ServiceRepository;
import com.orbit.backend.service.AiClientService;
import com.orbit.backend.service.ClusterRuntime;
import com.orbit.backend.service.ProjectAuthorizationService;
import com.orbit.backend.service.ServiceHealthSnapshot;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api/v1")
public class AgentController {

    private static final Duration MAX_HEALTH_AGE = Duration.ofSeconds(120);
    private final ServiceRepository serviceRepository;
    private final ClusterRuntime clusterRuntime;
    private final AiClientService aiClientService;
    private final ProjectAuthorizationService authorization;

    public AgentController(ServiceRepository serviceRepository,
                           ClusterRuntime clusterRuntime,
                           AiClientService aiClientService,
                           ProjectAuthorizationService authorization) {
        this.serviceRepository = serviceRepository;
        this.clusterRuntime = clusterRuntime;
        this.aiClientService = aiClientService;
        this.authorization = authorization;
    }

    @GetMapping("/ai/providers")
    public ResponseEntity<Map<String, Object>> providers() {
        return ResponseEntity.ok(aiClientService.listProviders());
    }

    @PostMapping("/agent/chat")
    public ResponseEntity<Map<String, Object>> chat(@RequestBody AgentChatRequest request) {
        if (request == null || request.getServiceId() == null || request.getMessage() == null
                || request.getMessage().isBlank() || request.getMessage().length() > 4000) {
            throw invalid("serviceId and a message of 1 to 4000 characters are required.");
        }
        UUID serviceId;
        try {
            serviceId = UUID.fromString(request.getServiceId());
        } catch (IllegalArgumentException exception) {
            throw invalid("serviceId must be a registered service UUID.");
        }
        ServiceEntity service = serviceRepository.findById(serviceId)
                .orElseThrow(() -> new ApiException("SERVICE_NOT_FOUND", "Registered service was not found.", HttpStatus.NOT_FOUND));
        authorization.requireRead(service.getProjectId(), ProjectAuthorizationService.currentUser());

        ServiceHealthSnapshot snapshot = clusterRuntime.getHealthSnapshot(serviceId.toString());
        if (!isFreshKubernetesSnapshot(snapshot)) {
            throw new ApiException("LIVE_HEALTH_UNAVAILABLE",
                    "A fresh Kubernetes observation is unavailable. The agent did not receive workload evidence.",
                    HttpStatus.SERVICE_UNAVAILABLE);
        }

        Map<String, Object> evidence;
        try {
            Map<String, Object> collected = clusterRuntime.gatherEvidenceBundle(serviceId.toString());
            if (collected == null || collected.isEmpty()) {
                throw new IllegalStateException("empty evidence bundle");
            }
            evidence = new LinkedHashMap<>(collected);
            // The raw kubectl JSON duplicates Pod data and may contain unrelated metadata.
            evidence.remove("rawPods");
            Object adapterValue = evidence.get("adapter");
            if (!(adapterValue instanceof Map<?, ?> adapter)
                    || !Boolean.TRUE.equals(adapter.get("clusterReachable"))) {
                throw new IllegalStateException("evidence source is unavailable");
            }
        } catch (RuntimeException exception) {
            throw new ApiException("LIVE_EVIDENCE_UNAVAILABLE",
                    "Kubernetes evidence could not be collected. The agent did not answer from simulated data.",
                    HttpStatus.SERVICE_UNAVAILABLE);
        }
        Map<String, Object> healthEvidence = new LinkedHashMap<>();
        healthEvidence.put("status", snapshot.status());
        healthEvidence.put("source", snapshot.source());
        healthEvidence.put("observedAt", snapshot.observedAt().toString());
        healthEvidence.put("stale", snapshot.stale());
        healthEvidence.put("reason", snapshot.reason());
        healthEvidence.put("desiredReplicas", snapshot.desiredReplicas());
        healthEvidence.put("readyReplicas", snapshot.readyReplicas());
        evidence.put("health", healthEvidence);
        evidence.put("service", Map.of(
                "id", service.getId().toString(),
                "name", service.getName(),
                "namespace", service.getNamespace(),
                "workloadName", service.getWorkloadName()));

        List<Map<String, String>> messages = validateHistory(request.getHistory());
        messages.add(Map.of("role", "user", "content", request.getMessage().trim()));
        String providerId = request.getProviderId();
        if (providerId == null || providerId.isBlank()) {
            Map<String, Object> available = aiClientService.listProviders();
            Object selected = available.get("selectedProviderId");
            if (!(selected instanceof String value) || value.isBlank()) {
                throw new ApiException("AI_PROVIDER_UNAVAILABLE", "No AI provider is configured.", HttpStatus.SERVICE_UNAVAILABLE);
            }
            providerId = value;
        }
        if ("openai-compatible".equals(providerId) && !request.isExternalDataConsent()) {
            throw new ApiException("EXTERNAL_EVIDENCE_CONSENT_REQUIRED",
                    "Confirm before sending workload evidence to the configured external AI API.",
                    HttpStatus.PRECONDITION_REQUIRED);
        }

        Map<String, Object> response = aiClientService.chat(providerId, messages, evidence);
        Object answer = response.get("answer");
        Object actualProvider = response.get("providerId");
        Object model = response.get("model");
        if (!(answer instanceof String text) || text.isBlank()
                || !providerId.equals(actualProvider) || !(model instanceof String modelName) || modelName.isBlank()) {
            throw new ApiException("AI_INVALID_RESPONSE", "The AI service returned an invalid chat response.", HttpStatus.BAD_GATEWAY);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("conversationId", request.getConversationId() == null || request.getConversationId().isBlank()
                ? UUID.randomUUID().toString() : request.getConversationId());
        result.put("providerId", providerId);
        result.put("model", modelName);
        result.put("answer", text);
        result.put("evidence", Map.of(
                "source", snapshot.source(),
                "status", snapshot.status(),
                "observedAt", snapshot.observedAt().toString(),
                "stale", snapshot.stale(),
                "reason", snapshot.reason() == null ? "" : snapshot.reason()));
        result.put("proposal", response.get("proposal"));
        result.put("securityFlags", response.getOrDefault("securityFlags", Map.of()));
        return ResponseEntity.ok(result);
    }

    private boolean isFreshKubernetesSnapshot(ServiceHealthSnapshot snapshot) {
        return snapshot != null && "KUBERNETES".equals(snapshot.source()) && !snapshot.stale()
                && snapshot.observedAt() != null
                && !snapshot.observedAt().isBefore(Instant.now().minus(MAX_HEALTH_AGE));
    }

    private List<Map<String, String>> validateHistory(List<AgentChatRequest.Message> history) {
        if (history == null || history.isEmpty()) return new ArrayList<>();
        if (history.size() > 10) throw invalid("At most 10 prior conversation messages are accepted.");
        List<Map<String, String>> messages = new ArrayList<>();
        for (AgentChatRequest.Message message : history) {
            if (message == null || !("user".equals(message.role()) || "assistant".equals(message.role()))
                    || message.content() == null || message.content().isBlank() || message.content().length() > 4000) {
                throw invalid("Conversation history contains an invalid message.");
            }
            messages.add(Map.of("role", message.role(), "content", message.content()));
        }
        return messages;
    }

    private ApiException invalid(String message) {
        return new ApiException("INVALID_REQUEST", message, HttpStatus.BAD_REQUEST);
    }

    public static class AgentChatRequest {
        private String serviceId;
        private String providerId;
        private String conversationId;
        private String message;
        private boolean externalDataConsent;
        private List<Message> history = List.of();

        public String getServiceId() { return serviceId; }
        public void setServiceId(String serviceId) { this.serviceId = serviceId; }
        public String getProviderId() { return providerId; }
        public void setProviderId(String providerId) { this.providerId = providerId; }
        public String getConversationId() { return conversationId; }
        public void setConversationId(String conversationId) { this.conversationId = conversationId; }
        public String getMessage() { return message; }
        public void setMessage(String message) { this.message = message; }
        public boolean isExternalDataConsent() { return externalDataConsent; }
        public void setExternalDataConsent(boolean externalDataConsent) { this.externalDataConsent = externalDataConsent; }
        public List<Message> getHistory() { return history; }
        public void setHistory(List<Message> history) { this.history = history; }

        public record Message(String role, String content) {}
    }
}
