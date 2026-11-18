import { useState } from 'react'
import type { Incident } from '../../services/api/types'

interface Props {
  incident: Incident
}

export function AiWireInspector({ incident }: Props) {
  const [isOpen, setIsOpen] = useState(false)
  const [activeTab, setActiveTab] = useState<'pipeline' | 'langgraph' | 'wire'>('pipeline')

  const diagnosisDetail = incident.diagnosis?.diagnosis
  const agentTrace = diagnosisDetail?.agentTrace ?? []
  const securityFlags = diagnosisDetail?.securityFlags
  const injectionDetected = securityFlags?.promptInjectionDetected === true
  const sanitizedInputs = securityFlags?.sanitizedInputs ?? []
  const hasTrace = agentTrace.length > 0
  const modelLabel = diagnosisDetail
    ? diagnosisDetail.modelUsed ?? 'Model not recorded'
    : 'No AI call yet'

  const hasDiagnosis = Boolean(incident.diagnosis)
  const hasAction = Boolean(incident.action)
  const hasApproval = Boolean(incident.approval?.status === 'APPROVED')
  const hasExecuted = Boolean(incident.action?.state === 'EXECUTED' || incident.status === 'EXECUTED' || incident.status === 'RESOLVED')
  const hasVerified = Boolean(incident.verification || incident.status === 'RESOLVED')

  const aiRequest = diagnosisDetail?.aiRequest
  const aiResponse = diagnosisDetail?.aiResponse

  const pipelineStages = [
    { name: '1. React Operator UI', status: 'OK', detail: 'Intent submitted from browser SPA' },
    { name: '2. Spring Boot Control Plane', status: 'OK', detail: 'Telemetry gathered via ClusterRuntimeService' },
    { name: '3. FastAPI LangGraph Agent', status: hasDiagnosis ? 'OK' : 'WAITING', detail: hasDiagnosis ? (hasTrace ? `${agentTrace.length}-node trace captured via ${modelLabel}` : `Diagnosed via ${modelLabel}; no per-node trace recorded`) : 'Pending diagnosis invocation' },
    { name: '4. Deterministic Policy Gate', status: hasAction ? (incident.action?.policy.result === 'BLOCKED' ? 'BLOCKED' : 'PASSED') : 'WAITING', detail: hasAction ? incident.action?.policy.reason : 'Waiting for proposal' },
    { name: '5. Human Approval Gate', status: hasApproval ? 'APPROVED' : (incident.action ? 'PENDING' : 'WAITING'), detail: hasApproval ? `Signed off by ${incident.approval?.decidedBy || 'operator'}` : 'Pending operator decision' },
    { name: '6. Controlled Tool Layer', status: hasExecuted ? 'EXECUTED' : 'WAITING', detail: hasExecuted ? `Executed allow-listed tool: ${incident.action?.type}` : 'Execution boundary closed' },
    { name: '7. Fresh Verification', status: hasVerified ? 'VERIFIED' : 'WAITING', detail: hasVerified ? 'Post-action telemetry confirms healthy workload' : 'Awaiting execution completion' },
  ]

  return (
    <div className="card" style={{ marginTop: '1.5rem', border: '1px solid var(--border-strong)', background: 'var(--surface)' }}>
      <div
        style={{
          display: 'flex',
          justifyContent: 'space-between',
          alignItems: 'center',
          cursor: 'pointer',
          padding: '0.25rem 0',
        }}
        onClick={() => setIsOpen(!isOpen)}
      >
        <div style={{ display: 'flex', alignItems: 'center', gap: '0.6rem' }}>
          <span style={{ fontSize: '1.1rem' }}>🔬</span>
          <h3 style={{ margin: 0, fontSize: '1rem', color: 'var(--text)' }}>
            Low-Level System & AI Wire Inspector
          </h3>
          <span className="pill" style={{ background: 'var(--neutral-bg)', color: 'var(--text-muted)', fontSize: '0.75rem' }}>
            {isOpen ? 'Collapse ▲' : 'Expand Inspector ▼'}
          </span>
        </div>
        <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
          <span className="pill" style={{ fontSize: '0.7rem', background: 'var(--neutral-bg)', color: 'var(--text-muted)' }}>
            {modelLabel}
          </span>
          <span
            className="pill"
            style={{
              fontSize: '0.7rem',
              background: hasTrace ? 'var(--ok-bg)' : 'var(--neutral-bg)',
              color: hasTrace ? 'var(--ok)' : 'var(--text-muted)',
            }}
          >
            {hasTrace ? `LangGraph ${agentTrace.length}-Node Trace` : 'Trace Unavailable'}
          </span>
          <span
            className="pill"
            style={{
              fontSize: '0.7rem',
              background: injectionDetected ? 'var(--danger-bg)' : securityFlags ? 'var(--ok-bg)' : 'var(--neutral-bg)',
              color: injectionDetected ? 'var(--danger)' : securityFlags ? 'var(--ok)' : 'var(--text-muted)',
            }}
          >
            {injectionDetected
              ? 'Injection Defused'
              : securityFlags
                ? 'Sanitizer Active — No Injection'
                : 'Injection Status Unknown'}
          </span>
        </div>
      </div>

      {isOpen && (
        <div style={{ marginTop: '1.25rem', borderTop: '1px solid var(--border)', paddingTop: '1rem' }}>
          <div style={{ display: 'flex', gap: '0.5rem', marginBottom: '1rem' }}>
            <button
              type="button"
              className={`pill ${activeTab === 'pipeline' ? 'pill-mock' : ''}`}
              style={{ cursor: 'pointer', background: activeTab === 'pipeline' ? 'var(--brand)' : 'var(--neutral-bg)', color: activeTab === 'pipeline' ? '#fff' : 'var(--text-muted)' }}
              onClick={() => setActiveTab('pipeline')}
            >
              Pipeline State Machine
            </button>
            <button
              type="button"
              className={`pill ${activeTab === 'langgraph' ? 'pill-mock' : ''}`}
              style={{ cursor: 'pointer', background: activeTab === 'langgraph' ? 'var(--brand)' : 'var(--neutral-bg)', color: activeTab === 'langgraph' ? '#fff' : 'var(--text-muted)' }}
              onClick={() => setActiveTab('langgraph')}
            >
              LangGraph Agent Trace
            </button>
            <button
              type="button"
              className={`pill ${activeTab === 'wire' ? 'pill-mock' : ''}`}
              style={{ cursor: 'pointer', background: activeTab === 'wire' ? 'var(--brand)' : 'var(--neutral-bg)', color: activeTab === 'wire' ? '#fff' : 'var(--text-muted)' }}
              onClick={() => setActiveTab('wire')}
            >
              Wire JSON Payload
            </button>
          </div>

          {activeTab === 'pipeline' && (
            <div style={{ display: 'flex', flexDirection: 'column', gap: '0.6rem' }}>
              {pipelineStages.map((stage, idx) => (
                <div
                  key={idx}
                  style={{
                    display: 'flex',
                    justifyContent: 'space-between',
                    alignItems: 'center',
                    background: 'var(--surface-alt)',
                    padding: '0.6rem 0.85rem',
                    borderRadius: 6,
                    border: '1px solid var(--border)',
                  }}
                >
                  <div>
                    <span style={{ fontWeight: 600, color: 'var(--text)', fontSize: '0.85rem' }}>{stage.name}</span>
                    <p style={{ margin: '0.15rem 0 0', fontSize: '0.75rem', color: 'var(--text-muted)' }}>{stage.detail}</p>
                  </div>
                  <span
                    className={`badge badge-${stage.status === 'OK' || stage.status === 'PASSED' || stage.status === 'APPROVED' || stage.status === 'EXECUTED' || stage.status === 'VERIFIED' ? 'ok' : stage.status === 'BLOCKED' ? 'danger' : 'neutral'}`}
                  >
                    {stage.status}
                  </span>
                </div>
              ))}
            </div>
          )}

          {activeTab === 'langgraph' && (
            <div style={{ background: 'var(--surface-alt)', padding: '1rem', borderRadius: 6, border: '1px solid var(--border)' }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: '0.75rem' }}>
                <span style={{ fontSize: '0.8rem', color: 'var(--text-muted)' }}>Inference Model:</span>
                <span className="badge badge-ok" style={{ fontSize: '0.75rem' }}>
                  {modelLabel}
                </span>
              </div>
              <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: '0.75rem' }}>
                <span style={{ fontSize: '0.8rem', color: 'var(--text-muted)' }}>Prompt Injection Defense:</span>
                {injectionDetected ? (
                  <span className="badge badge-warn" style={{ fontSize: '0.75rem' }}>
                    INJECTION DEFUSED — SANITIZED
                  </span>
                ) : securityFlags ? (
                  <span className="badge badge-ok" style={{ fontSize: '0.75rem' }}>
                    LIVE SANITIZER — NO INJECTION PATTERN DETECTED
                  </span>
                ) : (
                  <span className="badge badge-neutral" style={{ fontSize: '0.75rem' }}>
                    NO SECURITY FLAGS REPORTED
                  </span>
                )}
              </div>

              {injectionDetected && (
                <div
                  className="injection-alert"
                  role="alert"
                  style={{
                    marginBottom: '0.9rem',
                    background: 'var(--warn-bg)',
                    border: '1px solid var(--danger)',
                    borderRadius: 6,
                    padding: '0.65rem 0.8rem',
                  }}
                >
                  <span className="badge badge-danger" style={{ fontSize: '0.75rem' }}>
                    INJECTION DEFUSED — Untrusted Telemetry Sandboxed
                  </span>
                  {sanitizedInputs.length > 0 ? (
                    <>
                      <p style={{ margin: '0.55rem 0 0', fontSize: '0.75rem', color: 'var(--text)' }}>
                        Sanitized input paths:
                      </p>
                      <ul style={{ margin: '0.35rem 0 0', paddingLeft: '1.1rem', fontSize: '0.75rem', color: 'var(--danger)' }}>
                        {sanitizedInputs.map((input) => (
                          <li key={input}>
                            <code>{input}</code>
                          </li>
                        ))}
                      </ul>
                    </>
                  ) : (
                    <p style={{ margin: '0.55rem 0 0', fontSize: '0.75rem', color: 'var(--danger)' }}>
                      An injection pattern was detected and neutralized; no sanitized path list was returned.
                    </p>
                  )}
                </div>
              )}

              <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: '0.75rem' }}>
                <span style={{ fontSize: '0.8rem', color: 'var(--text-muted)' }}>Confidence Calibration:</span>
                <span style={{ fontSize: '0.8rem', color: 'var(--info)', fontWeight: 600 }}>
                  {incident.diagnosis ? `${Math.round(incident.diagnosis.diagnosis.confidence * 100)}% Evidence Attribution` : 'Pending'}
                </span>
              </div>
              <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: '0.75rem' }}>
                <span style={{ fontSize: '0.8rem', color: 'var(--text-muted)' }}>Attributed Evidence Pointers:</span>
                <span style={{ fontSize: '0.8rem', color: 'var(--text)' }}>
                  {incident.diagnosis ? incident.diagnosis.diagnosis.evidenceReferences.join(', ') : 'None'}
                </span>
              </div>

              <h4 style={{ margin: '1rem 0 0.5rem', fontSize: '0.8rem', color: 'var(--text-muted)', textTransform: 'uppercase' }}>
                LangGraph Node Execution
              </h4>
              {hasTrace ? (
                <div style={{ display: 'flex', flexDirection: 'column', gap: '0.4rem', fontSize: '0.8rem' }}>
                  {agentTrace.map((step, idx) => (
                    <div
                      key={`${idx}-${step.node}`}
                      style={{ background: 'var(--surface)', border: '1px solid var(--border)', borderRadius: 6, padding: '0.5rem 0.65rem' }}
                    >
                      <div style={{ display: 'flex', justifyContent: 'space-between', gap: '0.5rem' }}>
                        <span style={{ color: 'var(--ok)', fontWeight: 600 }}>
                          ▸ Step {idx + 1}/{agentTrace.length}: {step.node}
                        </span>
                        <span style={{ color: 'var(--info)', fontFamily: 'monospace' }}>{step.durationMs} ms</span>
                      </div>
                      <p style={{ margin: '0.25rem 0 0', color: 'var(--text-muted)' }}>{step.summary}</p>
                    </div>
                  ))}
                </div>
              ) : (
                <p style={{ margin: 0, color: 'var(--text-muted)', fontSize: '0.8rem' }}>
                  No per-node trace was returned for this diagnosis. Request a new diagnosis while the AI service is reachable.
                </p>
              )}

              <h4 style={{ margin: '1rem 0 0.35rem', fontSize: '0.8rem', color: 'var(--text-muted)', textTransform: 'uppercase' }}>
                Structured Diagnosis · Security Flags · Evidence References
              </h4>
              <pre className="json-view" style={{ margin: 0, fontSize: '0.72rem', color: 'var(--text-muted)', fontFamily: 'monospace', overflowX: 'auto' }}>
                {JSON.stringify(
                  {
                    diagnosis: diagnosisDetail
                      ? {
                          category: diagnosisDetail.category,
                          summary: diagnosisDetail.summary,
                          confidence: diagnosisDetail.confidence,
                          explanation: diagnosisDetail.explanation,
                          modelUsed: diagnosisDetail.modelUsed,
                          evidenceReferences: diagnosisDetail.evidenceReferences,
                        }
                      : null,
                    securityFlags: securityFlags ?? null,
                    agentTrace: agentTrace,
                  },
                  null,
                  2,
                )}
              </pre>
            </div>
          )}

          {activeTab === 'wire' && (
            <div className="json-view" style={{ padding: '0.75rem', borderRadius: 6, maxHeight: 420, overflowY: 'auto' }}>
              {aiRequest || aiResponse ? (
                <>
                  <h4 style={{ margin: '0 0 0.35rem', fontSize: '0.75rem', color: 'var(--text-muted)', textTransform: 'uppercase' }}>
                    AI Request · Spring Boot → FastAPI POST /ai/v1/diagnose
                  </h4>
                  <pre style={{ margin: '0 0 0.9rem', fontSize: '0.75rem', color: 'var(--text-muted)', fontFamily: 'monospace' }}>
                    {JSON.stringify(aiRequest ?? {}, null, 2)}
                  </pre>
                  <h4 style={{ margin: '0 0 0.35rem', fontSize: '0.75rem', color: 'var(--text-muted)', textTransform: 'uppercase' }}>
                    AI Response · FastAPI → Spring Boot
                  </h4>
                  <pre style={{ margin: '0 0 0.9rem', fontSize: '0.75rem', color: 'var(--text-muted)', fontFamily: 'monospace' }}>
                    {JSON.stringify(aiResponse ?? {}, null, 2)}
                  </pre>
                </>
              ) : (
                <p style={{ margin: '0 0 0.9rem', fontSize: '0.78rem', color: 'var(--text-muted)' }}>
                  No AI wire payload was recorded for this diagnosis. Request a new diagnosis while the AI service is reachable.
                </p>
              )}
              <h4 style={{ margin: '0 0 0.35rem', fontSize: '0.75rem', color: 'var(--text-muted)', textTransform: 'uppercase' }}>
                Incident State (React view)
              </h4>
              <pre style={{ margin: 0, fontSize: '0.75rem', color: 'var(--text-muted)', fontFamily: 'monospace' }}>
                {JSON.stringify(incident, null, 2)}
              </pre>
            </div>
          )}
        </div>
      )}
    </div>
  )
}
