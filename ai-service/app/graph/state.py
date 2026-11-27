"""State definition for ORBIT LangGraph Diagnostic Workflow."""

from typing import Any, Dict, List, Optional
from typing_extensions import TypedDict


class AgentTraceStep(TypedDict):
    node: str
    durationMs: int
    summary: str


class DiagnosisDetail(TypedDict):
    category: str
    summary: str
    confidence: float
    evidenceReferences: List[str]
    explanation: str


class ActionProposal(TypedDict):
    tool: str
    parameters: Dict[str, Any]
    reason: str


class SecurityFlags(TypedDict):
    promptInjectionDetected: bool
    sanitizedInputs: List[str]


class DiagnosticState(TypedDict):
    incident: Dict[str, Any]
    evidence: Dict[str, Any]
    securityFlags: SecurityFlags
    anomalies: List[Dict[str, Any]]
    diagnosis: Optional[DiagnosisDetail]
    recommendation: Optional[ActionProposal]
    agentTrace: List[AgentTraceStep]
    modelUsed: Optional[str]
    provider_id: Optional[str]
