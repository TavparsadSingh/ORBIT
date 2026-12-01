package com.orbit.backend.controller;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.orbit.backend.dto.ApiException;
import com.orbit.backend.dto.IncidentDto;
import com.orbit.backend.model.*;
import com.orbit.backend.repository.*;
import com.orbit.backend.service.AiClientService;
import com.orbit.backend.service.ClusterRuntime;
import com.orbit.backend.service.PolicyEngine;
import com.orbit.backend.service.ProjectAuthorizationService;
import com.orbit.backend.service.ServiceHealthSnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1")
public class IncidentController {

    private final Logger log = LoggerFactory.getLogger(IncidentController.class);

    private final IncidentRepository incidentRepository;
    private final ServiceRepository serviceRepository;
    private final ProjectRepository projectRepository;
    private final DiagnosisRepository diagnosisRepository;
    private final ActionRepository actionRepository;
    private final ApprovalRepository approvalRepository;
    private final AuditLogRepository auditLogRepository;
    private final ClusterRuntime clusterRuntime;
    private final AiClientService aiClientService;
    private final PolicyEngine policyEngine;
    private final ProjectAuthorizationService authorization;
    private final ObjectMapper objectMapper;

    public IncidentController(
            IncidentRepository incidentRepository,
            ServiceRepository serviceRepository,
            ProjectRepository projectRepository,
            DiagnosisRepository diagnosisRepository,
            ActionRepository actionRepository,
            ApprovalRepository approvalRepository,
            AuditLogRepository auditLogRepository,
            ClusterRuntime clusterRuntime,
            AiClientService aiClientService,
            PolicyEngine policyEngine,
            ProjectAuthorizationService authorization,
            ObjectMapper objectMapper) {
        this.incidentRepository = incidentRepository;
        this.serviceRepository = serviceRepository;
        this.projectRepository = projectRepository;
        this.diagnosisRepository = diagnosisRepository;
        this.actionRepository = actionRepository;
        this.approvalRepository = approvalRepository;
        this.auditLogRepository = auditLogRepository;
        this.clusterRuntime = clusterRuntime;
        this.aiClientService = aiClientService;
        this.policyEngine = policyEngine;
        this.authorization = authorization;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/projects/{projectId}/incidents")
    public ResponseEntity<IncidentDto.IncidentListResponse> listIncidents(@PathVariable String projectId) {
        UUID pId = parseUuid(projectId);
        authorization.requireRead(pId, ProjectAuthorizationService.currentUser());
        List<IncidentEntity> incidents = incidentRepository.findByProjectIdOrderByCreatedAtDesc(pId);

        List<IncidentDto.IncidentSummary> summaries = incidents.stream().map(inc -> {
            ServiceEntity svc = incidentService(inc);
            String svcName = (svc != null) ? svc.getName() : "UNAVAILABLE";
            String namespace = (svc != null) ? svc.getNamespace() : "UNKNOWN";
            return new IncidentDto.IncidentSummary(
                    inc.getIncidentNumber(),
                    inc.getServiceId().toString(),
                    svcName,
                    namespace,
                    inc.getFailureType() != null ? inc.getFailureType() : "UNKNOWN",
                    inc.getSource(),
                    inc.getStatus(),
                    DateTimeFormatter.ISO_INSTANT.format(inc.getCreatedAt().atZone(java.time.ZoneId.systemDefault()).toInstant()),
                    inc.getOutcome()
            );
        }).collect(Collectors.toList());

        return ResponseEntity.ok(new IncidentDto.IncidentListResponse(summaries));
    }

    @GetMapping("/incidents/{incidentId}")
    public ResponseEntity<IncidentDto.FullIncidentDto> getIncident(@PathVariable String incidentId) {
        IncidentEntity inc = findIncident(incidentId);
        authorization.requireRead(inc.getProjectId(), ProjectAuthorizationService.currentUser());
        ServiceEntity svc = incidentService(inc);
        String svcName = (svc != null) ? svc.getName() : "UNAVAILABLE";
        String namespace = (svc != null) ? svc.getNamespace() : "UNKNOWN";

        IncidentDto.FullIncidentDto dto = new IncidentDto.FullIncidentDto();
        dto.setId(inc.getIncidentNumber());
        dto.setServiceId(inc.getServiceId().toString());
        dto.setServiceName(svcName);
        dto.setNamespace(namespace);
        dto.setFailureType(inc.getFailureType() != null ? inc.getFailureType() : "UNKNOWN");
        dto.setSource(inc.getSource());
        dto.setStatus(inc.getStatus());
        dto.setCreatedAt(DateTimeFormatter.ISO_INSTANT.format(inc.getCreatedAt().atZone(java.time.ZoneId.systemDefault()).toInstant()));
        dto.setOutcome(inc.getOutcome());
        dto.setDescription(inc.getDescription());

        // Embedded Evidence: absent service identity is reported as unavailable, never another project's data.
        if (svc == null) {
            dto.setEvidence(Map.of(
                    "kubernetes", Map.of("pods", List.of()),
                    "events", List.of(),
                    "logs", List.of(),
                    "metrics", Map.of("summary", List.of()),
                    "deployment", Map.of(),
                    "unavailableReason", "service_identity_unavailable"));
        } else {
            dto.setEvidence(clusterRuntime.gatherEvidenceBundle(inc.getServiceId().toString()));
        }

        // Embedded Diagnosis
        diagnosisRepository.findByIncidentId(inc.getId()).ifPresent(d -> {
            List<String> refs = Collections.emptyList();
            try {
                refs = objectMapper.readValue(d.getEvidenceReferences(), new TypeReference<List<String>>() {});
            } catch (Exception ignored) {}

            String modelUsed = "ollama/qwen2.5-coder:7b";
            List<IncidentDto.AgentTraceStep> agentTrace = null;
            IncidentDto.SecurityFlags securityFlags = null;
            Map<String, Object> aiRequest = null;
            Map<String, Object> aiResponse = null;
            try {
                if (d.getModelMetadata() != null) {
                    Map<String, Object> meta = objectMapper.readValue(d.getModelMetadata(), new TypeReference<Map<String, Object>>() {});
                    modelUsed = (String) meta.getOrDefault("modelUsed", modelUsed);
                    if (meta.get("agentTrace") != null) {
                        agentTrace = objectMapper.convertValue(meta.get("agentTrace"),
                                new TypeReference<List<IncidentDto.AgentTraceStep>>() {});
                    }
                    if (meta.get("securityFlags") != null) {
                        securityFlags = objectMapper.convertValue(meta.get("securityFlags"), IncidentDto.SecurityFlags.class);
                    }
                    if (meta.get("aiRequest") instanceof Map) {
                        aiRequest = (Map<String, Object>) meta.get("aiRequest");
                    }
                    if (meta.get("aiResponse") instanceof Map) {
                        aiResponse = (Map<String, Object>) meta.get("aiResponse");
                    }
                }
            } catch (Exception ignored) {}

            IncidentDto.DiagnosisDetail detail = new IncidentDto.DiagnosisDetail(
                    d.getCategory(),
                    d.getSummary(),
                    d.getConfidence() != null ? d.getConfidence().doubleValue() : 0.90,
                    refs,
                    d.getExplanation(),
                    modelUsed
            );
            detail.setAgentTrace(agentTrace);
            detail.setSecurityFlags(securityFlags);
            detail.setAiRequest(aiRequest);
            detail.setAiResponse(aiResponse);
            dto.setDiagnosis(new IncidentDto.DiagnosisResponse("diag-" + d.getId().toString().substring(0, 8), inc.getIncidentNumber(), detail));
        });

        // Embedded Action
        actionRepository.findByIncidentId(inc.getId()).ifPresent(a -> {
            IncidentDto.PolicyEvaluation policy = new IncidentDto.PolicyEvaluation(
                    a.getPolicyStatus(),
                    a.isApprovalRequired(),
                    a.getPolicyReason()
            );

            IncidentDto.ActionResource actionResource = new IncidentDto.ActionResource(
                    "action-" + a.getId(),
                    inc.getIncidentNumber(),
                    a.getActionType(),
                    inc.getServiceId().toString(),
                    a.getRiskLevel(),
                    a.isApprovalRequired(),
                    a.getReason(),
                    a.getStatus(),
                    policy,
                    a.getExpectedVerification(),
                    DateTimeFormatter.ISO_INSTANT.format(a.getCreatedAt().atZone(java.time.ZoneId.systemDefault()).toInstant()),
                    DateTimeFormatter.ISO_INSTANT.format(a.getCreatedAt().atZone(java.time.ZoneId.systemDefault()).toInstant())
            );
            dto.setAction(actionResource);
        });

        // Embedded Approval
        actionRepository.findByIncidentId(inc.getId()).ifPresent(a -> {
            approvalRepository.findByActionId(a.getId()).ifPresent(app -> {
                IncidentDto.ApprovalDto appDto = new IncidentDto.ApprovalDto(
                        "app-" + app.getId(),
                        "action-" + a.getId(),
                        inc.getIncidentNumber(),
                        app.getDecision(),
                        DateTimeFormatter.ISO_INSTANT.format(app.getRequestedAt().atZone(java.time.ZoneId.systemDefault()).toInstant()),
                        app.getComment(),
                        app.getDecidedBy() != null ? "operator" : null,
                        app.getDecidedAt() != null ? DateTimeFormatter.ISO_INSTANT.format(app.getDecidedAt().atZone(java.time.ZoneId.systemDefault()).toInstant()) : null
                );
                dto.setApproval(appDto);
            });
        });

        // Verification is historical evidence from the persisted action result. Never
        // manufacture an ID/time or query mutable runtime state while rendering detail.
        actionRepository.findByIncidentId(inc.getId()).ifPresent(action -> {
            if (action.getExecutionResult() == null || action.getExecutionResult().isBlank()) return;
            try {
                JsonNode root = objectMapper.readTree(action.getExecutionResult());
                JsonNode verification = root.path("verification");
                if (verification.isObject()) {
                    dto.setVerification(objectMapper.treeToValue(verification, IncidentDto.VerificationDto.class));
                }
            } catch (Exception ignored) {
                log.warn("Persisted verification record is malformed for action {}", action.getId());
            }
        });

        return ResponseEntity.ok(dto);
    }

    @PostMapping("/incidents")
    public ResponseEntity<IncidentDto.CreateIncidentResponse> createIncident(@RequestBody IncidentDto.CreateIncidentRequest req) {
        if (req == null || req.getServiceId() == null) {
            throw new ApiException("INVALID_REQUEST", "serviceId is required.", HttpStatus.BAD_REQUEST);
        }

        ServiceEntity svc = findService(req.getServiceId());
        UUID projectId = svc.getProjectId();
        if (req.getProjectId() != null && !projectId.toString().equals(req.getProjectId())) {
            throw new ApiException("PROJECT_ACCESS_DENIED",
                    "Service does not belong to the supplied project.", HttpStatus.FORBIDDEN);
        }
        authorization.requireOperational(projectId, ProjectAuthorizationService.currentUser());
        ServiceHealthSnapshot snapshot = clusterRuntime.getHealthSnapshot(svc.getId().toString());
        Instant observedAt = snapshot == null ? null : snapshot.observedAt();
        if (snapshot == null || !"KUBERNETES".equals(snapshot.source()) || snapshot.stale() || observedAt == null
                || observedAt.isBefore(Instant.now().minusSeconds(120))) {
            throw new ApiException("LIVE_HEALTH_UNAVAILABLE",
                    "A fresh Kubernetes health observation is required; no incident was created.",
                    HttpStatus.SERVICE_UNAVAILABLE);
        }
        if ("HEALTHY".equals(snapshot.status())) {
            throw new ApiException("NO_ACTIVE_FAILURE",
                    "The registered workload is currently healthy; no incident was created.",
                    HttpStatus.CONFLICT);
        }
        if (!Set.of("UNHEALTHY", "DEGRADED").contains(snapshot.status())) {
            throw new ApiException("LIVE_HEALTH_INCONCLUSIVE",
                    "The current Kubernetes observation does not confirm a failure; no incident was created.",
                    HttpStatus.CONFLICT);
        }

        String incNum = "INC-" + String.format("%03d", (incidentRepository.count() + 1));
        UUID incId = UUID.randomUUID();
        String failureType = "KUBERNETES_" + snapshot.status();
        String observedReason = snapshot.reason() == null ? "no additional Kubernetes reason" : snapshot.reason();
        String description = "Live Kubernetes observation for " + svc.getName() + " in namespace "
                + svc.getNamespace() + " reported " + snapshot.status() + " at " + observedAt
                + ": " + observedReason;

        IncidentEntity inc = new IncidentEntity(
                incId,
                incNum,
                svc.getProjectId(),
                svc.getId(),
                "OPERATOR",
                failureType,
                description,
                "INVESTIGATING"
        );
        incidentRepository.save(inc);

        AuditLogEntity audit = new AuditLogEntity(
                UUID.randomUUID(),
                incId,
                null,
                null,
                "INCIDENT_CREATED",
                "Incident Created: " + incNum,
                "Opened from fresh Kubernetes health observation at " + observedAt + " (" + snapshot.status() + ")"
        );
        auditLogRepository.save(audit);

        return ResponseEntity.ok(new IncidentDto.CreateIncidentResponse(incNum, "INVESTIGATING"));
    }

    @PostMapping("/incidents/{incidentId}/evidence")
    public ResponseEntity<IncidentDto.EvidenceResponse> collectEvidence(
            @PathVariable String incidentId,
            @RequestBody(required = false) Map<String, Object> req) {
        IncidentEntity inc = findIncident(incidentId);
        authorization.requireRead(inc.getProjectId(), ProjectAuthorizationService.currentUser());
        if (incidentService(inc) == null) {
            throw new ApiException("SERVICE_IDENTITY_UNAVAILABLE",
                    "The incident's service identity is unavailable.", HttpStatus.CONFLICT);
        }
        Map<String, Object> bundle = clusterRuntime.gatherEvidenceBundle(inc.getServiceId().toString());

        AuditLogEntity audit = new AuditLogEntity(
                UUID.randomUUID(),
                inc.getId(),
                null,
                null,
                "EVIDENCE_COLLECTED",
                "Evidence Collected",
                "Collected Kubernetes pod telemetry, events, container logs, and Prometheus metrics."
        );
        auditLogRepository.save(audit);

        return ResponseEntity.ok(new IncidentDto.EvidenceResponse(inc.getIncidentNumber(), bundle));
    }

    @PostMapping("/incidents/{incidentId}/diagnosis")
    public ResponseEntity<IncidentDto.DiagnosisResponse> requestDiagnosis(@PathVariable String incidentId) {
        IncidentEntity inc = findIncident(incidentId);
        authorization.requireOperational(inc.getProjectId(), ProjectAuthorizationService.currentUser());
        ServiceEntity svc = incidentService(inc);
        if (svc == null) {
            throw new ApiException("SERVICE_IDENTITY_UNAVAILABLE",
                    "The incident's service identity is unavailable.", HttpStatus.CONFLICT);
        }
        String svcName = svc.getName();

        Map<String, Object> evidence = clusterRuntime.gatherEvidenceBundle(inc.getServiceId().toString());
        Map<String, Object> incMap = Map.of(
                "id", inc.getIncidentNumber(),
                "service", svcName,
                "serviceId", inc.getServiceId().toString(),
                "description", inc.getDescription() != null ? inc.getDescription() : ""
        );

        // Call Python AI service with LangGraph workflow
        Map<String, Object> aiResult = aiClientService.requestDiagnosis(incMap, evidence);
        Map<String, Object> diagData = (Map<String, Object>) aiResult.get("diagnosis");

        String category = (String) diagData.getOrDefault("category", "CRASH_LOOP_BACKOFF");
        String summary = (String) diagData.getOrDefault("summary", "Container crashing repeatedly.");
        double confidence = ((Number) diagData.getOrDefault("confidence", 0.90)).doubleValue();
        List<String> refs = (List<String>) diagData.getOrDefault("evidenceReferences", List.of("kubernetes.pod.status"));
        String explanation = (String) diagData.getOrDefault("explanation", "Evidence points to container startup crash.");

        UUID diagId = UUID.randomUUID();
        String refsJson = "[]";
        try {
            refsJson = objectMapper.writeValueAsString(refs);
        } catch (Exception ignored) {}

        String modelUsed = (String) aiResult.getOrDefault("modelUsed", "unknown");
        Map<String, Object> aiRequest = new LinkedHashMap<>();
        aiRequest.put("incident", incMap);
        aiRequest.put("evidence", evidence);

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("modelUsed", modelUsed);
        metadata.put("agentTrace", aiResult.get("agentTrace"));
        metadata.put("securityFlags", aiResult.get("securityFlags"));
        metadata.put("aiRequest", aiRequest);
        metadata.put("aiResponse", aiResult);

        String metaJson = "{\"modelUsed\":\"" + modelUsed + "\"}";
        try {
            metaJson = objectMapper.writeValueAsString(metadata);
        } catch (Exception ignored) {}

        DiagnosisEntity d = new DiagnosisEntity(
                diagId,
                inc.getId(),
                category,
                summary,
                BigDecimal.valueOf(confidence),
                refsJson,
                explanation,
                metaJson
        );
        diagnosisRepository.save(d);

        inc.setStatus("DIAGNOSED");
        inc.setUpdatedAt(LocalDateTime.now());
        incidentRepository.save(inc);

        AuditLogEntity audit = new AuditLogEntity(
                UUID.randomUUID(),
                inc.getId(),
                null,
                null,
                "DIAGNOSIS_COMPLETED",
                "Diagnosis Completed: " + category + " [" + modelUsed + "]",
                summary + " (" + (int)(confidence * 100) + "% confidence)"
        );
        auditLogRepository.save(audit);

        IncidentDto.DiagnosisDetail detail = new IncidentDto.DiagnosisDetail(category, summary, confidence, refs, explanation, modelUsed);
        try {
            if (aiResult.get("agentTrace") != null) {
                detail.setAgentTrace(objectMapper.convertValue(aiResult.get("agentTrace"),
                        new TypeReference<List<IncidentDto.AgentTraceStep>>() {}));
            }
            if (aiResult.get("securityFlags") != null) {
                detail.setSecurityFlags(objectMapper.convertValue(aiResult.get("securityFlags"), IncidentDto.SecurityFlags.class));
            }
        } catch (Exception ignored) {}
        detail.setAiRequest(aiRequest);
        detail.setAiResponse(aiResult);
        return ResponseEntity.ok(new IncidentDto.DiagnosisResponse("diag-" + diagId.toString().substring(0, 8), inc.getIncidentNumber(), detail));
    }

    @PostMapping("/incidents/{incidentId}/recommendation")
    public ResponseEntity<IncidentDto.RecommendationResponse> generateRecommendation(@PathVariable String incidentId) {
        IncidentEntity inc = findIncident(incidentId);
        authorization.requireOperational(inc.getProjectId(), ProjectAuthorizationService.currentUser());
        if (incidentService(inc) == null) {
            throw new ApiException("SERVICE_IDENTITY_UNAVAILABLE",
                    "The incident's service identity is unavailable.", HttpStatus.CONFLICT);
        }
        DiagnosisEntity diag = diagnosisRepository.findByIncidentId(inc.getId()).orElse(null);

        // --- Step 1: Get AI's structured recommendation ---
        Map<String, Object> aiRecommendation = extractAiRecommendation(inc, diag);

        // --- Step 2: Normalize tool name ---
        String actionType = normalizeToolName(aiRecommendation);

        // --- Step 3: Build parameters from AI recommendation ---
        Map<String, Object> aiParams = (Map<String, Object>) aiRecommendation.get("parameters");
        Map<String, Object> params = aiParams != null ? new LinkedHashMap<>(aiParams) : new LinkedHashMap<>();

        // --- Step 4: Validate against Policy Engine ---
        PolicyEngine.PolicyResult policyResult = policyEngine.evaluatePolicy(actionType, params);

        // --- Step 5: Determine reason ---
        String reason = (String) aiRecommendation.getOrDefault("reason", "AI-recommended action after diagnosis and policy validation.");

        // --- Step 6: Create Action Entity ---
        UUID actionId = UUID.randomUUID();
        String paramsJson = "{}";
        try {
            paramsJson = objectMapper.writeValueAsString(params);
        } catch (Exception ignored) {}

        ActionEntity action = new ActionEntity(
                actionId,
                inc.getId(),
                diag != null ? diag.getId() : null,
                actionType,
                inc.getServiceId(),
                paramsJson,
                reason,
                "MEDIUM",
                true,
                "PENDING_APPROVAL",
                policyResult.getResult(),
                policyResult.getReason(),
                "Pod status returns to Running, readiness passes (1/1), and 0 restarts observed over 60s."
        );
        actionRepository.save(action);

        // --- Step 7: Create Approval request ---
        UUID approvalId = UUID.randomUUID();
        ApprovalEntity approval = new ApprovalEntity(approvalId, actionId, inc.getId());
        approvalRepository.save(approval);

        inc.setStatus("PENDING_APPROVAL");
        inc.setUpdatedAt(LocalDateTime.now());
        incidentRepository.save(inc);

        AuditLogEntity audit = new AuditLogEntity(
                UUID.randomUUID(),
                inc.getId(),
                actionId,
                null,
                "RECOMMENDATION_CREATED",
                "Recommendation Created: " + actionType,
                "Proposed " + actionType + "; Policy check: " + policyResult.getResult()
        );
        auditLogRepository.save(audit);

        // --- Step 8: Return recommendation response ---
        IncidentDto.ActionProposal proposal = new IncidentDto.ActionProposal(actionType, inc.getServiceId().toString(), "MEDIUM", true, reason);
        return ResponseEntity.ok(new IncidentDto.RecommendationResponse("action-" + actionId, proposal));
    }

    /** Extract the AI's structured recommendation from the diagnosis and AI service output. */
    private Map<String, Object> extractAiRecommendation(IncidentEntity inc, DiagnosisEntity diag) {
        // Try to get recommendation from diagnosis model metadata first
        if (diag != null && diag.getModelMetadata() != null) {
            try {
                Map<String, Object> meta = objectMapper.readValue(diag.getModelMetadata(), new TypeReference<Map<String, Object>>() {});
                if (meta.containsKey("recommendation")) {
                    Object rec = meta.get("recommendation");
                    if (rec instanceof Map) {
                        return (Map<String, Object>) rec;
                    }
                }
            } catch (Exception e) {
                log.warn("[IncidentController] Failed to parse modelMetadata recommendation: {}", e.getMessage());
            }
        }

        // Fallback: call the AI service fresh to get a structured recommendation
        try {
            Map<String, Object> evidence = clusterRuntime.gatherEvidenceBundle(inc.getServiceId().toString());
            Map<String, Object> incMap = Map.of(
                    "id", inc.getIncidentNumber(),
                    "service", inc.getServiceId().toString(),
                    "serviceId", inc.getServiceId().toString(),
                    "description", inc.getDescription() != null ? inc.getDescription() : ""
            );
            Map<String, Object> aiResult = aiClientService.requestDiagnosis(incMap, evidence);
            if (aiResult != null && aiResult.containsKey("recommendation")) {
                Object rec = aiResult.get("recommendation");
                if (rec instanceof Map) {
                    return (Map<String, Object>) rec;
                }
            }
            // Also check top-level tool/parameters/reason
            if (aiResult != null) {
                Map<String, Object> topL1 = new LinkedHashMap<>();
                if (aiResult.containsKey("tool")) topL1.put("tool", aiResult.get("tool"));
                if (aiResult.containsKey("parameters")) topL1.put("parameters", aiResult.get("parameters"));
                if (aiResult.containsKey("reason")) topL1.put("reason", aiResult.get("reason"));
                if (!topL1.isEmpty()) return topL1;
            }
        } catch (Exception e) {
            log.warn("[IncidentController] AI service unavailable during recommendation extraction: {}", e.getMessage());
        }

        throw new ApiException("AI_NO_SAFE_RECOMMENDATION",
                "The AI provider did not return a valid evidence-backed action. No action or approval was created.",
                HttpStatus.SERVICE_UNAVAILABLE);
    }

    /** Normalize the AI tool name to the allow-listed set. */
    private String normalizeToolName(Map<String, Object> aiRecommendation) {
        Object rawTool = aiRecommendation.get("tool");
        if (!(rawTool instanceof String toolValue) || toolValue.isBlank()) {
            throw invalidAiRecommendation();
        }

        String tool = toolValue.trim().toUpperCase(Locale.ROOT);

        // Normalize: strip _SERVICE, _DEPLOYMENT suffixes and compare
        String normalized = tool.replace("_SERVICE", "").replace("_DEPLOYMENT", "");

        if ("SCALE".equals(normalized) || "RESTART".equals(normalized) || "ROLLBACK".equals(normalized)) {
            return normalized;
        }

        // Model output is untrusted input; never turn an unknown operation into a mutation.
        log.warn("[IncidentController] AI proposed an unsupported action; recommendation rejected");
        throw invalidAiRecommendation();
    }

    private ApiException invalidAiRecommendation() {
        return new ApiException(
                "AI_INVALID_RECOMMENDATION",
                "The AI returned an unsupported action recommendation.",
                HttpStatus.BAD_GATEWAY);
    }

    @GetMapping("/incidents/{incidentId}/audit")
    public ResponseEntity<IncidentDto.AuditResponse> getAudit(@PathVariable String incidentId) {
        IncidentEntity inc = findIncident(incidentId);
        authorization.requireRead(inc.getProjectId(), ProjectAuthorizationService.currentUser());
        List<AuditLogEntity> logs = auditLogRepository.findByIncidentIdOrderByCreatedAtAsc(inc.getId());

        List<IncidentDto.AuditEventDto> events = logs.stream().map(l -> new IncidentDto.AuditEventDto(
                l.getId().toString(),
                DateTimeFormatter.ISO_INSTANT.format(l.getCreatedAt().atZone(java.time.ZoneId.systemDefault()).toInstant()),
                l.getLabel(),
                l.getDetail()
        )).collect(Collectors.toList());

        return ResponseEntity.ok(new IncidentDto.AuditResponse(events));
    }

    /** Returns only a service bound to the incident's own project; never another project's row. */
    private ServiceEntity incidentService(IncidentEntity incident) {
        return serviceRepository.findById(incident.getServiceId())
                .filter(service -> incident.getProjectId().equals(service.getProjectId()))
                .orElse(null);
    }

    private IncidentEntity findIncident(String identifier) {
        if (identifier.toUpperCase().startsWith("INC-")) {
            return incidentRepository.findByIncidentNumber(identifier.toUpperCase())
                    .orElseThrow(() -> new ApiException("NOT_FOUND", "Incident not found: " + identifier, HttpStatus.NOT_FOUND));
        }
        try {
            UUID id = UUID.fromString(identifier);
            return incidentRepository.findById(id)
                    .orElseThrow(() -> new ApiException("NOT_FOUND", "Incident not found: " + identifier, HttpStatus.NOT_FOUND));
        } catch (IllegalArgumentException e) {
            return incidentRepository.findByIncidentNumber(identifier.toUpperCase())
                    .orElseThrow(() -> new ApiException("NOT_FOUND", "Incident not found: " + identifier, HttpStatus.NOT_FOUND));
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

    private UUID parseUuid(String str) {
        try {
            return UUID.fromString(str);
        } catch (IllegalArgumentException e) {
            throw new ApiException("NOT_FOUND", "Invalid ID: " + str, HttpStatus.NOT_FOUND);
        }
    }
}
