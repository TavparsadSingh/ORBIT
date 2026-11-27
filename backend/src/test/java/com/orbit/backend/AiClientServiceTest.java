package com.orbit.backend;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orbit.backend.dto.ApiException;
import com.orbit.backend.service.AiClientService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class AiClientServiceTest {

    @Test
    void diagnosisFailsClosedWhenAiServiceIsUnreachable() {
        AiClientService client = new AiClientService(
                new RestTemplateBuilder(),
                "http://127.0.0.1:1",
                new ObjectMapper()
        );

        ApiException error = assertThrows(
                ApiException.class,
                () -> client.requestDiagnosis(Map.of("service", "orders"), Map.of())
        );

        assertEquals("AI_SERVICE_UNAVAILABLE", error.getCode());
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatus());
    }

    @Test
    void parseIntentFailsClosedWhenAiServiceIsUnreachable() {
        AiClientService client = new AiClientService(
                new RestTemplateBuilder(),
                "http://127.0.0.1:1",
                new ObjectMapper()
        );

        ApiException error = assertThrows(
                ApiException.class,
                () -> client.parseIntent("orders is crashing")
        );

        assertEquals("AI_SERVICE_UNAVAILABLE", error.getCode());
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatus());
    }

    @Test
    void getProvidersFailsClosedWhenAiServiceIsUnreachable() {
        AiClientService client = new AiClientService(
                new RestTemplateBuilder(),
                "http://127.0.0.1:1",
                new ObjectMapper()
        );

        ApiException error = assertThrows(
                ApiException.class,
                client::getProviders
        );

        assertEquals("AI_SERVICE_UNAVAILABLE", error.getCode());
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatus());
    }

    @Test
    void chatFailsClosedWhenAiServiceReturns503() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.createServer(restTemplate);
        server.expect(requestTo("http://localhost:8000/ai/v1/agent/chat"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withServiceUnavailable().body("{\"detail\":\"Provider timed out\"}"));

        AiClientService client = new AiClientService(restTemplate, "http://localhost:8000", new ObjectMapper());

        ApiException error = assertThrows(
                ApiException.class,
                () -> client.chat("svc-orders", "openai", null, "What is wrong?", Map.of())
        );

        assertEquals("AI_SERVICE_UNAVAILABLE", error.getCode());
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatus());
        server.verify();
    }

    @Test
    void chatRoutesProviderIdToAiService() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.createServer(restTemplate);
        server.expect(requestTo("http://localhost:8000/ai/v1/agent/chat"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.providerId").value("openai"))
                .andExpect(jsonPath("$.serviceId").value("svc-orders"))
                .andRespond(withSuccess(
                        "{\"conversationId\":\"c1\",\"providerId\":\"openai\",\"model\":\"openai/gpt-4o-mini\",\"answer\":\"Pods healthy\"}",
                        MediaType.APPLICATION_JSON));

        AiClientService client = new AiClientService(restTemplate, "http://localhost:8000", new ObjectMapper());
        Map<String, Object> result = client.chat("svc-orders", "openai", null, "Status?", Map.of());
        assertEquals("openai", result.get("providerId"));
        assertEquals("Pods healthy", result.get("answer"));
        server.verify();
    }
}
