"""ORBIT 4-Node LangGraph Diagnostic & Remediation Planning State Machine.

Nodes:
  1. parse_context: Sanitizes telemetry inputs, detects prompt-injection attacks, parses target service context.
  2. analyze_evidence: Scans Kubernetes pods, events, logs, and Prometheus metrics for diagnostic anomalies.
  3. synthesize_diagnosis: Formulates an evidence-attributed root-cause diagnosis with confidence scoring.
  4. plan_remediation: Recommends an allow-listed recovery tool (restart, rollback, or scale) with bounded parameters.

Provider selection: The synthesize_diagnosis node uses the provider-aware LLM via
app.llm.run_llm_diagnosis, which accepts an optional provider_id. The workflow
state carries a provider_id field; if absent, the configured default is used.
"""

import time
from typing import Any, Dict, List
from langgraph.graph import StateGraph, END

from app.graph.state import DiagnosticState, AgentTraceStep, DiagnosisDetail, ActionProposal
from app.security.sanitizer import sanitize_telemetry_value, scan_for_prompt_injection
from app.config import OLLAMA_MODEL, OLLAMA_ENABLED
from app.llm import run_llm_diagnosis
from app.providers import get_provider_model_name


def parse_context_node(state: DiagnosticState) -> Dict[str, Any]:
    """Node 1: Extract incident context, validate structure, and neutralize injection attacks."""
    start_time = time.time()
    sanitized_paths: List[str] = []

    incident = state.get("incident", {})
    evidence = state.get("evidence", {})

    # Check incident description for prompt injection
    desc = incident.get("description", "")
    desc_injected, _ = scan_for_prompt_injection(desc)

    # Sanitize evidence bundle
    sanitized_evidence = sanitize_telemetry_value(evidence, sanitized_paths, "evidence")
    sanitized_desc = sanitize_telemetry_value(desc, sanitized_paths, "incident.description")
    sanitized_incident = dict(incident)
    sanitized_incident["description"] = sanitized_desc

    prompt_injection_detected = desc_injected or len(sanitized_paths) > 0

    duration_ms = int((time.time() - start_time) * 1000)
    trace_step: AgentTraceStep = {
        "node": "parse_context",
        "durationMs": max(1, duration_ms),
        "summary": (
            f"Context parsed for service '{incident.get('service', 'unknown')}'. "
            f"Prompt injection: {'DETECTED & NEUTRALIZED' if prompt_injection_detected else 'CLEAR'}."
        ),
    }

    traces = list(state.get("agentTrace", []))
    traces.append(trace_step)

    return {
        "incident": sanitized_incident,
        "evidence": sanitized_evidence,
        "securityFlags": {
            "promptInjectionDetected": prompt_injection_detected,
            "sanitizedInputs": sanitized_paths,
        },
        "agentTrace": traces,
    }


def analyze_evidence_node(state: DiagnosticState) -> Dict[str, Any]:
    """Node 2: Evaluate Kubernetes state, events, logs, and metrics for anomalies."""
    start_time = time.time()
    evidence = state.get("evidence", {})
    anomalies: List[Dict[str, Any]] = []

    # 1. Inspect Pod status
    k8s = evidence.get("kubernetes", {})
    pods = k8s.get("pods", [])
    for idx, pod in enumerate(pods):
        phase = pod.get("phase", "")
        reason = pod.get("reason", "")
        restarts = pod.get("restarts", 0)
        ready = pod.get("ready", "")

        if "CrashLoop" in reason or "CrashLoopBackOff" in phase:
            anomalies.append({
                "type": "POD_CRASH_LOOP",
                "ref": f"kubernetes.pods[{idx}]",
                "weight": 0.95,
                "detail": f"Pod {pod.get('name')} is in CrashLoopBackOff with {restarts} restarts.",
            })
        elif "OOMKilled" in reason or restarts > 3 and "Terminated" in phase:
            anomalies.append({
                "type": "POD_OOM_KILLED",
                "ref": f"kubernetes.pods[{idx}]",
                "weight": 0.92,
                "detail": f"Pod {pod.get('name')} terminated due to OOMKilled.",
            })
        elif "ImagePullBackOff" in reason or "ErrImagePull" in reason:
            anomalies.append({
                "type": "POD_IMAGE_PULL_FAILED",
                "ref": f"kubernetes.pods[{idx}]",
                "weight": 0.96,
                "detail": f"Pod {pod.get('name')} cannot pull container image ({reason}).",
            })
        elif restarts > 0:
            anomalies.append({
                "type": "POD_RESTART_ELEVATED",
                "ref": f"kubernetes.pods[{idx}]",
                "weight": 0.70,
                "detail": f"Pod {pod.get('name')} observed {restarts} restarts.",
            })

    # 2. Inspect Events
    events = evidence.get("events", [])
    for idx, evt in enumerate(events):
        msg = evt.get("message", "")
        reason = evt.get("reason", "")
        if "Back-off restarting failed container" in msg or reason == "BackOff":
            anomalies.append({
                "type": "EVENT_BACKOFF",
                "ref": f"events[{idx}]",
                "weight": 0.85,
                "detail": f"K8s Event {reason}: {msg}",
            })
        elif "OOMKilled" in msg or "Out of memory" in msg:
            anomalies.append({
                "type": "EVENT_OOM",
                "ref": f"events[{idx}]",
                "weight": 0.90,
                "detail": f"K8s Event {reason}: {msg}",
            })
        elif "Failed to pull image" in msg or "ImagePullBackOff" in msg or reason == "Failed":
            anomalies.append({
                "type": "EVENT_IMAGE_PULL",
                "ref": f"events[{idx}]",
                "weight": 0.92,
                "detail": f"K8s Event {reason}: {msg}",
            })

    # 3. Inspect Logs
    logs = evidence.get("logs", [])
    for idx, log in enumerate(logs):
        msg = log.get("message", "")
        level = log.get("level", "")
        if "panic:" in msg or "Fatal error" in msg or "SIGSEGV" in msg or "Exception in thread" in msg:
            anomalies.append({
                "type": "LOG_FATAL_CRASH",
                "ref": f"logs[{idx}]",
                "weight": 0.88,
                "detail": f"Container Log ({level}): {msg[:100]}",
            })
        elif "java.lang.OutOfMemoryError" in msg or "Killed process" in msg or "memory limit exceeded" in msg:
            anomalies.append({
                "type": "LOG_OOM",
                "ref": f"logs[{idx}]",
                "weight": 0.92,
                "detail": f"Container Log ({level}): {msg[:100]}",
            })
        elif "manifest unknown" in msg or "not found" in msg or "repository does not exist" in msg:
            anomalies.append({
                "type": "LOG_IMAGE_ERROR",
                "ref": f"logs[{idx}]",
                "weight": 0.85,
                "detail": f"Container Log ({level}): {msg[:100]}",
            })

    # 4. Inspect Metrics
    metrics = evidence.get("metrics", {}).get("summary", [])
    for idx, m in enumerate(metrics):
        name = m.get("name", "")
        val = m.get("value", "")
        state_str = m.get("state", "OK")
        if state_str == "CRITICAL" or ("Latency" in name and "p99" in name and ">" in val):
            anomalies.append({
                "type": "METRIC_HIGH_LATENCY",
                "ref": f"metrics.summary[{idx}]",
                "weight": 0.80,
                "detail": f"Metric {name} critical: {val}",
            })
        elif "Memory" in name and ("95%" in val or "100%" in val or state_str == "CRITICAL"):
            anomalies.append({
                "type": "METRIC_MEMORY_SATURATION",
                "ref": f"metrics.summary[{idx}]",
                "weight": 0.85,
                "detail": f"Metric {name} saturated: {val}",
            })

    duration_ms = int((time.time() - start_time) * 1000)
    trace_step: AgentTraceStep = {
        "node": "analyze_evidence",
        "durationMs": max(1, duration_ms),
        "summary": f"Identified {len(anomalies)} telemetry anomalies across pods, events, logs, and metrics.",
    }

    traces = list(state.get("agentTrace", []))
    traces.append(trace_step)

    return {
        "anomalies": anomalies,
        "agentTrace": traces,
    }


def synthesize_diagnosis_node(state: DiagnosticState) -> Dict[str, Any]:
    """Node 3: Synthesize root cause category, confidence, and evidence citations."""
    start_time = time.time()
    anomalies = state.get("anomalies", [])
    evidence = state.get("evidence", {})
    incident = state.get("incident", {})
    service_name = incident.get("service", "target-service")
    provider_id = state.get("provider_id")

    # 1. Attempt LLM synthesis via the selected provider
    llm_output = run_llm_diagnosis(incident, evidence, anomalies, provider_id=provider_id)

    if llm_output is not None:
        pid = provider_id or "ollama"
        model_name = get_provider_model_name(pid)
        duration_ms = int((time.time() - start_time) * 1000)
        diagnosis: DiagnosisDetail = {
            "category": llm_output.diagnosis.category,
            "summary": llm_output.diagnosis.summary,
            "confidence": round(llm_output.diagnosis.confidence, 2),
            "evidenceReferences": llm_output.diagnosis.evidenceReferences,
            "explanation": llm_output.diagnosis.explanation,
        }
        recommendation: ActionProposal = {
            "tool": llm_output.recommendation.tool,
            "parameters": llm_output.recommendation.parameters,
            "reason": llm_output.recommendation.reason,
        }
        trace_step: AgentTraceStep = {
            "node": "synthesize_diagnosis",
            "durationMs": max(1, duration_ms),
            "summary": (
                f"LLM ({model_name}) synthesized {llm_output.diagnosis.category} "
                f"({int(llm_output.diagnosis.confidence * 100)}% confidence) citing "
                f"{len(llm_output.diagnosis.evidenceReferences)} evidence keys."
            ),
        }
        traces = list(state.get("agentTrace", []))
        traces.append(trace_step)
        return {
            "diagnosis": diagnosis,
            "recommendation": recommendation,
            "modelUsed": model_name,
            "agentTrace": traces,
        }

    # 2. Deterministic Rule Engine Fallback
    # Score categories based on anomalies
    crash_loop_score = sum(a["weight"] for a in anomalies if "CRASH_LOOP" in a["type"] or "FATAL" in a["type"] or "BACKOFF" in a["type"])
    oom_score = sum(a["weight"] for a in anomalies if "OOM" in a["type"] or "MEMORY" in a["type"])
    image_score = sum(a["weight"] for a in anomalies if "IMAGE" in a["type"])
    latency_score = sum(a["weight"] for a in anomalies if "LATENCY" in a["type"])

    # Fallback to incident description keywords if telemetry was minimal
    desc = incident.get("description", "").lower()
    if crash_loop_score == 0 and ("crash" in desc or "restart" in desc):
        crash_loop_score += 0.75
    if oom_score == 0 and ("oom" in desc or "memory" in desc):
        oom_score += 0.75
    if image_score == 0 and ("image" in desc or "pull" in desc):
        image_score += 0.75
    if latency_score == 0 and ("latency" in desc or "timeout" in desc or "slow" in desc):
        latency_score += 0.75

    scores = [
        ("CRASH_LOOP_BACKOFF", crash_loop_score),
        ("OOM_KILLED", oom_score),
        ("IMAGE_PULL_BACKOFF", image_score),
        ("HIGH_LATENCY", latency_score),
    ]
    scores.sort(key=lambda x: x[1], reverse=True)
    best_category, best_score = scores[0]

    # If no anomalies detected and no description keywords match, fail closed:
    # do not produce a recommendation without evidence.
    if best_score == 0:
        duration_ms = int((time.time() - start_time) * 1000)
        diagnosis: DiagnosisDetail = {
            "category": "CRASH_LOOP_BACKOFF",
            "summary": f"Insufficient evidence to determine failure category for '{service_name}'.",
            "confidence": 0.0,
            "evidenceReferences": [],
            "explanation": "No anomalies detected in the provided telemetry. Cannot produce an evidence-grounded diagnosis.",
        }
        trace_step: AgentTraceStep = {
            "node": "synthesize_diagnosis",
            "durationMs": max(1, duration_ms),
            "summary": "No anomalies detected; diagnosis confidence is zero. No recommendation will be produced.",
        }
        traces = list(state.get("agentTrace", []))
        traces.append(trace_step)
        return {
            "diagnosis": diagnosis,
            "recommendation": None,
            "modelUsed": "fallback-rules",
            "agentTrace": traces,
        }

    # Select references
    relevant_refs = [a["ref"] for a in anomalies][:4]
    if not relevant_refs:
        relevant_refs = ["kubernetes.pod.status", "events.0"]

    if best_category == "CRASH_LOOP_BACKOFF":
        summary = f"Container in '{service_name}' repeatedly terminates during startup and enters CrashLoopBackOff."
        explanation = (
            f"Evidence shows pod termination exit codes and back-off restart events. "
            f"The application crashes on initialization, likely caused by a fatal exception or bad build artifact."
        )
        confidence = min(0.96, max(0.82, 0.75 + (best_score * 0.1)))
    elif best_category == "OOM_KILLED":
        summary = f"Pod '{service_name}' exceeded container memory limit and was killed by Linux OOM killer."
        explanation = (
            f"Memory saturation metrics and OOM termination flags confirm container hit cgroup quota. "
            f"Scaling replicas distributes workload or restarting clears transient leak."
        )
        confidence = min(0.95, max(0.85, 0.78 + (best_score * 0.1)))
    elif best_category == "IMAGE_PULL_BACKOFF":
        summary = f"Kubernetes Kubelet failed to pull container image specified in deployment revision."
        explanation = (
            f"Event stream reports ImagePullBackOff / ErrImagePull. The specified image tag does not exist or "
            f"is inaccessible in the registry. Rolling back to previous stable revision resolves the issue."
        )
        confidence = min(0.98, max(0.90, 0.85 + (best_score * 0.1)))
    else:
        best_category = "HIGH_LATENCY"
        summary = f"High response latency observed on '{service_name}' exceeding acceptable SLAs."
        explanation = "P99 latency metric alert triggered under elevated traffic volume. Horizontal scaling recommended."
        confidence = min(0.88, max(0.80, 0.70 + (best_score * 0.1)))

    diagnosis: DiagnosisDetail = {
        "category": best_category,
        "summary": summary,
        "confidence": round(confidence, 2),
        "evidenceReferences": relevant_refs,
        "explanation": explanation,
    }

    duration_ms = int((time.time() - start_time) * 1000)
    trace_step: AgentTraceStep = {
        "node": "synthesize_diagnosis",
        "durationMs": max(1, duration_ms),
        "summary": f"Fallback rule engine synthesized {best_category} ({int(confidence * 100)}% confidence) referencing {len(relevant_refs)} evidence sources.",
    }

    traces = list(state.get("agentTrace", []))
    traces.append(trace_step)

    return {
        "diagnosis": diagnosis,
        "modelUsed": "fallback-rules",
        "agentTrace": traces,
    }


def plan_remediation_node(state: DiagnosticState) -> Dict[str, Any]:
    """Node 4: Plan bounded remediation action strictly using allow-listed tools.

    If no recommendation exists (e.g. because evidence was insufficient and
    the LLM was unavailable), this node does NOT invent a fallback action.
    It fails closed by returning no recommendation.
    """
    start_time = time.time()
    existing_rec = state.get("recommendation")
    model_used = state.get("modelUsed", "fallback-rules")

    if existing_rec and existing_rec.get("tool") in ["restart_service", "rollback_deployment", "scale_service"]:
        duration_ms = int((time.time() - start_time) * 1000)
        tool = existing_rec["tool"]
        params = existing_rec.get("parameters", {})
        trace_step: AgentTraceStep = {
            "node": "plan_remediation",
            "durationMs": max(1, duration_ms),
            "summary": f"Verified allow-listed action '{tool}' with parameters: {params} ({model_used}).",
        }
        traces = list(state.get("agentTrace", []))
        traces.append(trace_step)
        return {
            "recommendation": existing_rec,
            "agentTrace": traces,
        }

    # If diagnosis had zero confidence or no anomalies, fail closed
    diagnosis = state.get("diagnosis", {})
    confidence = diagnosis.get("confidence", 0.0)
    if confidence == 0.0:
        duration_ms = int((time.time() - start_time) * 1000)
        trace_step: AgentTraceStep = {
            "node": "plan_remediation",
            "durationMs": max(1, duration_ms),
            "summary": "No safe recommendation: diagnosis confidence is zero. Failing closed.",
        }
        traces = list(state.get("agentTrace", []))
        traces.append(trace_step)
        return {
            "recommendation": None,
            "agentTrace": traces,
        }

    # Deterministic rule-based recommendation from diagnosis category
    category = diagnosis.get("category", "")
    incident = state.get("incident", {})
    service_id = incident.get("serviceId") or incident.get("service") or "svc-orders"

    evidence = state.get("evidence", {})
    deployment = evidence.get("deployment", {})
    prev_revision = deployment.get("previousRevision", 1)

    if category == "IMAGE_PULL_BACKOFF":
        tool = "rollback_deployment"
        params = {"serviceId": service_id, "targetRevision": prev_revision}
        reason = f"Roll back {service_id} to previous known-good deployment revision {prev_revision} to restore running image."
    elif category == "OOM_KILLED":
        tool = "scale_service"
        params = {"serviceId": service_id, "replicas": 3}
        reason = f"Scale {service_id} to 3 replicas to distribute query load and reduce per-pod memory pressure."
    elif category == "HIGH_LATENCY":
        tool = "scale_service"
        params = {"serviceId": service_id, "replicas": 4}
        reason = f"Scale {service_id} horizontally to 4 replicas to bring P99 latency within 200ms SLA."
    else:
        # CRASH_LOOP_BACKOFF — only if we have evidence
        tool = "rollback_deployment"
        params = {"serviceId": service_id, "targetRevision": prev_revision}
        reason = f"Roll back {service_id} to previous revision {prev_revision} to revert the crashing code change."

    recommendation: ActionProposal = {
        "tool": tool,
        "parameters": params,
        "reason": reason,
    }

    duration_ms = int((time.time() - start_time) * 1000)
    trace_step: AgentTraceStep = {
        "node": "plan_remediation",
        "durationMs": max(1, duration_ms),
        "summary": f"Fallback rule engine recommended allow-listed action '{tool}' with parameters: {params}.",
    }

    traces = list(state.get("agentTrace", []))
    traces.append(trace_step)

    return {
        "recommendation": recommendation,
        "agentTrace": traces,
    }


def create_diagnostic_graph():
    """Build and compile the 4-node LangGraph workflow."""
    workflow = StateGraph(DiagnosticState)

    workflow.add_node("parse_context", parse_context_node)
    workflow.add_node("analyze_evidence", analyze_evidence_node)
    workflow.add_node("synthesize_diagnosis", synthesize_diagnosis_node)
    workflow.add_node("plan_remediation", plan_remediation_node)

    workflow.set_entry_point("parse_context")
    workflow.add_edge("parse_context", "analyze_evidence")
    workflow.add_edge("analyze_evidence", "synthesize_diagnosis")
    workflow.add_edge("synthesize_diagnosis", "plan_remediation")
    workflow.add_edge("plan_remediation", END)

    return workflow.compile()


# Precompiled singleton instance
DIAGNOSTIC_GRAPH = create_diagnostic_graph()
