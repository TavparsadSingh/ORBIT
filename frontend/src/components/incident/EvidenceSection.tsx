import type { ReactNode } from 'react'
import { Badge } from '../Badge'
import { Button } from '../Button'
import { Card } from '../Card'
import { EmptyState } from '../EmptyState'
import type { EvidenceBundle, Incident } from '../../services/api/types'
import { formatDateTime, formatTime } from '../../utils/format'
import { statusTone } from '../../utils/status'

interface EvidenceSectionProps {
  incident: Incident
  busy: boolean
  onCollect: () => void
}

function EvidenceBlock({ label, children }: { label: string; children: ReactNode }) {
  return (
    <details className="ev-block" open>
      <summary>{label}</summary>
      <div className="ev-body">{children}</div>
    </details>
  )
}

function DeploymentDetails({ evidence }: { evidence: EvidenceBundle }) {
  const deployment = evidence.deployment
  return (
    <dl className="kv">
      <dt>Workload</dt>
      <dd>
        <code>deployment/{deployment.name}</code>
      </dd>
      <dt>Image</dt>
      <dd>
        <code>{deployment.image}</code>
      </dd>
      <dt>Revision</dt>
      <dd>
        {deployment.revision}
        {deployment.previousRevision !== null && <span className="muted"> (previous: {deployment.previousRevision})</span>}
      </dd>
      <dt>Replicas</dt>
      <dd>
        {deployment.availableReplicas}/{deployment.replicas} available
      </dd>
      <dt>Updated</dt>
      <dd>{formatDateTime(deployment.updatedAt)}</dd>
    </dl>
  )
}

/** UI §11 — evidence categories inspectable, with per-category expand/collapse. */
export function EvidenceSection({ incident, busy, onCollect }: EvidenceSectionProps) {
  const evidence = incident.evidence

  return (
    <Card
      title="2. Evidence"
      actions={
        !evidence && (
          <Button variant="primary" loading={busy} onClick={onCollect}>
            Collect Evidence
          </Button>
        )
      }
    >
      {!evidence ? (
        <EmptyState
          title="No evidence collected yet"
          message="Evidence must exist before a diagnosis — every diagnosis references the evidence that supports it."
        />
      ) : (
        <div className="evidence-blocks">
          <EvidenceBlock label="Kubernetes State">
            <table className="table">
              <thead>
                <tr>
                  <th>Pod</th>
                  <th>Phase</th>
                  <th>Ready</th>
                  <th>Restarts</th>
                  <th>Reason</th>
                </tr>
              </thead>
              <tbody>
                {evidence.kubernetes.pods.map((pod) => (
                  <tr key={pod.name}>
                    <td className="mono">{pod.name}</td>
                    <td>{pod.phase}</td>
                    <td>{pod.ready}</td>
                    <td>{pod.restarts}</td>
                    <td>{pod.reason ?? '—'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
            {evidence.kubernetes.notes && <p className="muted">{evidence.kubernetes.notes}</p>}
          </EvidenceBlock>

          <EvidenceBlock label="Kubernetes Events">
            <table className="table">
              <thead>
                <tr>
                  <th>Time</th>
                  <th>Type</th>
                  <th>Reason</th>
                  <th>Message</th>
                </tr>
              </thead>
              <tbody>
                {evidence.events.map((event, index) => (
                  <tr key={`${event.time}-${index}`}>
                    <td>
                      <time title={event.time}>{formatTime(event.time)}</time>
                    </td>
                    <td>
                      <Badge tone={event.type === 'Warning' ? 'warn' : 'neutral'}>{event.type}</Badge>
                    </td>
                    <td className="mono">{event.reason}</td>
                    <td>{event.message}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </EvidenceBlock>

          <EvidenceBlock label="Application Logs">
            <table className="table">
              <thead>
                <tr>
                  <th>Time</th>
                  <th>Level</th>
                  <th>Message</th>
                </tr>
              </thead>
              <tbody>
                {evidence.logs.map((log, index) => (
                  <tr key={`${log.time}-${index}`}>
                    <td>
                      <time title={log.time}>{formatTime(log.time)}</time>
                    </td>
                    <td>
                      <Badge tone={statusTone(log.level)}>{log.level}</Badge>
                    </td>
                    <td className="mono">{log.message}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </EvidenceBlock>

          <EvidenceBlock label="Prometheus Metrics">
            <table className="table">
              <thead>
                <tr>
                  <th>Metric</th>
                  <th>Value</th>
                  <th>State</th>
                </tr>
              </thead>
              <tbody>
                {evidence.metrics.summary.map((metric) => (
                  <tr key={metric.name}>
                    <td className="mono">{metric.name}</td>
                    <td className="mono">{metric.value}</td>
                    <td>
                      <Badge tone={statusTone(metric.state)}>{metric.state}</Badge>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </EvidenceBlock>

          <EvidenceBlock label="Deployment Information">
            <DeploymentDetails evidence={evidence} />
          </EvidenceBlock>
        </div>
      )}
    </Card>
  )
}
