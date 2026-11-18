import { Link } from 'react-router-dom'
import { Badge } from '../Badge'
import { Button } from '../Button'
import { Card } from '../Card'
import { EmptyState } from '../EmptyState'
import type { ActionState, Incident } from '../../services/api/types'
import { formatDateTime } from '../../utils/format'
import { statusTone } from '../../utils/status'
import { actionLabel } from '../../utils/workflow'

interface ExecutionSectionProps {
  incident: Incident
  busy: boolean
  onExecute: () => void
}

function executionResult(state: ActionState): string {
  switch (state) {
    case 'EXECUTED':
    case 'VERIFIED':
      return 'SUCCESS'
    case 'FAILED':
      return 'FAILED'
    case 'EXECUTING':
      return 'IN PROGRESS'
    case 'APPROVED':
      return 'AWAITING EXECUTION'
    default:
      return '—'
  }
}

/** UI §16 — approved action, target, execution state/result; success ≠ recovery. */
export function ExecutionSection({ incident, busy, onExecute }: ExecutionSectionProps) {
  const action = incident.action
  const approval = incident.approval

  if (!action) {
    return (
      <Card title="6. Execution">
        <EmptyState title="No approved action yet" message="Execution becomes possible only after policy approval." />
      </Card>
    )
  }

  return (
    <Card title="6. Execution">
      <dl className="kv">
        <dt>Action</dt>
        <dd>
          <strong>{actionLabel(action.type)}</strong> <code>{action.type}</code>
        </dd>
        <dt>Target</dt>
        <dd>
          <Link to={`/services/${action.targetServiceId}`}>{action.targetServiceId}</Link>
        </dd>
        <dt>Status</dt>
        <dd>
          <Badge tone={statusTone(action.state)}>{action.state}</Badge>
        </dd>
        <dt>Execution</dt>
        <dd>
          <Badge tone={statusTone(executionResult(action.state))}>{executionResult(action.state)}</Badge>
        </dd>
        <dt>Updated</dt>
        <dd>{formatDateTime(action.updatedAt)}</dd>
      </dl>

      {action.state === 'PENDING_APPROVAL' && (
        <p className="muted">Waiting for human approval before execution can start.</p>
      )}
      {approval?.status === 'REJECTED' && (
        <p className="callout callout-danger">Approval was rejected — this action will not be executed.</p>
      )}
      {action.state === 'APPROVED' && (
        <>
          <div className="btn-row">
            <Button
              variant="primary"
              loading={busy}
              disabled={action.policy.result === 'BLOCKED'}
              title={action.policy.result === 'BLOCKED' ? 'Execution blocked by cluster safety policy.' : undefined}
              onClick={onExecute}
            >
              Execute Action
            </Button>
          </div>
          {action.policy.result === 'BLOCKED' && (
            <p className="callout callout-danger" style={{ marginTop: 8 }}>
              <strong>Execution Blocked by Policy:</strong> The controlled tool layer refuses execution while policy check is BLOCKED. System fails closed.
            </p>
          )}
          <p className="muted">
            Execution runs through the controlled tool layer — the UI never issues arbitrary Kubernetes commands.
          </p>
        </>
      )}
      {(action.state === 'EXECUTED' || action.state === 'VERIFIED') && (
        <p className="callout callout-warn">
          Execution succeeded — recovery is still unconfirmed until post-action verification passes.
        </p>
      )}
    </Card>
  )
}
