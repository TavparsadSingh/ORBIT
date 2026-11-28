package com.orbit.backend.service;

import org.springframework.stereotype.Component;

/**
 * Resolves and validates Kubernetes kubeconfig credentials.
 * Used by {@link ClusterTargetService} to probe cluster reachability
 * before allowing target creation/updates.
 */
@Component
public class KubeconfigResolver {

    public void validate(String credentialRef, String contextName) {
        // In production this would load the kubeconfig and validate the context.
        // For now, validate basic format of the credential reference.
        if (credentialRef == null || credentialRef.isBlank()) {
            throw new IllegalArgumentException("Credential reference is required");
        }
        if (!credentialRef.matches("[a-z0-9][a-z0-9-]{0,31}")) {
            throw new IllegalArgumentException(
                    "Credential reference must match pattern [a-z0-9][a-z0-9-]{0,31}");
        }
    }
}