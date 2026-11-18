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
    <div className="card" style={{ marginTop: '1.5rem', border: '1px solid #3f3f46', background: '#18181b' }}>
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
          <h3 style={{ margin: 0, fontSize: '1rem', color: '#f4f4f5' }}>
            Low-Level System & AI Wire Inspector
          </h3>
          <span className="pill" style={{ background: '#27272a', color: '#a1a1aa', fontSize: '0.75rem' }}>
            {isOpen ? 'Collapse ▲' : 'Expand Inspector ▼'}
          </span>
        </div>
        <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
          <span className="pill" style={{ fontSize: '0.7rem', background: '#27272a', color: '#a1a1aa' }}>
            {modelLabel}
          </span>
          <span
            className="pill"
            style={{
              fontSize: '0.7rem',
              background: hasTrace ? '#052e16' : '#27272a',
              color: hasTrace ? '#4ade80' : '#a1a1aa',
            }}
          >
            {hasTrace ? `LangGraph ${agentTrace.length}-Node Trace` : 'Trace Unavailable'}
          </span>
          <span
            className="pill"
            style={{
              fontSize: '0.7rem',
              background: injectionDetected ? '#450a0a' : securityFlags ? '#052e16' : '#27272a',
              color: injectionDetected ? '#fca5a5' : securityFlags ? '#4ade80' : '#a1a1aa',
            }}
          >
            {injectionDetected ? 'Injection Defused' : securityFlags ? 'Injection Shield Clear' : 'Injection Status Unknown'}
          </span>
        </div>
      </div>

      {isOpen && (
        <div style={{ marginTop: '1.25rem', borderTop: '1px solid #27272a', paddingTop: '1rem' }}>
          <div style={{ display: 'flex', gap: '0.5rem', marginBottom: '1rem' }}>
            <button
              type="button"
              className={`pill ${activeTab === 'pipeline' ? 'pill-mock' : ''}`}
              style={{ cursor: 'pointer', background: activeTab === 'pipeline' ? '#2563eb' : '#27272a', color: '#fff' }}
              onClick={() => setActiveTab('pipeline')}
            >
              Pipeline State Machine
            </button>
            <button
              type="button"
              className={`pill ${activeTab === 'langgraph' ? 'pill-mock' : ''}`}
              style={{ cursor: 'pointer', background: activeTab === 'langgraph' ? '#2563eb' : '#27272a', color: '#fff' }}
              onClick={() => setActiveTab('langgraph')}
            >
              LangGraph Agent Trace
            </button>
            <button
              type="button"
              className={`pill ${activeTab === 'wire' ? 'pill-mock' : ''}`}
              style={{ cursor: 'pointer', background: activeTab === 'wire' ? '#2563eb' : '#27272a', color: '#fff' }}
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
                    background: '#09090b',
                    padding: '0.6rem 0.85rem',
                    borderRadius: 6,
                    border: '1px solid #27272a',
                  }}
                >
                  <div>
                    <span style={{ fontWeight: 600, color: '#e4e4e7', fontSize: '0.85rem' }}>{stage.name}</span>
                    <p style={{ margin: '0.15rem 0 0', fontSize: '0.75rem', color: '#71717a' }}>{stage.detail}</p>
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
            <div style={{ background: '#09090b', padding: '1rem', borderRadius: 6, border: '1px solid #27272a' }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: '0.75rem' }}>
                <span style={{ fontSize: '0.8rem', color: '#a1a1aa' }}>Inference Model:</span>
                <span className="badge badge-ok" style={{ fontSize: '0.75rem', background: '#0284c7', color: '#fff' }}>
                  {modelLabel}
                </span>
              </div>
              <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: '0.75rem' }}>
                <span style={{ fontSize: '0.8rem', color: '#a1a1aa' }}>Prompt Injection Defense:</span>
                {injectionDetected ? (
                  <span className="badge badge-danger" style={{ fontSize: '0.75rem' }}>
                    INJECTION DEFUSED
                  </span>
                ) : securityFlags ? (
                  <span className="badge badge-ok" style={{ fontSize: '0.75rem' }}>
                    CLEAR — No injection patterns detected
                  </span>
                ) : (
                  <span className="badge badge-neutral" style={{ fontSize: '0.75rem' }}>
                    NO SECURITY FLAGS REPORTED
                  </span>
                )}
              </div>

              {injectionDetected && (
                <div
                  style={{
                    marginBottom: '0.9rem',
                    background: '#450a0a',
                    border: '1px solid #dc2626',
                    borderRadius: 6,
                    padding: '0.65rem 0.8rem',
                  }}
                >
                  <span className="badge badge-danger" style={{ fontSize: '0.75rem' }}>
                    INJECTION DEFUSED — Untrusted Telemetry Sanitized
                  </span>
                  {sanitizedInputs.length > 0 ? (
                    <ul style={{ margin: '0.55rem 0 0', paddingLeft: '1.1rem', fontSize: '0.75rem', color: '#fca5a5' }}>
                      {sanitizedInputs.map((input) => (
                        <li key={input}>
                          <code>{input}</code>
                        </li>
                      ))}
                    </ul>
                  ) : (
                    <p style={{ margin: '0.55rem 0 0', fontSize: '0.75rem', color: '#fca5a5' }}>
                      An injection pattern was detected and neutralized; no sanitized path list was returned.
                    </p>
                  )}
                </div>
              )}

              <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: '0.75rem' }}>
                <span style={{ fontSize: '0.8rem', color: '#a1a1aa' }}>Confidence Calibration:</span>
                <span style={{ fontSize: '0.8rem', color: '#38bdf8', fontWeight: 600 }}>
                  {incident.diagnosis ? `${Math.round(incident.diagnosis.diagnosis.confidence * 100)}% Evidence Attribution` : 'Pending'}
                </span>
              </div>
              <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: '0.75rem' }}>
                <span style={{ fontSize: '0.8rem', color: '#a1a1aa' }}>Attributed Evidence Pointers:</span>
                <span style={{ fontSize: '0.8rem', color: '#e4e4e7' }}>
                  {incident.diagnosis ? incident.diagnosis.diagnosis.evidenceReferences.join(', ') : 'None'}
                </span>
              </div>

              <h4 style={{ margin: '1rem 0 0.5rem', fontSize: '0.8rem', color: '#71717a', textTransform: 'uppercase' }}>
                LangGraph Node Execution
              </h4>
              {hasTrace ? (
                <div style={{ display: 'flex', flexDirection: 'column', gap: '0.4rem', fontSize: '0.8rem' }}>
                  {agentTrace.map((step, idx) => (
                    <div
                      key={`${idx}-${step.node}`}
                      style={{ background: '#18181b', border: '1px solid #27272a', borderRadius: 6, padding: '0.5rem 0.65rem' }}
                    >
                      <div style={{ display: 'flex', justifyContent: 'space-between', gap: '0.5rem' }}>
                        <span style={{ color: '#22c55e', fontWeight: 600 }}>
                          ✔ Node {idx + 1}: {step.node}
                        </span>
                        <span style={{ color: '#38bdf8', fontFamily: 'monospace' }}>{step.durationMs} ms</span>
                      </div>
                      <p style={{ margin: '0.25rem 0 0', color: '#a1a1aa' }}>{step.summary}</p>
                    </div>
                  ))}
                </div>
              ) : (
                <p style={{ margin: 0, color: '#71717a', fontSize: '0.8rem' }}>
                  No per-node trace was returned for this diagnosis. Request a new diagnosis while the AI service is reachable.
                </p>
              )}
            </div>
          )}

          {activeTab === 'wire' && (
            <div style={{ background: '#09090b', padding: '0.75rem', borderRadius: 6, maxHeight: 420, overflowY: 'auto' }}>
              {aiRequest || aiResponse ? (
                <>
                  <h4 style={{ margin: '0 0 0.35rem', fontSize: '0.75rem', color: '#71717a', textTransform: 'uppercase' }}>
                    AI Request · Spring Boot → FastAPI POST /ai/v1/diagnose
                  </h4>
                  <pre style={{ margin: '0 0 0.9rem', fontSize: '0.75rem', color: '#a1a1aa', fontFamily: 'monospace' }}>
                    {JSON.stringify(aiRequest ?? {}, null, 2)}
                  </pre>
                  <h4 style={{ margin: '0 0 0.35rem', fontSize: '0.75rem', color: '#71717a', textTransform: 'uppercase' }}>
                    AI Response · FastAPI → Spring Boot
                  </h4>
                  <pre style={{ margin: '0 0 0.9rem', fontSize: '0.75rem', color: '#a1a1aa', fontFamily: 'monospace' }}>
                    {JSON.stringify(aiResponse ?? {}, null, 2)}
                  </pre>
                </>
              ) : (
                <p style={{ margin: '0 0 0.9rem', fontSize: '0.78rem', color: '#71717a' }}>
                  No AI wire payload was recorded for this diagnosis. Request a new diagnosis while the AI service is reachable.
                </p>
              )}
              <h4 style={{ margin: '0 0 0.35rem', fontSize: '0.75rem', color: '#71717a', textTransform: 'uppercase' }}>
                Incident State (React view)
              </h4>
              <pre style={{ margin: 0, fontSize: '0.75rem', color: '#a1a1aa', fontFamily: 'monospace' }}>
                {JSON.stringify(incident, null, 2)}
              </pre>
            </div>
          )}
        </div>
      )}
    </div>
  )
}
