"""ORBIT Python AI Service (FastAPI + LangGraph).

Provides:
  - GET  /ai/v1/health: Service status.
  - GET  /ai/v1/providers: List available AI providers and models.
  - POST /ai/v1/intent: Natural language operational query parser.
  - POST /ai/v1/diagnose: 4-node LangGraph diagnosis and remediation planner with injection defense.
  - POST /ai/v1/agent/chat: Conversational agent chat endpoint.
"""

import re
from typing import Any, Dict, List, Optional
from fastapi import FastAPI, HTTPException
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel, Field

from app.graph.workflow import DIAGNOSTIC_GRAPH
from app.graph.state import DiagnosticState
from app.security.sanitizer import scan_for_prompt_injection
from app.config import OLLAMA_MODEL
from app.llm import check_ollama_status, run_llm_intent

app = FastAPI(
    title="ORBIT AI Diagnostic Service",
    description="LangGraph-powered AI reasoning service for Kubernetes closed-loop diagnosis and remediation",
    version="0.1.0",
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
    version: str = "0.1.0"
    model: str = "qwen2.5-coder:7b"
    ollamaReachable: bool = False


class ProviderModel(BaseModel):
    id: str
    name: str
    type: str  # "ollama", "openai", "anthropic", etc.
    models: List[str]
    defaultModel: Optional[str] = None
    available: bool = True


class ProvidersResponse(BaseModel):
    providers: List[ProviderModel]
    defaultProvider: Optional[str] = None


class ChatMessage(BaseModel):
    role: str  # "user", "assistant", "system"
    content: str


class ChatRequest(BaseModel):
    messages: List[ChatMessage]
    provider: Optional[str] = None
    model: Optional[str] = None
    temperature: Optional[float] = 0.7
    maxTokens: Optional[int] = 2048


class ChatResponse(BaseModel):
    message: ChatMessage
    modelUsed: str
    providerUsed: str
    usage: Optional[Dict[str, int]] = None


class IntentRequest(BaseModel):
    query: str = Field(..., description="Natural language intent string")


class IntentResponse(BaseModel):
    modelUsed: str = "fallback-rules"
    actionType: str
    targetService: str
    failureType: str
    parameters: Dict[str, Any]
    confidence: float
    reasoning: str


class DiagnoseRequest(BaseModel):
    incident: Dict[str, Any] = Field(..., description="Incident metadata (id, service, description)")
    evidence: Dict[str, Any] = Field(default_factory=dict, description="Collected telemetry bundle")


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
    recommendation: RecommendationModel
    agentTrace: List[AgentTraceStepModel]
    securityFlags: SecurityFlagsModel


# --- Endpoints ---

@app.get("/ai/v1/health", response_model=HealthResponse)
def health_check():
    """Healthcheck endpoint probing Ollama reachability and model availability."""
    is_reachable, _ = check_ollama_status(timeout_seconds=2.0)
    return HealthResponse(
        status="UP",
        service="orbit-ai-service",
        version="0.1.0",
        model=OLLAMA_MODEL,
        ollamaReachable=is_reachable,
    )


@app.get("/ai/v1/providers", response_model=ProvidersResponse)
def list_providers():
    """List available AI providers and their models."""
    is_reachable, _ = check_ollama_status(timeout_seconds=2.0)
    
    providers = [
        ProviderModel(
            id="ollama",
            name="Ollama (Local)",
            type="ollama",
            models=[OLLAMA_MODEL, "llama3.1:8b", "mistral:7b", "codellama:7b"],
            defaultModel=OLLAMA_MODEL,
            available=is_reachable,
        ),
        ProviderModel(
            id="openai",
            name="OpenAI",
            type="openai",
            models=["gpt-4o", "gpt-4o-mini", "gpt-4-turbo", "gpt-3.5-turbo"],
            defaultModel="gpt-4o-mini",
            available=False,  # Requires API key configuration
        ),
        ProviderModel(
            id="anthropic",
            name="Anthropic",
            type="anthropic",
            models=["claude-3-5-sonnet-20241022", "claude-3-5-haiku-20241022", "claude-3-opus-20240229"],
            defaultModel="claude-3-5-sonnet-20241022",
            available=False,  # Requires API key configuration
        ),
    ]
    
    return ProvidersResponse(
        providers=providers,
        defaultProvider="ollama" if is_reachable else None,
    )


@app.post("/ai/v1/agent/chat", response_model=ChatResponse)
def agent_chat(req: ChatRequest):
    """Conversational agent chat endpoint for interactive operational assistance."""
    # Determine provider and model
    provider = req.provider or "ollama"
    model = req.model or OLLAMA_MODEL
    
    if provider != "ollama":
        raise HTTPException(
            status_code=501,
            detail=f"Provider '{provider}' not yet implemented. Only 'ollama' is currently supported."
        )
    
    # Check Ollama reachability
    is_reachable, _ = check_ollama_status(timeout_seconds=2.0)
    if not is_reachable:
        raise HTTPException(
            status_code=503,
            detail="Ollama service is not reachable. Please ensure Ollama is running with the required model."
        )
    
    # Build conversation for LLM
    from app.llm import run_llm_chat
    
    try:
        response_content = run_llm_chat(
            messages=[{"role": msg.role, "content": msg.content} for msg in req.messages],
            model=model,
            temperature=req.temperature,
            max_tokens=req.maxTokens,
        )
    except Exception as e:
        raise HTTPException(status_code=500, detail=f"Chat generation failed: {str(e)}")
    
    return ChatResponse(
        message=ChatMessage(role="assistant", content=response_content),
        modelUsed=model,
        providerUsed="ollama",
        usage={"prompt_tokens": 0, "completion_tokens": 0, "total_tokens": 0},  # Placeholder
    )


@app.post("/ai/v1/intent", response_model=IntentResponse)
def parse_intent(req: IntentRequest):
    """Parse natural language operational intent into structured action and target service."""
    # 1. Attempt LLM extraction via Ollama (qwen2.5-coder:7b)
    llm_intent = run_llm_intent(req.query)
    if llm_intent is not None:
        return IntentResponse(
            modelUsed=f"ollama/{OLLAMA_MODEL}",
            actionType=llm_intent.actionType,
            targetService=llm_intent.targetService,
            failureType=llm_intent.failureType,
            parameters=llm_intent.parameters,
            confidence=llm_intent.confidence,
            reasoning=llm_intent.reasoning,
        )

    # 2. Resilient Rule-Based Parser Fallback
    text = req.query.strip().lower()

    # Target service extraction
    service = "orders"
    if "payment" in text:
        service = "payments"
    elif "inventory" in text:
        service = "inventory"
    elif "order" in text:
        service = "orders"
    elif "gateway" in text:
        service = "api-gateway"

    # Action and failure extraction
    if "scale" in text or "replica" in text or "traffic" in text or "load" in text:
        match = re.search(r"(\d+)\s*(?:replicas?|pods?)", text)
        replicas = int(match.group(1)) if match else 3
        return IntentResponse(
            modelUsed="fallback-rules",
            actionType="SCALE",
            targetService=service,
            failureType="HighLatency",
            parameters={"serviceId": f"svc-{service}", "replicas": replicas},
            confidence=0.92,
            reasoning=f"Parsed scaling intent for '{service}' with target replicas={replicas}.",
        )
    elif "oom" in text or "memory" in text or "killed" in text:
        return IntentResponse(
            modelUsed="fallback-rules",
            actionType="SCALE",
            targetService=service,
            failureType="OOMKilled",
            parameters={"serviceId": f"svc-{service}", "replicas": 3},
            confidence=0.94,
            reasoning=f"Detected OOMKilled failure on '{service}', scaling to relieve memory load.",
        )
    elif "image" in text or "pull" in text or "tag" in text or "registry" in text:
        return IntentResponse(
            modelUsed="fallback-rules",
            actionType="ROLLBACK",
            targetService=service,
            failureType="ImagePullBackOff",
            parameters={"serviceId": f"svc-{service}", "targetRevision": 1},
            confidence=0.95,
            reasoning=f"Detected ImagePullBackOff on '{service}', planning rollback to revision 1.",
        )
    elif "rollback" in text or "revert" in text or "previous" in text:
        return IntentResponse(
            modelUsed="fallback-rules",
            actionType="ROLLBACK",
            targetService=service,
            failureType="CrashLoopBackOff",
            parameters={"serviceId": f"svc-{service}", "targetRevision": 1},
            confidence=0.90,
            reasoning=f"Parsed rollback request for '{service}'.",
        )
    elif "restart" in text or "bounce" in text:
        return IntentResponse(
            modelUsed="fallback-rules",
            actionType="RESTART",
            targetService=service,
            failureType="TransientError",
            parameters={"serviceId": f"svc-{service}"},
            confidence=0.88,
            reasoning=f"Parsed restart request for '{service}'.",
        )
    else:
        # Default assumption: crash investigation
        return IntentResponse(
            modelUsed="fallback-rules",
            actionType="ROLLBACK",
            targetService=service,
            failureType="CrashLoopBackOff",
            parameters={"serviceId": f"svc-{service}", "targetRevision": 1},
            confidence=0.85,
            reasoning=f"Inferred crash diagnostic intent on '{service}', proposing rollback investigation.",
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
    }

    try:
        final_state = DIAGNOSTIC_GRAPH.invoke(initial_state)
    except Exception as e:
        raise HTTPException(status_code=500, detail=f"LangGraph diagnosis execution failed: {str(e)}")

    diagnosis = final_state.get("diagnosis")
    recommendation = final_state.get("recommendation")
    if not diagnosis or not recommendation:
        raise HTTPException(status_code=500, detail="Incomplete diagnosis or recommendation produced.")

    return DiagnoseResponse(
        modelUsed=final_state.get("modelUsed", "fallback-rules"),
        diagnosis=DiagnosisDetailModel(**diagnosis),
        recommendation=RecommendationModel(**recommendation),
        agentTrace=[AgentTraceStepModel(**step) for step in final_state.get("agentTrace", [])],
        securityFlags=SecurityFlagsModel(**final_state.get("securityFlags", {
            "promptInjectionDetected": False,
            "sanitizedInputs": [],
        })),
    )
