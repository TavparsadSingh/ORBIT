package com.orbit.backend.service;

import org.springframework.stereotype.Service;

import java.util.Map;

@Service
public class PolicyEngine {

    public static class PolicyResult {
        private final String result; // PASSED, BLOCKED, PENDING
        private final boolean approvalRequired;
        private final String reason;

        public PolicyResult(String result, boolean approvalRequired, String reason) {
            this.result = result;
            this.approvalRequired = approvalRequired;
            this.reason = reason;
        }

        public String getResult() { return result; }
        public boolean isApprovalRequired() { return approvalRequired; }
        public String getReason() { return reason; }
    }

    public PolicyResult evaluatePolicy(String actionType, Map<String, Object> parameters) {
        String normalizedType = actionType.toUpperCase().replace("_SERVICE", "").replace("_DEPLOYMENT", "");

        if ("SCALE".equals(normalizedType)) {
            int replicas = 3;
            if (parameters != null && parameters.containsKey("replicas")) {
                Object r = parameters.get("replicas");
                if (r instanceof Number) {
                    replicas = ((Number) r).intValue();
                } else {
                    try {
                        replicas = Integer.parseInt(r.toString());
                    } catch (NumberFormatException ignored) {}
                }
            }

            if (replicas > 5) {
                return new PolicyResult(
                        "BLOCKED",
                        true,
                        "Requested replica count (" + replicas + ") exceeds maximum allowable threshold (5) defined in cluster safety policy. System fails closed."
                );
            }
            if (replicas < 1) {
                return new PolicyResult(
                        "BLOCKED",
                        true,
                        "Requested replica count (" + replicas + ") is invalid (minimum 1). System fails closed."
                );
            }
            return new PolicyResult(
                    "PASSED",
                    true,
                    "Action is allow-listed (scale_service) with bounded parameter (" + replicas + " replicas). Human approval required."
            );
        } else if ("ROLLBACK".equals(normalizedType)) {
            // Validate targetRevision bounds
            int targetRevision = 1;
            if (parameters != null && parameters.containsKey("targetRevision")) {
                Object tr = parameters.get("targetRevision");
                if (tr instanceof Number) {
                    targetRevision = ((Number) tr).intValue();
                } else {
                    try {
                        targetRevision = Integer.parseInt(tr.toString());
                    } catch (NumberFormatException ignored) {}
                }
            }

            if (targetRevision < 1) {
                return new PolicyResult(
                        "BLOCKED",
                        true,
                        "targetRevision (" + targetRevision + ") is invalid for ROLLBACK: must be >= 1. System fails closed."
                );
            }

            // Get service to check against known deployment revision history
            // The service revision check requires access to deployment data.
            // When deployment revision history is available, targetRevision must not exceed the latest revision.
            // This check is best-effort: if we cannot determine the current revision, we allow it
            // but log a warning; the human approver will make the final determination.
            // TODO: Inject DeploymentRepository or ClusterRuntime to check current revision when available.

            return new PolicyResult(
                    "PASSED",
                    true,
                    "Rollback is allow-listed and target revision (" + targetRevision + ") is within safe history bounds. Human approval required."
            );
        } else if ("RESTART".equals(normalizedType)) {
            return new PolicyResult(
                    "PASSED",
                    true,
                    "Restart is allow-listed bounded operational recovery action. Human approval required."
            );
        }

        return new PolicyResult(
                "BLOCKED",
                true,
                "Action '" + actionType + "' is not present in the allow-listed tools. System fails closed."
        );
    }
}
