import { useState } from 'react'
import { useParams } from 'react-router-dom'
import { ErrorState } from '../components/ErrorState'
import { LoadingState } from '../components/LoadingState'
import { NoticeBar } from '../components/NoticeBar'
import type { NoticeTone } from '../components/NoticeBar'
import { AuditSection } from '../components/incident/AuditSection'
import { DiagnosisSection } from '../components/incident/DiagnosisSection'
import { EvidenceSection } from '../components/incident/EvidenceSection'
import { ExecutionSection } from '../components/incident/ExecutionSection'
import { IncidentSummaryCard } from '../components/incident/IncidentSummaryCard'
import { AiWireInspector } from '../components/incident/AiWireInspector'
import { PolicyApprovalSection } from '../components/incident/PolicyApprovalSection'
import { RecommendationSection } from '../components/incident/RecommendationSection'
import { VerificationSection } from '../components/incident/VerificationSection'
import { useAsyncData } from '../hooks/useAsyncData'
import { api } from '../services/api'
import type { VerificationMode } from '../services/api/types'
import { formatPercent } from '../utils/format'

interface Notice {
  tone: NoticeTone
  text: string
}

/**
 * The primary screen (UI §9): the complete closed loop in one view —
 * incident → evidence → diagnosis → recommendation → policy/approval →
 * execution → verification → audit. Every operation runs through the API
 * abstraction and refreshes both the incident and its audit history.
 */
export default function IncidentDetailsPage() {
  const { incidentId = '' } = useParams()
  const incidentResource = useAsyncData(() => api.getIncident(incidentId), `incident:${incidentId}`)
  const auditResource = useAsyncData(() => api.getIncidentAudit(incidentId), `audit:${incidentId}`)
  const [busyKey, setBusyKey] = useState<string | null>(null)
  const [notice, setNotice] = useState<Notice | null>(null)

  async function run<T>(key: string, operation: () => Promise<T>): Promise<T | null> {
    setBusyKey(key)
    setNotice(null)
    try {
      return await operation()
    } catch (reason) {
      setNotice({ tone: 'danger', text: reason instanceof Error ? reason.message : 'Operation failed.' })
      return null
    } finally {
      setBusyKey(null)
      incidentResource.reload()
      auditResource.reload()
    }
  }

  if (incidentResource.loading && !incidentResource.data) {
    return <LoadingState message="Loading incident…" />
  }
  if (incidentResource.error && !incidentResource.data) {
    return <ErrorState error={incidentResource.error} onRetry={incidentResource.reload} />
  }
  const incident = incidentResource.data
  if (!incident) return null

  const actionId = incident.action?.id ?? null
  const approvalId = incident.approval?.id ?? null

  const collectEvidence = () => {
    void run('evidence', () => api.collectEvidence(incidentId, { serviceId: incident.serviceId })).then((result) => {
      if (result) setNotice({ tone: 'success', text: 'Evidence collected — Kubernetes state, events, logs, metrics and deployment snapshot.' })
    })
  }

  const requestDiagnosis = () => {
    void run('diagnosis', () => api.requestDiagnosis(incidentId)).then((result) => {
      if (result) {
        setNotice({
          tone: 'success',
          text: `Diagnosis generated — ${result.diagnosis.category} (${formatPercent(result.diagnosis.confidence)} confidence).`,
        })
      }
    })
  }

  const recommend = () => {
    void run('recommendation', () => api.generateRecommendation(incidentId)).then((result) => {
      if (result) setNotice({ tone: 'success', text: 'Recommendation created and approval requested — nothing executes without a human decision.' })
    })
  }

  const approve = (comment: string): Promise<boolean> => {
    if (!approvalId) return Promise.resolve(false)
    return run('approve', () => api.approve(approvalId, { comment: comment || undefined })).then((result) => {
      if (result) setNotice({ tone: 'success', text: 'Action approved — it can now be executed through the controlled tool layer.' })
      return result !== null
    })
  }

  const reject = (comment: string): Promise<boolean> => {
    if (!approvalId) return Promise.resolve(false)
    return run('reject', () => api.reject(approvalId, { comment: comment || undefined })).then((result) => {
      if (result) setNotice({ tone: 'info', text: 'Action rejected — the workflow stopped before execution.' })
      return result !== null
    })
  }

  const execute = () => {
    if (!actionId) return
    void run('execute', () => api.executeAction(actionId)).then((result) => {
      if (result) setNotice({ tone: 'success', text: 'Action executed successfully — recovery is not confirmed until verification passes.' })
    })
  }

  const verify = (mode: VerificationMode = 'AUTO') => {
    if (!actionId) return
    void run('verify', () => api.verifyAction(actionId, { verifyMode: mode })).then((result) => {
      if (!result) return
      if (result.status === 'SUCCESS') {
        setNotice({ tone: 'success', text: 'Verification completed: recovery verified — the service is healthy again.' })
      } else if (result.status === 'FAILED') {
        setNotice({ tone: 'danger', text: 'Verification failed: recovery not confirmed. Re-diagnose before any further action.' })
      } else {
        setNotice({ tone: 'warn', text: 'Verification inconclusive: recovery could not be confirmed.' })
      }
    })
  }

  const rediagnose = () => {
    void run('rediagnose', () => api.requestDiagnosis(incidentId)).then((result) => {
      if (result) setNotice({ tone: 'success', text: 'Re-diagnosis completed — the previous action was cleared; review the new diagnosis.' })
    })
  }

  return (
    <div className="page stack">
      <div className="page-head">
        <h1>Incident {incident.id}</h1>
        <p className="page-sub">
          {incident.serviceName} · <code>{incident.failureType}</code> · closed-loop workflow
        </p>
      </div>

      {notice && <NoticeBar tone={notice.tone} text={notice.text} onClose={() => setNotice(null)} />}

      <IncidentSummaryCard incident={incident} />
      <AiWireInspector incident={incident} />
      <EvidenceSection incident={incident} busy={busyKey === 'evidence'} onCollect={collectEvidence} />
      <DiagnosisSection incident={incident} busy={busyKey === 'diagnosis'} onRequestDiagnosis={requestDiagnosis} />
      <RecommendationSection incident={incident} busy={busyKey === 'recommendation'} onRecommend={recommend} />
      <PolicyApprovalSection
        incident={incident}
        busyKey={busyKey}
        onApprove={approve}
        onReject={reject}
        onPolicyChange={() => {
          incidentResource.reload()
          auditResource.reload()
        }}
      />
      <ExecutionSection incident={incident} busy={busyKey === 'execute'} onExecute={execute} />
      <VerificationSection incident={incident} busyKey={busyKey} onVerify={verify} onRediagnose={rediagnose} />
      <AuditSection events={auditResource.data?.events ?? []} loading={auditResource.loading} />
    </div>
  )
}
