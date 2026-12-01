package com.orbit.backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orbit.backend.dto.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.util.*;

@Service
public class AiClientService {

    private final RestTemplate restTemplate;
    private final String baseUrl;
    private final ObjectMapper objectMapper;

    public AiClientService(
            RestTemplateBuilder builder,
            @Value("${orbit.ai-service.base-url:http://localhost:8000}") String baseUrl,
            ObjectMapper objectMapper) {
        this.restTemplate = builder
                .setConnectTimeout(Duration.ofSeconds(3))
                .setReadTimeout(Duration.ofSeconds(120))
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
            throw new ApiException("AI_SERVICE_UNAVAILABLE",
                    "Configured AI provider is unavailable; intent parsing did not produce an action proposal.",
                    HttpStatus.SERVICE_UNAVAILABLE);
        }
        throw new ApiException("AI_SERVICE_UNAVAILABLE",
                "Configured AI provider returned no intent; no action proposal was created.",
                HttpStatus.SERVICE_UNAVAILABLE);
    }

    public Map<String, Object> listProviders() {
        try {
            ResponseEntity<Map> response = restTemplate.getForEntity(baseUrl + "/ai/v1/providers", Map.class);
            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                return response.getBody();
            }
        } catch (Exception ignored) {
            // Return a stable error without exposing an upstream response or credentials.
        }
        throw new ApiException("AI_SERVICE_UNAVAILABLE",
                "AI provider configuration could not be loaded.", HttpStatus.SERVICE_UNAVAILABLE);
    }

    public Map<String, Object> chat(String providerId, List<Map<String, String>> messages,
                                    Map<String, Object> evidence) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        Map<String, Object> payload = Map.of(
                "providerId", providerId,
                "messages", messages,
                "evidence", evidence);
        try {
            ResponseEntity<Map> response = restTemplate.postForEntity(
                    baseUrl + "/ai/v1/chat", new HttpEntity<>(payload, headers), Map.class);
            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                return response.getBody();
            }
        } catch (Exception ignored) {
            // Do not expose provider URLs, keys, or raw upstream error bodies.
        }
        throw new ApiException("AI_PROVIDER_UNAVAILABLE",
                "The selected AI provider is unavailable or returned an invalid response.",
                HttpStatus.SERVICE_UNAVAILABLE);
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
}
