package com.orbit.backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orbit.backend.dto.AiDto;
import com.orbit.backend.dto.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.util.*;

@Service
public class AiClientService {

    private final RestTemplate restTemplate;
    private final String baseUrl;
    private final ObjectMapper objectMapper;

    @org.springframework.beans.factory.annotation.Autowired
    public AiClientService(
            RestTemplateBuilder builder,
            @Value("${orbit.ai-service.base-url:http://localhost:8000}") String baseUrl,
            ObjectMapper objectMapper) {
        this(builder
                .setConnectTimeout(Duration.ofSeconds(3))
                .setReadTimeout(Duration.ofSeconds(30))
                .build(), baseUrl, objectMapper);
    }

    public AiClientService(RestTemplate restTemplate, String baseUrl, ObjectMapper objectMapper) {
        this.restTemplate = restTemplate;
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.objectMapper = objectMapper;
    }

    /**
     * Parse natural language operational intent via the Python AI service.
     * Fails closed when the AI service is unavailable or returns invalid output;
     * never fabricates a fallback action without evidence.
     */
    public Map<String, Object> parseIntent(String query) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<Map<String, String>> request = new HttpEntity<>(Map.of("query", query), headers);

        try {
            ResponseEntity<Map> response = restTemplate.postForEntity(baseUrl + "/ai/v1/intent", request, Map.class);
            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                return response.getBody();
            }
            throw new ApiException(
                    "AI_SERVICE_UNAVAILABLE",
                    "Python AI service returned an empty intent response. Failing closed.",
                    HttpStatus.SERVICE_UNAVAILABLE
            );
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException(
                    "AI_SERVICE_UNAVAILABLE",
                    "Python AI service is unavailable at " + baseUrl + ". Intent parsing aborted (fail closed).",
                    HttpStatus.SERVICE_UNAVAILABLE
            );
        }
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

    /**
     * Fetch configured AI providers from the Python AI service.
     * Never returns secrets; fails closed if AI service is unavailable.
     */
    public AiDto.ProvidersResponse getProviders() {
        try {
            ResponseEntity<AiDto.ProvidersResponse> response = restTemplate.getForEntity(
                    baseUrl + "/ai/v1/providers",
                    AiDto.ProvidersResponse.class
            );
            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                return response.getBody();
            }
            throw new ApiException(
                    "AI_SERVICE_UNAVAILABLE",
                    "Python AI service returned an empty providers response.",
                    HttpStatus.SERVICE_UNAVAILABLE
            );
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException(
                    "AI_SERVICE_UNAVAILABLE",
                    "Python AI service is unreachable at " + baseUrl + ". Cannot list AI providers.",
                    HttpStatus.SERVICE_UNAVAILABLE
            );
        }
    }

    /**
     * Send a read-only conversational investigation turn to the Python AI service.
     * Fails closed if the provider or AI service is unavailable.
     */
    public Map<String, Object> chat(
            String serviceId,
            String providerId,
            String conversationId,
            String message,
            Map<String, Object> evidence) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("serviceId", serviceId);
        if (providerId != null && !providerId.isBlank()) {
            payload.put("providerId", providerId);
        }
        if (conversationId != null && !conversationId.isBlank()) {
            payload.put("conversationId", conversationId);
        }
        payload.put("message", message);
        if (evidence != null) {
            payload.put("evidence", evidence);
        }

        HttpEntity<Map<String, Object>> request = new HttpEntity<>(payload, headers);

        try {
            ResponseEntity<Map> response = restTemplate.postForEntity(
                    baseUrl + "/ai/v1/agent/chat",
                    request,
                    Map.class
            );
            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                return response.getBody();
            }
            throw new ApiException(
                    "AI_SERVICE_UNAVAILABLE",
                    "Python AI service returned an empty chat response. Failing closed.",
                    HttpStatus.SERVICE_UNAVAILABLE
            );
        } catch (ApiException e) {
            throw e;
        } catch (HttpClientErrorException e) {
            throw new ApiException(
                    "INVALID_REQUEST",
                    "AI chat request rejected: " + e.getResponseBodyAsString(),
                    HttpStatus.BAD_REQUEST
            );
        } catch (HttpServerErrorException e) {
            throw new ApiException(
                    "AI_SERVICE_UNAVAILABLE",
                    "AI provider unavailable: " + e.getResponseBodyAsString(),
                    HttpStatus.SERVICE_UNAVAILABLE
            );
        } catch (Exception e) {
            throw new ApiException(
                    "AI_SERVICE_UNAVAILABLE",
                    "Python AI service is unreachable at " + baseUrl + ". Chat aborted (fail closed).",
                    HttpStatus.SERVICE_UNAVAILABLE
            );
        }
    }
}
