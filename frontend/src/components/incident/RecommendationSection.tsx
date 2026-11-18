import { Link } from 'react-router-dom'
import { Badge } from '../Badge'
import { Button } from '../Button'
import { Card } from '../Card'
import { EmptyState } from '../EmptyState'
import type { Incident } from '../../services/api/types'
import { statusTone } from '../../utils/status'
import { actionLabel } from '../../utils/workflow'

interface RecommendationSectionProps {
  incident: Incident
  busy: boolean
  onRecommend: () => void
}

/** UI §13 — proposed action, target, reason, risk, approval need, expectation. */
export function RecommendationSection({ incident, busy, onRecommend }: RecommendationSectionProps) {
  const canGenerate = incident.diagnosis !== null && incident.action === null
  const action = incident.action

  return (
    <Card
      title="4. Recommendation"
      actions={
        canGenerate && (
          <Button variant="primary" loading={busy} onClick={onRecommend}>
            Generate Recommendation
          </Button>
        )
      }
    >
      {!incident.diagnosis ? (
        <EmptyState
          title="No diagnosis yet"
          message="A recommendation is derived from the diagnosis — request the diagnosis first."
        />
      ) : !action ? (
        <EmptyState
          title="No recommendation yet"
          message="Generate a recommendation to see the proposed action, its risk level and expected verification."
        />
      ) : (
        <div className="recommendation">
          <dl className="kv">
            <dt>Recommended action</dt>
            <dd>
              <strong>{actionLabel(action.type)}</strong> <code>{action.type}</code>
            </dd>
            <dt>Target</dt>
            <dd>
              <Link to={`/services/${action.targetServiceId}`}>{action.targetServiceId}</Link>
            </dd>
            <dt>Risk</dt>
            <dd>
              <Badge tone={statusTone(action.riskLevel === 'HIGH' ? 'CRITICAL' : 'WARNING')}>
                {action.riskLevel}
              </Badge>
            </dd>
            <dt>Approval</dt>
            <dd>
              <Badge tone={action.approvalRequired ? 'warn' : 'neutral'}>
                {action.approvalRequired ? 'REQUIRED' : 'NOT REQUIRED'}
              </Badge>
            </dd>
            <dt>State</dt>
            <dd>
              <Badge tone={statusTone(action.state)}>{action.state}</Badge>
            </dd>
          </dl>
          <div className="diag-field">
            <span className="field-label">Reason</span>
            <p>{action.reason}</p>
          </div>
          <div className="diag-field">
            <span className="field-label">Expected verification</span>
            <p>{action.expectedVerification}</p>
          </div>
        </div>
      )}
    </Card>
  )
}
