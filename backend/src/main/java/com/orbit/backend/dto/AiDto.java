package com.orbit.backend.dto;

import java.util.List;
import java.util.Map;

public class AiDto {

    public static class ProviderInfo {
        private String id;
        private String displayName;
        private String model;
        private boolean enabled;
        private boolean isDefault;

        public ProviderInfo() {}

        public ProviderInfo(String id, String displayName, String model, boolean enabled, boolean isDefault) {
            this.id = id;
            this.displayName = displayName;
            this.model = model;
            this.enabled = enabled;
            this.isDefault = isDefault;
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }

        public String getDisplayName() { return displayName; }
        public void setDisplayName(String displayName) { this.displayName = displayName; }

        public String getModel() { return model; }
        public void setModel(String model) { this.model = model; }

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }

        public boolean isDefault() { return isDefault; }
        public void setDefault(boolean isDefault) { this.isDefault = isDefault; }
    }

    public static class ProvidersResponse {
        private List<ProviderInfo> providers;
        private String defaultProvider;

        public ProvidersResponse() {}

        public ProvidersResponse(List<ProviderInfo> providers, String defaultProvider) {
            this.providers = providers;
            this.defaultProvider = defaultProvider;
        }

        public List<ProviderInfo> getProviders() { return providers; }
        public void setProviders(List<ProviderInfo> providers) { this.providers = providers; }

        public String getDefaultProvider() { return defaultProvider; }
        public void setDefaultProvider(String defaultProvider) { this.defaultProvider = defaultProvider; }
    }

    public static class AgentChatRequest {
        private String serviceId;
        private String providerId;
        private String conversationId;
        private String message;

        public AgentChatRequest() {}

        public AgentChatRequest(String serviceId, String providerId, String conversationId, String message) {
            this.serviceId = serviceId;
            this.providerId = providerId;
            this.conversationId = conversationId;
            this.message = message;
        }

        public String getServiceId() { return serviceId; }
        public void setServiceId(String serviceId) { this.serviceId = serviceId; }

        public String getProviderId() { return providerId; }
        public void setProviderId(String providerId) { this.providerId = providerId; }

        public String getConversationId() { return conversationId; }
        public void setConversationId(String conversationId) { this.conversationId = conversationId; }

        public String getMessage() { return message; }
        public void setMessage(String message) { this.message = message; }
    }

    public static class EvidenceSummary {
        private String source;
        private String status;
        private String observedAt;
        private boolean stale;
        private String reason;

        public EvidenceSummary() {}

        public EvidenceSummary(String source, String status, String observedAt, boolean stale, String reason) {
            this.source = source;
            this.status = status;
            this.observedAt = observedAt;
            this.stale = stale;
            this.reason = reason;
        }

        public String getSource() { return source; }
        public void setSource(String source) { this.source = source; }

        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }

        public String getObservedAt() { return observedAt; }
        public void setObservedAt(String observedAt) { this.observedAt = observedAt; }

        public boolean isStale() { return stale; }
        public void setStale(boolean stale) { this.stale = stale; }

        public String getReason() { return reason; }
        public void setReason(String reason) { this.reason = reason; }
    }

    public static class ActionProposal {
        private String actionType;
        private Map<String, Object> parameters;
        private String reason;

        public ActionProposal() {}

        public ActionProposal(String actionType, Map<String, Object> parameters, String reason) {
            this.actionType = actionType;
            this.parameters = parameters;
            this.reason = reason;
        }

        public String getActionType() { return actionType; }
        public void setActionType(String actionType) { this.actionType = actionType; }

        public Map<String, Object> getParameters() { return parameters; }
        public void setParameters(Map<String, Object> parameters) { this.parameters = parameters; }

        public String getReason() { return reason; }
        public void setReason(String reason) { this.reason = reason; }
    }

    public static class AgentChatResponse {
        private String conversationId;
        private String providerId;
        private String model;
        private String answer;
        private EvidenceSummary evidence;
        private ActionProposal proposal;

        public AgentChatResponse() {}

        public AgentChatResponse(
                String conversationId,
                String providerId,
                String model,
                String answer,
                EvidenceSummary evidence,
                ActionProposal proposal) {
            this.conversationId = conversationId;
            this.providerId = providerId;
            this.model = model;
            this.answer = answer;
            this.evidence = evidence;
            this.proposal = proposal;
        }

        public String getConversationId() { return conversationId; }
        public void setConversationId(String conversationId) { this.conversationId = conversationId; }

        public String getProviderId() { return providerId; }
        public void setProviderId(String providerId) { this.providerId = providerId; }

        public String getModel() { return model; }
        public void setModel(String model) { this.model = model; }

        public String getAnswer() { return answer; }
        public void setAnswer(String answer) { this.answer = answer; }

        public EvidenceSummary getEvidence() { return evidence; }
        public void setEvidence(EvidenceSummary evidence) { this.evidence = evidence; }

        public ActionProposal getProposal() { return proposal; }
        public void setProposal(ActionProposal proposal) { this.proposal = proposal; }
    }
}
