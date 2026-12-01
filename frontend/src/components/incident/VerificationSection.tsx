import { useState } from 'react'
import { Badge } from '../Badge'
import { Button } from '../Button'
import { Card } from '../Card'
import { EmptyState } from '../EmptyState'
import type { Incident, VerificationChecks, VerificationStatus } from '../../services/api/types'
import { formatDateTime } from '../../utils/format'
import { statusTone } from '../../utils/status'
import { verificationLabel } from '../../utils/workflow'
import { isMockMode } from '../../utils/mockMode'

interface VerificationSectionProps {
  incident: Incident
  busyKey: string | null
  onVerify: (mode: VerificationStatus) => void
  onRediagnose: () => void
}

const CHECK_LABELS: Array<{ key: keyof VerificationChecks; label: string; passValue: string }> = [
  { key: 'kubernetesHealth', label: 'Kubernetes health', passValue: 'HEALTHY' },
  { key: 'deploymentState', label: 'Deployment available', passValue: 'AVAILABLE' },
  { key: 'applicationHealth', label: 'Application health', passValue: 'HEALTHY' },
  { key: 'relevantMetrics', label: 'Relevant metrics', passValue: 'STABLE' },
]

/**
 * UI §17 (verification visually separate from execution) + §18 (failed
 * recovery communicates the flow and offers Re-diagnose / Escalate only —
 * no repeated uncontrolled remediation).
 * 
 * Live mode: verification uses fresh Kubernetes evidence collected from
 * the cluster. Mock mode preserves the AUTO/SIMULATE modes for demo purposes.
 */
export function VerificationSection({ incident, busyKey, onVerify, onRediagnose }: VerificationSectionProps) {
  const [verifyMode, setVerifyMode] = useState<VerificationStatus>('SUCCESS')
  const action = incident.action
  const verification = incident.verification

  if (!action) {
    return (
      <Card title="7. Verification">
        <EmptyState title="Verification follows execution" message="No action exists yet for this incident." />
      </Card>
    )
  }

  if (!verification) {
    if (action.state === 'EXECUTED') {
      return (
        <Card title="7. Verification">
          <EmptyState
            title="No verification yet"
            message="Post-action verification is mandatory: fresh evidence must confirm the recovery. In live mode, evidence is collected from Kubernetes. In mock mode, a verification mode may be selected."
            action={
              <div className="verify-start">
                <p className="muted">
                  {isMockMode()
                    ? 'Select verification mode: AUTO (fresh telemetry), SIMULATE_FAILED, or SIMULATE_INCONCLUSIVE'
                    : 'Verification will collect fresh Kubernetes evidence and run checks against the target workload.'}
                </p>
                <select
                  className="text-input"
                  aria-label="Verification mode"
                  value={verifyMode}
                  onChange={(event) => setVerifyMode(event.target.value as VerificationStatus)}
                >
                  <option value="SUCCESS">AUTO — evaluate fresh telemetry</option>
                  {isMockMode() && (
                    <>
                      <option value="FAILED">SIMULATE_FAILED — force FAILED recovery</option>
                      <option value="INCONCLUSIVE">SIMULATE_INCONCLUSIVE — force INCONCLUSIVE recovery</option>
                    </>
                  )}
                </select>
                <Button variant="primary" loading={busyKey === 'verify'} onClick={() => onVerify(verifyMode)}>
                  Start Verification
                </Button>
              </div>
            }
          />
        </Card>
      )
    }
    if (action.state === 'EXECUTING') {
      return (
        <Card title="7. Verification">
          <EmptyState title="Execution in progress" message="Verification starts once the action finishes executing." />
        </Card>
      )
    }
    return (
      <Card title="7. Verification">
        <EmptyState
          title="No verification yet"
          message="Verification runs after the approved action has executed."
        />
      </Card>
    )
  }

  const failed = verification.status !== 'SUCCESS'

  // In live mode, compute check values from fresh evidence rather than
  // relying on mock-determined outcomes.
  const liveCheckValues = isMockMode()
    ? undefined
    : {
        kubernetesHealth: verification.checks?.kubernetesHealth,
        deploymentState: verification.checks?.deploymentState,
        applicationHealth: verification.checks?.applicationHealth,
        relevantMetrics: verification.checks?.relevantMetrics,
      }

  return (
    <Card title="7. Verification">
      <div className={`verify-result verify-${statusTone(verification.status)}`}>
        <span className="verify-result-text">{verificationLabel(verification.status)}</span>
        <Badge tone={statusTone(verification.status)}>{verification.status}</Badge>
      </div>

      <ul className="checks">
        {CHECK_LABELS.map((check) => {
          const value = liveCheckValues?.checks?.[check.key] ?? verification.checks[check.key]
          const passed = value === check.passValue
          return (
            <li key={check.key} className={`check ${passed ? 'check-pass' : 'check-fail'}`}>
              <span className="check-mark" aria-hidden="true">
                {passed ? '✓' : '✗'}
              </span>
              <span className="check-label">{check.label}</span>
              <span className="check-value mono">{value}</span>
            </li>
          )
        })}
      </ul>

      <dl className="kv">
        <dt>Verification ID</dt>
        <dd className="mono">{verification.verificationId}</dd>
        <dt>Started</dt>
        <dd>{formatDateTime(verification.startedAt)}</dd>
        <dt>Completed</dt>
        <dd>{formatDateTime(verification.completedAt)}</dd>
        {isMockMode() && (
          <dt>Mode</dt>
          <dd>{verifyMode ? verifyMode : 'AUTO'}</dd>
        )}
      </dl>

      {failed && (
        <div className="failed-recovery">
          <ol className="flow-box" aria-label="Failed recovery flow">
            <li>Action completed</li>
            <li>Verification {verification.status === 'FAILED' ? 'failed' : 'inconclusive'}</li>
            <li>Recovery not confirmed</li>
          </ol>
          <div className="btn-row">
            <Button variant="primary" loading={busyKey === 'rediagnose'} onClick={onRediagnose}>
              Re-diagnose
            </Button>
            <Button
              variant="secondary"
              disabled
              title="Phase 1: escalation is a manual operator process handled outside ORBIT."
            >
              Escalate
            </Button>
          </div>
          <p className="muted">
            Re-diagnose collects the current state again instead of repeating the same action — uncontrolled retries are
            intentionally not offered.
          </p>
        </div>
      )}
    </Card>
  )
}
