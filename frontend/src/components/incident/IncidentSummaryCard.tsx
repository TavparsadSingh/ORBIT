import { Link } from 'react-router-dom'
import { Badge } from '../Badge'
import { Card } from '../Card'
import { WorkflowStepper } from '../WorkflowStepper'
import type { Incident } from '../../services/api/types'
import { formatDateTime } from '../../utils/format'
import { statusTone } from '../../utils/status'
import { currentStageName, workflowStages } from '../../utils/workflow'

interface IncidentSummaryCardProps {
  incident: Incident
}

/** Header block — UI §10: id, service, namespace, failure, state, time, stage. */
export function IncidentSummaryCard({ incident }: IncidentSummaryCardProps) {
  return (
    <Card
      title={
        <span className="incident-heading">
          1. Incident <span className="mono">{incident.id}</span>
        </span>
      }
      actions={<Badge tone={statusTone(incident.status)}>{incident.status}</Badge>}
    >
      <div className="summary-grid">
        <dl className="kv">
          <dt>Service</dt>
          <dd>
            <Link to={`/services/${incident.serviceId}`}>{incident.serviceName}</Link>
          </dd>
          <dt>Namespace</dt>
          <dd>
            <code>{incident.namespace}</code>
          </dd>
          <dt>Failure type</dt>
          <dd>
            <code>{incident.failureType}</code>
          </dd>
          <dt>Source</dt>
          <dd>{incident.source}</dd>
        </dl>
        <dl className="kv">
          <dt>Created</dt>
          <dd>{formatDateTime(incident.createdAt)}</dd>
          <dt>Current stage</dt>
          <dd>
            <strong>{currentStageName(incident.status)}</strong>
          </dd>
          <dt>Outcome</dt>
          <dd>{incident.outcome ?? '—'}</dd>
        </dl>
      </div>
      <p className="summary-desc">{incident.description}</p>
      <WorkflowStepper stages={workflowStages(incident)} current={currentStageName(incident.status)} />
    </Card>
  )
}
