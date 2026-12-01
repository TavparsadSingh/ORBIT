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

const SEVERITY_TOKEN = /(ERROR|WARN|WARNING|OOMKilled|BackOff|CrashLoopBackOff|OutOfMemoryError|Failed|panic)/g
const SEVERITY_TOKENS = new Set([
  'ERROR',
  'WARN',
  'WARNING',
  'OOMKilled',
  'BackOff',
  'CrashLoopBackOff',
  'OutOfMemoryError',
  'Failed',
  'panic',
])

/** Highlights severity tokens inline so incoming telemetry is instantly scannable. */
function highlightSeverity(text: string): ReactNode[] {
  return text.split(SEVERITY_TOKEN).map((part, index) =>
    SEVERITY_TOKENS.has(part) ? (
      <mark key={`${part}-${index}`} className="log-hl">
        {part}
      </mark>
    ) : (
      <span key={`${part}-${index}`}>{part}</span>
    ),
  )
}

function logLineTone(level: string, message: string): string {
  const upper = `${level} ${message}`.toUpperCase()
  if (upper.includes('ERROR') || upper.includes('OOMKILLED') || upper.includes('PANIC')) return 'danger'
  if (upper.includes('WARN') || upper.includes('BACKOFF')) return 'warn'
  return 'info'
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
      <dd>{deployment.updatedAt ? formatDateTime(deployment.updatedAt) : 'Unavailable'}</dd>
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
            <div className="log-viewer" role="log" aria-label="Kubernetes events terminal">
              <div className="log-viewer-head">
                <span>kubectl get events -n {incident.namespace} --sort-by=.lastTimestamp</span>
                <span className="log-count">{evidence.events.length} events</span>
              </div>
              {evidence.events.map((event, index) => {
                const tone = event.type === 'Warning' ? 'warn' : 'info'
                return (
                  <div key={`${event.time}-${index}`} className={`log-line log-line-${tone}`}>
                    <time className="log-time" title={event.time}>
                      {formatTime(event.time)}
                    </time>
                    <span className={`log-level log-level-${tone}`}>{event.type === 'Warning' ? 'WARN' : 'INFO'}</span>
                    <span className="log-reason">{event.reason}</span>
                    <span className="log-msg">{highlightSeverity(event.message)}</span>
                  </div>
                )
              })}
            </div>
          </EvidenceBlock>

          <EvidenceBlock label="Application Logs">
            <div className="log-viewer" role="log" aria-label="Container logs terminal">
              <div className="log-viewer-head">
                <span>kubectl logs {evidence.kubernetes.pods[0]?.name ?? 'pod'} --tail=15</span>
                <span className="log-count">{evidence.logs.length} lines</span>
              </div>
              {evidence.logs.map((log, index) => {
                const tone = logLineTone(log.level, log.message)
                return (
                  <div key={`${log.time}-${index}`} className={`log-line log-line-${tone}`}>
                    <time className="log-time" title={log.time}>
                      {formatTime(log.time)}
                    </time>
                    <span className={`log-level log-level-${tone}`}>{log.level}</span>
                    <span className="log-msg">{highlightSeverity(log.message)}</span>
                  </div>
                )
              })}
            </div>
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
