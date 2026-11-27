# ORBIT Agent Work Log — Gate 3 (AI Provider & Conversational Agent)

**Date:** 2026-11-27  
**Branch:** `agent/orbit-ai-provider`  
**Base Commit:** `c28ab96a24b33269db9e32138c9f7d2b9da634c6`

## Changes Implemented

1. **AI Service (`ai-service/`)**:
   - `app/config.py`: Added server-side configuration for `ollama` and `openai` (OpenAI-compatible) providers (`OPENAI_BASE_URL`, `OPENAI_API_KEY`, `OPENAI_MODEL`, `OPENAI_TIMEOUT_SECONDS`, `ORBIT_DEFAULT_PROVIDER`), plus context bounds (`MAX_CONVERSATION_TURNS`, `MAX_EVIDENCE_CHARS`).
   - `app/providers.py`: Added provider discovery (`list_providers` without secrets), per-request routing (`resolve_provider_id`, `get_chat_llm`), and `ProviderUnavailableError`.
   - `app/agent/conversation.py`: Added bounded, read-only conversational investigation agent (`process_chat_message`) with telemetry sanitization, prompt-injection scanning, and typed `ActionProposal` extraction (`RESTART`/`ROLLBACK`/`SCALE` only).
   - `app/llm.py`, `app/graph/state.py`, `app/graph/workflow.py`: Added `provider_id` routing to intent and diagnosis flows; failed closed (`recommendation = None`) when no evidence anomalies exist and LLM is offline.
   - `app/main.py`: Added `GET /ai/v1/providers` and `POST /ai/v1/agent/chat`; removed hardcoded action fallback in `POST /ai/v1/intent` (now fails closed with HTTP 503).
   - `requirements.txt`: Added `langchain-openai>=0.2.0`.

2. **Backend (`backend/`)**:
   - `dto/AiDto.java`: Added DTOs for `/api/v1/ai/providers` and `/api/v1/agent/chat`.
   - `service/AiClientService.java`: Removed hardcoded local fallback parser in `parseIntent` (now fails closed with `503 AI_SERVICE_UNAVAILABLE`); added `getProviders()` and `chat(...)`.
   - `controller/AiController.java`: Added `GET /api/v1/ai/providers` and `POST /api/v1/agent/chat` with authentication, project authorization, fresh `ClusterRuntime` health/evidence gathering, and read-only boundary enforcement.
   - `service/ServiceHealthSnapshot.java`: Restored missing record referenced by `ClusterRuntime.java` in base commit `c28ab96` so the backend compiles and runs tests.

3. **Tests**:
   - `ai-service/tests/test_ai_service.py`: 17 tests covering both provider routing paths, secret non-exposure, missing config, timeouts, invalid structured output, fail-closed intent/diagnosis, prompt injection, and bounded follow-up chat.
   - `backend/src/test/java/com/orbit/backend/AiClientServiceTest.java`: 5 tests covering fail-closed intent/diagnosis/providers/chat and `openai` provider routing.
   - `backend/src/test/java/com/orbit/backend/controller/AiControllerTest.java`: 5 tests covering auth, provider listing, project authorization, read-only runtime proof, and unavailable evidence handling.

## Verification

- `python -m pytest tests/test_ai_service.py -v`: **17 passed**
- `mvn test "-Dtest=AiClientServiceTest,AiControllerTest"`: **10 passed, 0 failures, 0 errors**
- `mvn test` (full backend suite): **97 passed, 0 failures, 0 errors, 0 skipped**
