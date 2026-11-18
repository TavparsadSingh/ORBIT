package com.orbit.backend;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orbit.backend.dto.ApiException;
import com.orbit.backend.service.AiClientService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpStatus;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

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
}
