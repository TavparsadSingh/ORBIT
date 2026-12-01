# Agent Chat Panel Implementation Plan - Gate 3

## Overview
Build a conversational "Ask Orbit" panel that can discuss a selected registered service and its observed evidence, integrated with real backend endpoints.

## Implementation Steps

### 1. Add API Types (`frontend/src/services/api/types.ts`)
- `AiProvider` - provider info: id, displayName, configured, model, local
- `ProvidersResponse` - {providers: AiProvider[], selectedProviderId: string | null}
- `ChatRequest` - {serviceId, providerId, conversationId?, message}
- `ChatEvidence` - {source, status, observedAt, stale, reason}
- `ChatProposal` - {actionType, parameters, reason}
- `ChatResponse` - {conversationId, providerId, model, answer, evidence: ChatEvidence, proposal?: ChatProposal | null}

### 2. Extend OrbitApi Interface (`frontend/src/services/api/orbitApi.ts`)
- `getProviders(): Promise<ProvidersResponse>`
- `chatWithAgent(req: ChatRequest): Promise<ChatResponse>`

### 3. Implement HTTP API Methods (`frontend/src/services/api/httpApi.ts`)
- GET `/ai/providers`
- POST `/agent/chat`

### 4. Create Agent Chat Components
- `frontend/src/components/agent/AgentChatPanel.tsx` - main chat panel
- `frontend/src/components/agent/ChatMessage.tsx` - individual message
- `frontend/src/components/agent/ProviderSelector.tsx` - provider selection dropdown
- `frontend/src/components/agent/ChatEvidenceDisplay.tsx` - evidence display
- `frontend/src/components/agent/ChatProposalDisplay.tsx` - proposal display (labeled as proposal, not executed)
- `frontend/src/components/agent/index.ts` - exports

### 5. Integrate into ServiceDetailsPage
- Add "Ask Orbit" button/section to ServiceDetailsPage
- Show provider selector (only configured providers)
- Show chat panel with loading, error, empty, timeout states
- Render provider/model, evidence source/time, stale/unavailable state, errors clearly
- Label proposals as proposals, no direct mutation button

### 6. Add Frontend Tests
- Provider loading/selection tests
- Successful multi-turn chat tests
- Errors/offline behavior tests
- Confirmation that chat does NOT invoke incident/action/approval mutation APIs

### 7. Verify
- Run `npm test`
- Run `npm run build`
- Run `npm run lint`

## API Contract (from Fast-track Plan)

### GET /api/v1/ai/providers
Response:
```json
{
  "providers": [
    {"id": "ollama", "displayName": "Ollama (local)", "configured": true, "model": "llama3.1", "local": true},
    {"id": "openai", "displayName": "OpenAI API", "configured": false, "model": "gpt-4o", "local": false}
  ],
  "selectedProviderId": "ollama"
}
```

### POST /api/v1/agent/chat
Request:
```json
{
  "serviceId": "svc-123",
  "providerId": "ollama",
  "conversationId": "conv-456",
  "message": "Why is this service unhealthy?"
}
```

Response:
```json
{
  "conversationId": "conv-456",
  "providerId": "ollama",
  "model": "llama3.1",
  "answer": "Based on the evidence...",
  "evidence": {
    "source": "kubernetes",
    "status": "fresh",
    "observedAt": "2026-11-27T10:30:00Z",
    "stale": false,
    "reason": null
  },
  "proposal": {
    "actionType": "ROLLBACK",
    "parameters": {"targetRevision": 2},
    "reason": "Rollback to previous stable revision"
  }
}
```

## Key Constraints
- Only modify frontend/**
- No mock responses for agent, even in live UI path
- Provider choices from endpoint only; only configured can be selected
- Never collect, store, or display API keys
- Label proposals as proposals; no direct mutation button
- Show loading, retry, empty, timeout/error, unavailable-provider states
- Accessible by keyboard/screen reader
- Usable on narrow screens