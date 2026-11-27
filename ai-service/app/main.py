"""ORBIT Python AI Service (FastAPI + LangGraph).

Provides:
  - GET  /ai/v1/health: Service status.
  - GET  /ai/v1/providers: Configured AI providers (no secrets).
  - POST /ai/v1/intent: Natural language operational query parser (fails closed).
  - POST /ai/v1/diagnose: 4-node LangGraph diagnosis and remediation planner with injection defense.
  - POST /ai/v1/agent/chat: Read-only bounded conversational investigation agent.
"""

from typing import Any, Dict, List, Optional
from fastapi import FastAPI, HTTPException
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel, Field

from app.graph.workflow import DIAGNOSTIC_GRAPH
from app.graph.state import DiagnosticState
from app.config import OLLAMA_MODEL
from app.llm import run_llm_intent
from app.providers import (
    ProviderInfo,
    ProviderUnavailableError,
    check_ollama_status,
    get_default_provider_id,
    get_provider_model_name,
    list_providers,
    resolve_provider_id,
)
from app.agent.conversation import (
    ChatResponse,
    process_chat_message,
)

app = FastAPI(
    title="ORBIT AI Diagnostic Service",
    description="LangGraph-powered AI reasoning service for Kubernetes closed-loop diagnosis and remediation",
    version="0.2.0",
)

# CORS middleware for local development
app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)


# --- Request & Response Models ---

class HealthResponse(BaseModel):
    status: str = "UP"
    service: str = "orbit-ai-service"
    version: str = "0.2.0"
    model: str = OLLAMA_MODEL
    ollamaReachable: bool = False
    defaultProvider: Optional[str] = None


class ProvidersResponse(BaseModel):
    providers: List[ProviderInfo]
    defaultProvider: Optional[str] = None


class IntentRequest(BaseModel):
    query: str = Field(..., description="Natural language intent string")
    providerId: Optional[str] = Field(default=None, description="Optional provider ID (ollama or openai)")


class IntentResponse(BaseModel):
    modelUsed: str
    actionType: str
    targetService: str
    failureType: str
    parameters: Dict[str, Any]
    confidence: float
    reasoning: str


class DiagnoseRequest(BaseModel):
    incident: Dict[str, Any] = Field(..., description="Incident metadata (id, service, description)")
    evidence: Dict[str, Any] = Field(default_factory=dict, description="Collected telemetry bundle")
    providerId: Optional[str] = Field(default=None, description="Optional provider ID (ollama or openai)")


class DiagnosisDetailModel(BaseModel):
    category: str
    summary: str
    confidence: float
    evidenceReferences: List[str]
    explanation: str


class RecommendationModel(BaseModel):
    tool: str
    parameters: Dict[str, Any]
    reason: str


class AgentTraceStepModel(BaseModel):
    node: str
    durationMs: int
    summary: str


class SecurityFlagsModel(BaseModel):
    promptInjectionDetected: bool
    sanitizedInputs: List[str]


class DiagnoseResponse(BaseModel):
    modelUsed: str = "fallback-rules"
    diagnosis: DiagnosisDetailModel
    recommendation: Optional[RecommendationModel] = None
    agentTrace: List[AgentTraceStepModel]
    securityFlags: SecurityFlagsModel


class AgentChatRequest(BaseModel):
    serviceId: str = Field(..., description="Target service ID")
    providerId: Optional[str] = Field(default=None, description="Configured provider ID (ollama or openai)")
    conversationId: Optional[str] = Field(default=None, description="Existing conversation ID for follow-ups")
    message: str = Field(..., description="Operator message")
    evidence: Optional[Dict[str, Any]] = Field(default=None, description="Fresh evidence bundle from backend")


# --- Endpoints ---

@app.get("/ai/v1/health", response_model=HealthResponse)
def health_check():
    """Healthcheck endpoint probing Ollama reachability and configured default provider."""
    is_reachable, _ = check_ollama_status(timeout_seconds=2.0)
    return HealthResponse(
        status="UP",
        service="orbit-ai-service",
        version="0.2.0",
        model=OLLAMA_MODEL,
        ollamaReachable=is_reachable,
        defaultProvider=get_default_provider_id(),
    )


@app.get("/ai/v1/providers", response_model=ProvidersResponse)
def get_providers():
    """List configured AI providers without exposing any secrets."""
    return ProvidersResponse(
        providers=list_providers(),
        defaultProvider=get_default_provider_id(),
    )


@app.post("/ai/v1/intent", response_model=IntentResponse)
def parse_intent(req: IntentRequest):
    """Parse natural language operational intent using the selected AI provider.

    Fails closed (HTTP 503) if the provider is unavailable or returns invalid output.
    No hardcoded action fallbacks are used.
    """
    if not req.query or not req.query.strip():
        raise HTTPException(status_code=400, detail="Query cannot be empty.")

    try:
        pid = resolve_provider_id(req.providerId)
    except ProviderUnavailableError as e:
        raise HTTPException(status_code=503, detail=str(e))

    llm_intent = run_llm_intent(req.query, provider_id=pid)
    if llm_intent is None:
        raise HTTPException(
            status_code=503,
            detail=f"AI provider '{pid}' is unavailable or returned invalid structured output. Failing closed.",
        )

    return IntentResponse(
        modelUsed=get_provider_model_name(pid),
        actionType=llm_intent.actionType,
        targetService=llm_intent.targetService,
        failureType=llm_intent.failureType,
        parameters=llm_intent.parameters,
        confidence=llm_intent.confidence,
        reasoning=llm_intent.reasoning,
    )


@app.post("/ai/v1/diagnose", response_model=DiagnoseResponse)
def diagnose_incident(req: DiagnoseRequest):
    """Execute 4-node LangGraph workflow to diagnose incident and produce remediation."""
    initial_state: DiagnosticState = {
        "incident": req.incident,
        "evidence": req.evidence,
        "securityFlags": {
            "promptInjectionDetected": False,
            "sanitizedInputs": [],
        },
        "anomalies": [],
        "diagnosis": None,
        "recommendation": None,
        "agentTrace": [],
        "modelUsed": None,
        "provider_id": req.providerId,
    }

    try:
        final_state = DIAGNOSTIC_GRAPH.invoke(initial_state)
    except Exception as e:
        raise HTTPException(status_code=500, detail=f"LangGraph diagnosis execution failed: {str(e)}")

    diagnosis = final_state.get("diagnosis")
    recommendation = final_state.get("recommendation")
    if not diagnosis:
        raise HTTPException(status_code=500, detail="Incomplete diagnosis produced.")

    return DiagnoseResponse(
        modelUsed=final_state.get("modelUsed", "fallback-rules"),
        diagnosis=DiagnosisDetailModel(**diagnosis),
        recommendation=RecommendationModel(**recommendation) if recommendation else None,
        agentTrace=[AgentTraceStepModel(**step) for step in final_state.get("agentTrace", [])],
        securityFlags=SecurityFlagsModel(**final_state.get("securityFlags", {
            "promptInjectionDetected": False,
            "sanitizedInputs": [],
        })),
    )


@app.post("/ai/v1/agent/chat", response_model=ChatResponse)
def agent_chat(req: AgentChatRequest):
    """Read-only bounded conversational investigation endpoint."""
    try:
        return process_chat_message(
            service_id=req.serviceId,
            provider_id=req.providerId,
            conversation_id=req.conversationId,
            message=req.message,
            evidence=req.evidence,
        )
    except ProviderUnavailableError as e:
        raise HTTPException(status_code=503, detail=str(e))
    except ValueError as e:
        raise HTTPException(status_code=400, detail=str(e))
