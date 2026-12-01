package com.orbit.backend.controller;

import com.orbit.backend.dto.ApiException;
import com.orbit.backend.service.AiClientService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
public class AiController {

    private final AiClientService aiClientService;

    public AiController(AiClientService aiClientService) {
        this.aiClientService = aiClientService;
    }

    @GetMapping("/ai/providers")
    public ResponseEntity<Map<String, Object>> listProviders() {
        Map<String, Object> providers = aiClientService.listProviders();
        return ResponseEntity.ok(providers);
    }

    @PostMapping("/agent/chat")
    public ResponseEntity<Map<String, Object>> chat(@RequestBody ChatRequest request) {
        if (request.messages() == null || request.messages().isEmpty()) {
            throw new ApiException("INVALID_PARAMETERS", "Messages list is required", HttpStatus.BAD_REQUEST);
        }
        
        // Validate message roles
        for (Map<String, String> msg : request.messages()) {
            String role = msg.get("role");
            if (role == null || !List.of("user", "assistant", "system").contains(role)) {
                throw new ApiException("INVALID_PARAMETERS", "Invalid message role: " + role + ". Must be user, assistant, or system", HttpStatus.BAD_REQUEST);
            }
            if (msg.get("content") == null || msg.get("content").trim().isEmpty()) {
                throw new ApiException("INVALID_PARAMETERS", "Message content is required", HttpStatus.BAD_REQUEST);
            }
        }

        Map<String, Object> response = aiClientService.chat(
                request.messages(),
                request.provider(),
                request.model(),
                request.temperature(),
                request.maxTokens()
        );
        return ResponseEntity.ok(response);
    }

    public record ChatRequest(
            List<Map<String, String>> messages,
            String provider,
            String model,
            Double temperature,
            Integer maxTokens
    ) {}
}