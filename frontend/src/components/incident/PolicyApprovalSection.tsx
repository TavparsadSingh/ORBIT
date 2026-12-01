import { useState } from 'react'
import { Badge } from '../Badge'
import { Button } from '../Button'
import { Card } from '../Card'
import { EmptyState } from '../EmptyState'
import type { Incident } from '../../services/api/types'
import { formatDateTime } from '../../utils/format'
import { statusTone } from '../../utils/status'
import { actionLabel } from '../../utils/workflow'

interface PolicyApprovalSectionProps {
  incident: Incident
  busyKey: string | null
  onApprove: (comment: string) => Promise<boolean>
  onReject: (comment: string) => Promise<boolean>
  onPolicyChange?: () => void
}

/**
 * UI §14 (policy check visible before approval) + §15 (explicit Approve /
 * Reject controls). The block must never imply the recommendation is
 * authorized — execution stays blocked until a human decides.
 * 
 * Live mode: policy result comes from the backend; mock-toggle controls
 * are disabled. Mock mode preserves explicit policy demonstration.
 */
export function PolicyApprovalSection({ incident, busyKey, onApprove, onReject, onPolicyChange }: PolicyApprovalSectionProps) {
  const [comment, setComment] = useState('')
  const action = incident.action
  const approval = incident.approval
  const isBlocked = action?.policy.result === 'BLOCKED'

  const submit = (decision: 'approve' | 'reject') => {
    if (decision === 'approve' && isBlocked) return
    const value = comment
    const request = decision === 'approve' ? onApprove(value) : onReject(value)
    void request.then(
      (ok) => {
        if (ok) setComment('')
      },
      () => {
        // Failure is reported by the parent's error notice; keep the comment so the operator can retry.
      },
    )
  }

  if (!action) {
    return (
      <Card title="5. Policy / Approval">
        <EmptyState
          title="No action proposed"
          message="Policy evaluation and human approval apply to a recommended action."
        />
      </Card>
    )
  }

  return (
    <Card title="5. Policy / Approval">
      <dl className="kv policy-kv">
        <dt>Action</dt>
        <dd>{actionLabel(action.type)}</dd>
        <dt>Risk</dt>
        <dd>
          <Badge tone={statusTone(action.riskLevel === 'HIGH' ? 'CRITICAL' : 'WARNING')}>{action.riskLevel}</Badge>
        </dd>
        <dt>Policy check</dt>
        <dd>
          <Badge tone={isBlocked ? 'danger' : statusTone(action.policy.result)}>{action.policy.result}</Badge>
        </dd>
        <dt>Approval</dt>
        <dd>
          <Badge tone={action.approvalRequired ? 'warn' : 'neutral'}>
            {action.approvalRequired ? 'REQUIRED' : 'NOT REQUIRED'}
          </Badge>
        </dd>
        <dt>Reason</dt>
        <dd>{action.policy.reason}</dd>
      </dl>

      <p className="callout">
        A recommendation is not authorization — the action stays blocked until a human operator approves it.
      </p>

      {!isMockMode() ? (
        <div className="guardrail-box">
          <div className="guardrail-head">
            <span>Policy Guardrail (Live Mode)</span>
            <Badge tone={isBlocked ? 'danger' : 'ok'}>
              {isBlocked ? 'POLICY: BLOCKED' : 'POLICY: PASSED'}
            </Badge>
          </div>
          <p className="muted" style={{ fontSize: '12.5px', margin: 0 }}>
            Live policy evaluation from Kubernetes cluster evidence.
          </p>
          <div className="guardrail-actions">
            <Button disabled variant={isBlocked ? 'secondary' : 'danger'}>
              <span className="muted">Policy guardrail is active in live mode</span>
            </Button>
          </div>
        </div>
      ) : (
        <div className="guardrail-box">
          <div className="guardrail-head">
            <span>Policy Guardrail Demonstration (Cluster Boundary Rule)</span>
            <Badge tone={isBlocked ? 'danger' : 'ok'}>
              {isBlocked ? 'POLICY: BLOCKED' : 'POLICY: PASSED'}
            </Badge>
          </div>
          <p className="muted" style={{ fontSize: '12.5px', margin: 0 }}>
            Test ORBIT&apos;s fail-closed boundary: Requesting <code>scale_service</code> with 25 replicas (safe bound: 1–5).
          </p>
          <div className="guardrail-actions">
            <Button
              variant={isBlocked ? 'secondary' : 'danger'}
              onClick={() => toggleGuardrail()}
            >
              {isBlocked ? 'Reset to Safe Bound (3 replicas)' : 'Test Policy Guardrail (Request 25 Replicas)'}
            </Button>
            <span style={{ fontSize: '12px', color: isBlocked ? 'var(--danger)' : 'var(--text-muted)' }}>
              {isBlocked
                ? 'Guardrail active: Reasoning is not authorization. System fails closed.'
                : 'Cluster safety policy: maximum allowable replicas = 5.'}
            </span>
          </div>
        </div>
      )}

      {!approval ? (
        <EmptyState title="No approval requested" message="An approval request is created together with the recommendation." />
      ) : approval.status === 'PENDING' ? (
        <div className="approval-box">
          <div className="approval-head">
            <span>Decision required</span>
            <Badge tone="warn">PENDING</Badge>
          </div>
          <p className="muted">Requested {formatDateTime(approval.requestedAt)}. Review the evidence, diagnosis and risk above before deciding.</p>
          <label className="field-label" htmlFor="approval-comment">
            Comment (optional)
          </label>
          <textarea
            id="approval-comment"
            className="textarea"
            rows={2}
            value={comment}
            onChange={(event) => setComment(event.target.value)}
            placeholder="e.g. Approved after reviewing the evidence."
          />
          <div className="btn-row">
            <Button
              variant="primary"
              loading={busyKey === 'approve'}
              disabled={isBlocked || busyKey === 'approve'}
              title={isBlocked ? 'Approval blocked: action violates cluster safety policy.' : undefined}
              onClick={() => submit('approve')}
            >
              Approve
            </Button>
            <Button variant="danger" loading={busyKey === 'reject'} onClick={() => submit('reject')}>
              Reject
            </Button>
          </div>
          {isBlocked && (
            <p className="callout callout-danger" style={{ marginTop: 8 }}>
              <strong>Execution Blocked by Policy:</strong> The approval gate cannot approve this action while the policy check is BLOCKED. System fails closed.
            </p>
          )}
        </div>
      ) : (
        <div className="approval-box">
          <div className="approval-head">
            <span>Decision recorded</span>
            <Badge tone={statusTone(approval.status)}>{approval.status}</Badge>
          </div>
          <dl className="kv">
            <dt>Decided by</dt>
            <dd>{approval.decidedBy ?? '—'}</dd>
            <dt>Decided at</dt>
            <dd>{approval.decidedAt ? formatDateTime(approval.decidedAt) : '—'}</dd>
            <dt>Comment</dt>
            <dd>{approval.comment ?? '—'}</dd>
          </dl>
        </div>
    </Card>
  )
}
