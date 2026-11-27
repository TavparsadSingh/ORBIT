package com.orbit.backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.orbit.backend.dto.ApiException;
import com.orbit.backend.model.ClusterTargetEntity;
import com.orbit.backend.repository.ClusterTargetRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Pattern;

/** Validation and persistence rules for project-scoped cluster targets and workload selectors. */
@Service
public class ClusterTargetService {

    static final Pattern CREDENTIAL_REF = Pattern.compile("[a-z0-9][a-z0-9-]{0,31}");
    static final Pattern NAMESPACE = Pattern.compile("[a-z0-9]([-a-z0-9]*[a-z0-9])?");
    static final Pattern WORKLOAD_NAME = Pattern.compile(
            "[a-z0-9]([-a-z0-9.]*[a-z0-9])?");
    private static final Pattern LABEL_NAME = Pattern.compile(
            "[A-Za-z0-9]([-A-Za-z0-9_.]*[A-Za-z0-9])?");
    private static final Pattern LABEL_VALUE = Pattern.compile(
            "([A-Za-z0-9]([-A-Za-z0-9_.]*[A-Za-z0-9])?)?");
    private static final Pattern DNS_SUBDOMAIN = Pattern.compile(
            "[a-z0-9]([-a-z0-9.]*[a-z0-9])?");

    private final ClusterTargetRepository targetRepository;
    private final KubeconfigResolver kubeconfigResolver;
    private final ObjectMapper objectMapper;

    public ClusterTargetService(ClusterTargetRepository targetRepository,
                                KubeconfigResolver kubeconfigResolver,
                                ObjectMapper objectMapper) {
        this.targetRepository = targetRepository;
        this.kubeconfigResolver = kubeconfigResolver;
        this.objectMapper = objectMapper;
    }

    public ClusterTargetEntity create(UUID projectId, String name, String contextName,
                                      String credentialRef, List<String> allowedNamespaces) {
        TargetFields fields = validateFields(name, contextName, credentialRef, allowedNamespaces, true);
        ClusterTargetEntity target = new ClusterTargetEntity(
                UUID.randomUUID(), projectId, fields.name(), fields.contextName(), fields.credentialRef(),
                serializeNamespaces(fields.namespaces()), true);
        return targetRepository.save(target);
    }

    public ClusterTargetEntity update(ClusterTargetEntity target, String name, String contextName,
                                      String credentialRef, List<String> allowedNamespaces,
                                      boolean enabled) {
        TargetFields fields = validateFields(name, contextName, credentialRef, allowedNamespaces, enabled);
        target.setName(fields.name());
        target.setContextName(fields.contextName());
        target.setCredentialRef(fields.credentialRef());
        target.setAllowedNamespacesJson(serializeNamespaces(fields.namespaces()));
        target.setEnabled(enabled);
        target.setUpdatedAt(java.time.LocalDateTime.now());
        return targetRepository.save(target);
    }

    /** Validates syntax always; file/context/plugin checks only when enabling. */
    public TargetFields validateFields(String name, String contextName, String credentialRef,
                                       List<String> allowedNamespaces, boolean enabled) {
        String normalizedName = requireText(name, "target name", 120);
        String normalizedContext = requireText(contextName, "context name", 253);
        if (!normalizedContext.matches("[^\\s\\p{Cntrl}]{1,253}")) {
            throw invalid("context name is invalid");
        }
        if (credentialRef == null || !CREDENTIAL_REF.matcher(credentialRef).matches()) {
            throw invalid("credential reference is invalid");
        }
        List<String> namespaces = normalizeNamespaces(allowedNamespaces);
        if (enabled) {
            kubeconfigResolver.validate(credentialRef, normalizedContext);
        }
        return new TargetFields(normalizedName, normalizedContext, credentialRef, namespaces);
    }

    public List<String> parseNamespaces(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            JsonNode root = objectMapper.reader()
                    .with(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .readTree(json);
            if (root == null || !root.isArray()) throw invalid("allowed namespaces are invalid");
            List<String> values = new ArrayList<>();
            for (JsonNode item : root) {
                if (!item.isTextual()) throw invalid("allowed namespaces are invalid");
                values.add(item.asText());
            }
            return normalizeNamespaces(values);
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw invalid("allowed namespaces are invalid");
        }
    }

    public String serializeNamespaces(List<String> namespaces) {
        List<String> normalized = normalizeNamespaces(namespaces);
        try {
            return objectMapper.writeValueAsString(normalized);
        } catch (Exception e) {
            throw new IllegalStateException("Unable to serialize allowed namespaces", e);
        }
    }

    public static List<String> normalizeNamespaces(List<String> namespaces) {
        if (namespaces == null || namespaces.isEmpty()) {
            throw invalid("at least one allowed namespace is required");
        }
        TreeMap<String, Boolean> unique = new TreeMap<>();
        for (String namespace : namespaces) {
            if (namespace == null) throw invalid("namespace is invalid");
            String value = namespace.trim();
            if (value.length() < 1 || value.length() > 63 || !NAMESPACE.matcher(value).matches()) {
                throw invalid("namespace is not a valid Kubernetes DNS label");
            }
            unique.put(value, Boolean.TRUE);
        }
        return List.copyOf(unique.keySet());
    }

    public static void requireNamespaceAllowed(List<String> allowed, String namespace) {
        String value = requireNamespace(namespace);
        if (allowed == null || !allowed.contains(value)) {
            throw new ApiException("TARGET_NAMESPACE_DENIED",
                    "Namespace is not allowed by the selected cluster target.", HttpStatus.FORBIDDEN);
        }
    }

    public static String requireNamespace(String namespace) {
        if (namespace == null) throw invalid("namespace is required");
        String value = namespace.trim();
        if (value.length() < 1 || value.length() > 63 || !NAMESPACE.matcher(value).matches()) {
            throw invalid("namespace is not a valid Kubernetes DNS label");
        }
        return value;
    }

    public static String requireWorkloadName(String workloadName) {
        if (workloadName == null) throw invalid("workload name is required");
        String value = workloadName.trim();
        if (value.length() < 1 || value.length() > 253 || !WORKLOAD_NAME.matcher(value).matches()
                || value.contains("..")) {
            throw invalid("workload name is not a valid Kubernetes DNS subdomain");
        }
        return value;
    }

    public static String requireWorkloadKind(String workloadKind) {
        if (workloadKind == null || !"Deployment".equals(workloadKind.trim())) {
            throw new ApiException("UNSUPPORTED_WORKLOAD",
                    "Only Kubernetes Deployment workloads are supported.", HttpStatus.BAD_REQUEST);
        }
        return "Deployment";
    }

    /** Requires a plain matchLabels map with 1–32 valid Kubernetes label pairs. */
    public static Map<String, String> validateSelector(Map<String, String> selector) {
        if (selector == null || selector.isEmpty() || selector.size() > 32) {
            throw invalid("selector must contain between 1 and 32 matchLabels pairs");
        }
        TreeMap<String, String> sorted = new TreeMap<>();
        for (Map.Entry<String, String> entry : selector.entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue();
            if (!validLabelKey(key)) {
                throw invalid("selector contains an invalid label key");
            }
            if (value == null || value.length() > 63 || !LABEL_VALUE.matcher(value).matches()) {
                throw invalid("selector contains an invalid label value");
            }
            sorted.put(key, value);
        }
        return Map.copyOf(sorted);
    }

    public String serializeSelector(Map<String, String> selector) {
        Map<String, String> normalized = validateSelector(selector);
        try {
            return objectMapper.writeValueAsString(new TreeMap<>(normalized));
        } catch (Exception e) {
            throw new IllegalStateException("Unable to serialize selector", e);
        }
    }

    public Map<String, String> parseSelector(String json) {
        if (json == null || json.isBlank()) return Map.of();
        try {
            JsonNode root = objectMapper.reader()
                    .with(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .readTree(json);
            if (root == null || !root.isObject()) throw invalid("selector is invalid");
            Map<String, String> values = new LinkedHashMap<>();
            root.fields().forEachRemaining(entry -> {
                if (!entry.getValue().isTextual()) throw invalid("selector is invalid");
                values.put(entry.getKey(), entry.getValue().asText());
            });
            return validateSelector(values);
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw invalid("selector is invalid");
        }
    }

    /** Builds the exact runtime identity for a persisted service/target pair. */
    public ClusterRuntime.WorkloadRegistration registrationFor(
            com.orbit.backend.model.ServiceEntity service, ClusterTargetEntity target) {
        if (service == null || target == null) {
            throw invalid("service target identity is unavailable");
        }
        List<String> namespaces = parseNamespaces(target.getAllowedNamespacesJson());
        ClusterTargetService.requireNamespaceAllowed(namespaces, service.getNamespace());
        Map<String, String> selector = parseSelector(service.getSelectorJson());
        return new ClusterRuntime.WorkloadRegistration(
                service.getId().toString(), service.getName(), target.getId().toString(),
                target.getContextName(), target.getCredentialRef(), java.util.Set.copyOf(namespaces),
                service.getNamespace(), service.getWorkloadKind(), service.getWorkloadName(),
                selector, null, 0);
    }

    public static boolean validLabelKey(String key) {
        if (key == null || key.isBlank()) return false;
        String name = key;
        int slash = key.indexOf('/');
        if (slash >= 0) {
            String prefix = key.substring(0, slash);
            name = key.substring(slash + 1);
            if (prefix.length() < 1 || prefix.length() > 253 || !DNS_SUBDOMAIN.matcher(prefix).matches()) {
                return false;
            }
        }
        return name.length() >= 1 && name.length() <= 63 && LABEL_NAME.matcher(name).matches();
    }

    private static String requireText(String value, String field, int max) {
        if (value == null) throw invalid(field + " is required");
        String trimmed = value.trim();
        if (trimmed.isEmpty() || trimmed.length() > max) {
            throw invalid(field + " is invalid");
        }
        return trimmed;
    }

    private static ApiException invalid(String message) {
        return new ApiException("INVALID_PARAMETERS", message, HttpStatus.BAD_REQUEST);
    }

    public record TargetFields(String name, String contextName, String credentialRef,
                               List<String> namespaces) { }
}
