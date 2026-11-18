package com.orbit.backend.controller;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.orbit.backend.dto.ApiException;
import com.orbit.backend.dto.IncidentDto;
import com.orbit.backend.model.*;
import com.orbit.backend.repository.*;
import com.orbit.backend.service.AiClientService;
import com.orbit.backend.service.ClusterRuntimeService;
import com.orbit.backend.service.PolicyEngine;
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

    private final IncidentRepository incidentRepository;
    private final ServiceRepository serviceRepository;
    private final ProjectRepository projectRepository;
    private final DiagnosisRepository diagnosisRepository;
    private final ActionRepository actionRepository;
    private final ApprovalRepository approvalRepository;
    private final AuditLogRepository auditLogRepository;
    private final ClusterRuntimeService clusterRuntimeService;
    private final AiClientService aiClientService;
    private final PolicyEngine policyEngine;
    private final ObjectMapper objectMapper;

    public IncidentController(
            IncidentRepository incidentRepository,
            ServiceRepository serviceRepository,
            ProjectRepository projectRepository,
            DiagnosisRepository diagnosisRepository,
            ActionRepository actionRepository,
            ApprovalRepository approvalRepository,
            AuditLogRepository auditLogRepository,
            ClusterRuntimeService clusterRuntimeService,
            AiClientService aiClientService,
            PolicyEngine policyEngine,
            ObjectMapper objectMapper) {
        this.incidentRepository = incidentRepository;
        this.serviceRepository = serviceRepository;
        this.projectRepository = projectRepository;
        this.diagnosisRepository = diagnosisRepository;
        this.actionRepository = actionRepository;
        this.approvalRepository = approvalRepository;
        this.auditLogRepository = auditLogRepository;
        this.clusterRuntimeService = clusterRuntimeService;
        this.aiClientService = aiClientService;
        this.policyEngine = policyEngine;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/projects/{projectId}/incidents")
    public ResponseEntity<IncidentDto.IncidentListResponse> listIncidents(@PathVariable String projectId) {
        UUID pId = parseUuid(projectId);
        List<IncidentEntity> incidents = incidentRepository.findByProjectIdOrderByCreatedAtDesc(pId);
        if (incidents.isEmpty()) {
            incidents = incidentRepository.findAll();
        }

        List<IncidentDto.IncidentSummary> summaries = incidents.stream().map(inc -> {
            ServiceEntity svc = serviceRepository.findById(inc.getServiceId()).orElse(null);
            String svcName = (svc != null) ? svc.getName() : "orders";
            String namespace = (svc != null) ? svc.getNamespace() : "orbit-demo";
            return new IncidentDto.IncidentSummary(
                    inc.getIncidentNumber(),
                    inc.getServiceId().toString(),
                    svcName,
                    namespace,
                    inc.getFailureType() != null ? inc.getFailureType() : "CrashLoopBackOff",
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
        ServiceEntity svc = serviceRepository.findById(inc.getServiceId()).orElse(null);
        String svcName = (svc != null) ? svc.getName() : "orders";
        String namespace = (svc != null) ? svc.getNamespace() : "orbit-demo";

        IncidentDto.FullIncidentDto dto = new IncidentDto.FullIncidentDto();
        dto.setId(inc.getIncidentNumber());
        dto.setServiceId(inc.getServiceId().toString());
        dto.setServiceName(svcName);
        dto.setNamespace(namespace);
        dto.setFailureType(inc.getFailureType() != null ? inc.getFailureType() : "CrashLoopBackOff");
        dto.setSource(inc.getSource());
        dto.setStatus(inc.getStatus());
        dto.setCreatedAt(DateTimeFormatter.ISO_INSTANT.format(inc.getCreatedAt().atZone(java.time.ZoneId.systemDefault()).toInstant()));
        dto.setOutcome(inc.getOutcome());
        dto.setDescription(inc.getDescription());

        // Embedded Evidence
        dto.setEvidence(clusterRuntimeService.gatherEvidenceBundle(inc.getServiceId().toString()));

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
                    "action-" + a.getId().toString().substring(0, 8),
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
                        "app-" + app.getId().toString().substring(0, 8),
                        "action-" + a.getId().toString().substring(0, 8),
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

        // Embedded Verification
        if ("RESOLVED".equalsIgnoreCase(inc.getStatus()) || "VERIFIED".equalsIgnoreCase(inc.getStatus()) || "FAILED".equalsIgnoreCase(inc.getStatus())) {
            Map<String, Object> ver = clusterRuntimeService.verifyAction(inc.getServiceId().toString());
            dto.setVerification(new IncidentDto.VerificationDto(
                    (String) ver.get("verificationId"),
                    (String) ver.get("status"),
                    (Map<String, String>) ver.get("checks"),
                    "action-default",
                    DateTimeFormatter.ISO_INSTANT.format(Instant.now().minusSeconds(10)),
                    DateTimeFormatter.ISO_INSTANT.format(Instant.now())
            ));
        }

        return ResponseEntity.ok(dto);
    }

    @PostMapping("/incidents")
    public ResponseEntity<IncidentDto.CreateIncidentResponse> createIncident(@RequestBody IncidentDto.CreateIncidentRequest req) {
        if (req.getServiceId() == null) {
            throw new ApiException("INVALID_REQUEST", "serviceId is required.", HttpStatus.BAD_REQUEST);
        }

        ServiceEntity svc = findService(req.getServiceId());
        String incNum = "INC-" + String.format("%03d", (incidentRepository.count() + 1));
        UUID incId = UUID.randomUUID();

        // Infer failure type from description
        Map<String, Object> parsed = aiClientService.parseIntent(req.getDescription() != null ? req.getDescription() : svc.getName() + " unhealthy");
        String failureType = (String) parsed.getOrDefault("failureType", "CrashLoopBackOff");

        IncidentEntity inc = new IncidentEntity(
                incId,
                incNum,
                svc.getProjectId(),
                svc.getId(),
                req.getSource() != null ? req.getSource() : "OPERATOR",
                failureType,
                req.getDescription() != null ? req.getDescription() : "Incident investigation for " + svc.getName(),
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
                "Opened investigation for service " + svc.getName()
        );
        auditLogRepository.save(audit);

        return ResponseEntity.ok(new IncidentDto.CreateIncidentResponse(incNum, "INVESTIGATING"));
    }

    @PostMapping("/incidents/{incidentId}/evidence")
    public ResponseEntity<IncidentDto.EvidenceResponse> collectEvidence(
            @PathVariable String incidentId,
            @RequestBody(required = false) Map<String, Object> req) {
        IncidentEntity inc = findIncident(incidentId);
        Map<String, Object> bundle = clusterRuntimeService.gatherEvidenceBundle(inc.getServiceId().toString());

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
        ServiceEntity svc = serviceRepository.findById(inc.getServiceId()).orElse(null);
        String svcName = (svc != null) ? svc.getName() : "orders";

        Map<String, Object> evidence = clusterRuntimeService.gatherEvidenceBundle(inc.getServiceId().toString());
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
        DiagnosisEntity diag = diagnosisRepository.findByIncidentId(inc.getId()).orElse(null);

        String category = (diag != null) ? diag.getCategory() : "CRASH_LOOP_BACKOFF";
        String actionType = "ROLLBACK";
        Map<String, Object> params = new HashMap<>();

        if ("OOM_KILLED".equalsIgnoreCase(category) || "HIGH_LATENCY".equalsIgnoreCase(category)) {
            actionType = "SCALE";
            params.put("replicas", 3);
        } else if ("IMAGE_PULL_BACKOFF".equalsIgnoreCase(category)) {
            actionType = "ROLLBACK";
            params.put("targetRevision", 1);
        } else {
            actionType = "ROLLBACK";
            params.put("targetRevision", 1);
        }

        // Run deterministic Policy Engine
        PolicyEngine.PolicyResult policyResult = policyEngine.evaluatePolicy(actionType, params);

        UUID actionId = UUID.randomUUID();
        String paramsJson = "{}";
        try {
            paramsJson = objectMapper.writeValueAsString(params);
        } catch (Exception ignored) {}

        String reason = "Action is supported by diagnosis and allow-listed for safe automated remediation.";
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

        // Create Approval request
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

        IncidentDto.ActionProposal proposal = new IncidentDto.ActionProposal(actionType, inc.getServiceId().toString(), "MEDIUM", true, reason);
        return ResponseEntity.ok(new IncidentDto.RecommendationResponse("action-" + actionId.toString().substring(0, 8), proposal));
    }

    @GetMapping("/incidents/{incidentId}/audit")
    public ResponseEntity<IncidentDto.AuditResponse> getAudit(@PathVariable String incidentId) {
        IncidentEntity inc = findIncident(incidentId);
        List<AuditLogEntity> logs = auditLogRepository.findByIncidentIdOrderByCreatedAtAsc(inc.getId());

        List<IncidentDto.AuditEventDto> events = logs.stream().map(l -> new IncidentDto.AuditEventDto(
                l.getId().toString(),
                DateTimeFormatter.ISO_INSTANT.format(l.getCreatedAt().atZone(java.time.ZoneId.systemDefault()).toInstant()),
                l.getLabel(),
                l.getDetail()
        )).collect(Collectors.toList());

        return ResponseEntity.ok(new IncidentDto.AuditResponse(events));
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
