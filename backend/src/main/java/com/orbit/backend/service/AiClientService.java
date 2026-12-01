package com.orbit.backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orbit.backend.dto.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.util.*;

@Service
public class AiClientService {

    private static final Logger log = LoggerFactory.getLogger(AiClientService.class);

    private final RestTemplate restTemplate;
    private final String baseUrl;
    private final ObjectMapper objectMapper;

    public AiClientService(
            RestTemplateBuilder builder,
            @Value("${orbit.ai-service.base-url:http://localhost:8000}") String baseUrl,
            ObjectMapper objectMapper) {
        this.restTemplate = builder
                .setConnectTimeout(Duration.ofSeconds(3))
                .setReadTimeout(Duration.ofSeconds(30))
                .build();
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.objectMapper = objectMapper;
    }

    public Map<String, Object> parseIntent(String query) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<Map<String, String>> request = new HttpEntity<>(Map.of("query", query), headers);

            ResponseEntity<Map> response = restTemplate.postForEntity(baseUrl + "/ai/v1/intent", request, Map.class);
            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                return response.getBody();
            }
        } catch (Exception e) {
            // Offline fallback
        }

        // Local fallback parser
        String text = query.toLowerCase();
        String actionType = "ROLLBACK";
        String failureType = "CrashLoopBackOff";
        String targetService = "orders";
        Map<String, Object> parameters = new HashMap<>();

        if (text.contains("payment")) targetService = "payments";
        if (text.contains("inventory")) targetService = "inventory";

        if (text.contains("scale") || text.contains("traffic") || text.contains("latency")) {
            actionType = "SCALE";
            failureType = "HighLatency";
            parameters.put("replicas", 3);
        } else if (text.contains("oom") || text.contains("memory")) {
            actionType = "SCALE";
            failureType = "OOMKilled";
            parameters.put("replicas", 3);
        } else if (text.contains("image") || text.contains("pull")) {
            actionType = "ROLLBACK";
            failureType = "ImagePullBackOff";
            parameters.put("targetRevision", 1);
        } else if (text.contains("restart")) {
            actionType = "RESTART";
            failureType = "TransientError";
        } else {
            parameters.put("targetRevision", 1);
        }

        return Map.of(
                "actionType", actionType,
                "targetService", targetService,
                "failureType", failureType,
                "parameters", parameters,
                "confidence", 0.90,
                "reasoning", "Locally inferred operational intent for " + targetService
        );
    }

    public Map<String, Object> requestDiagnosis(Map<String, Object> incident, Map<String, Object> evidence) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        Map<String, Object> payload = Map.of("incident", incident, "evidence", evidence);
        HttpEntity<Map<String, Object>> request = new HttpEntity<>(payload, headers);

        try {
            ResponseEntity<Map> response = restTemplate.postForEntity(baseUrl + "/ai/v1/diagnose", request, Map.class);
            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                return response.getBody();
            }
            throw new ApiException(
                    "AI_SERVICE_UNAVAILABLE",
                    "Python AI service returned an empty diagnosis response. Failing closed (SEC-11).",
                    HttpStatus.SERVICE_UNAVAILABLE
            );
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            // SEC-11: never fabricate a diagnosis when the AI service is unreachable.
            throw new ApiException(
                    "AI_SERVICE_UNAVAILABLE",
                    "Python AI service is unreachable at " + baseUrl + ". Diagnosis aborted (fail closed, SEC-11).",
                    HttpStatus.SERVICE_UNAVAILABLE
            );
        }
    }

    public Map<String, Object> listProviders() {
        try {
            ResponseEntity<Map> response = restTemplate.getForEntity(baseUrl + "/ai/v1/providers", Map.class);
            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                return response.getBody();
            }
        } catch (Exception e) {
            log.warn("Failed to fetch AI providers from {}: {}", baseUrl, e.getMessage());
        }

        // Fallback
        return Map.of(
                "providers", List.of(
                        Map.of(
                                "id", "ollama",
                                "name", "Ollama (Local)",
                                "type", "ollama",
                                "models", List.of("qwen2.5-coder:7b", "llama3.1:8b", "mistral:7b"),
                                "defaultModel", "qwen2.5-coder:7b",
                                "available", false
                        )
                ),
                "defaultProvider", null
        );
    }

    public Map<String, Object> chat(List<Map<String, String>> messages, String provider, String model, Double temperature, Integer maxTokens) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);

            Map<String, Object> payload = new HashMap<>();
            payload.put("messages", messages);
            if (provider != null) payload.put("provider", provider);
            if (model != null) payload.put("model", model);
            if (temperature != null) payload.put("temperature", temperature);
            if (maxTokens != null) payload.put("maxTokens", maxTokens);

            HttpEntity<Map<String, Object>> request = new HttpEntity<>(payload, headers);
            ResponseEntity<Map> response = restTemplate.postForEntity(baseUrl + "/ai/v1/agent/chat", request, Map.class);
            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                return response.getBody();
            }
            throw new ApiException(
                    "AI_CHAT_UNAVAILABLE",
                    "Python AI service returned an empty chat response.",
                    HttpStatus.SERVICE_UNAVAILABLE
            );
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException(
                    "AI_CHAT_UNAVAILABLE",
                    "Python AI service chat is unreachable at " + baseUrl + ": " + e.getMessage(),
                    HttpStatus.SERVICE_UNAVAILABLE
            );
        }
    }
}
