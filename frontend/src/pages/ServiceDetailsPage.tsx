import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { Badge } from '../components/Badge'
import { Button } from '../components/Button'
import { Card } from '../components/Card'
import { EmptyState } from '../components/EmptyState'
import { ErrorState } from '../components/ErrorState'
import { LoadingState } from '../components/LoadingState'
import { NoticeBar } from '../components/NoticeBar'
import { UtilizationBar } from '../components/UtilizationBar'
import { FaultInjector } from '../components/service/FaultInjector'
import { useAsyncData } from '../hooks/useAsyncData'
import { api } from '../services/api'
import type { IncidentSummary, ServiceDetails } from '../services/api/types'
import { formatDateTime } from '../utils/format'
import { statusTone } from '../utils/status'
import { isTerminal } from '../utils/workflow'

interface ServiceDetailsData {
  projectId: string | null
  service: ServiceDetails
  incidents: IncidentSummary[]
}

async function loadService(serviceId: string): Promise<ServiceDetailsData> {
  const [service, projects] = await Promise.all([api.getService(serviceId), api.getProjects()])
  const projectId = projects.projects[0]?.id ?? null
  const incidents = projectId
    ? (await api.getIncidents(projectId)).incidents.filter((incident) => incident.serviceId === serviceId)
    : []
  return { projectId, service, incidents }
}

/** UI §7 — context before investigation, with a clear path to Investigate. */
export default function ServiceDetailsPage() {
  const { serviceId = '' } = useParams()
  const navigate = useNavigate()
  const { data, error, loading, reload } = useAsyncData(() => loadService(serviceId), `service:${serviceId}`)
  const [creating, setCreating] = useState(false)
  const [actionError, setActionError] = useState<string | null>(null)

  if (loading && !data) return <LoadingState message="Loading service…" />
  if (error) return <ErrorState error={error} onRetry={reload} />
  if (!data) return null

  const { service, incidents, projectId } = data
  const active = incidents.find((incident) => !isTerminal(incident.status))
  const canInvestigate = service.status !== 'HEALTHY'

  const investigate = async () => {
    if (!projectId) return
    setCreating(true)
    setActionError(null)
    try {
      const created = await api.createIncident({
        projectId,
        serviceId: service.id,
        source: 'OPERATOR',
        description: `${service.name}: operator reported an operational problem.`,
      })
      navigate(`/incidents/${created.incidentId}`)
    } catch (reason) {
      setActionError(reason instanceof Error ? reason.message : 'Failed to create an incident.')
    } finally {
      setCreating(false)
    }
  }

  return (
    <div className="page stack">
      <div className="page-head page-head-row">
        <div>
          <h1>{service.name}</h1>
          <p className="page-sub">
            <code>{service.namespace}</code> · <code>{service.workload}</code>
          </p>
        </div>
        <Badge tone={statusTone(service.status)}>{service.status}</Badge>
      </div>

      {actionError && <NoticeBar tone="danger" text={actionError} onClose={() => setActionError(null)} />}

      <Card
        title="Service state"
        actions={
          <div className="btn-row">
            {active ? (
              <Link className="btn btn-primary" to={`/incidents/${active.id}`}>
                Open incident {active.id}
              </Link>
            ) : (
              <Button
                variant="primary"
                loading={creating}
                disabled={!canInvestigate}
                title={canInvestigate ? 'Create an investigation for this service' : 'No operational problem detected on this service.'}
                onClick={() => void investigate()}
              >
                Investigate
              </Button>
            )}
          </div>
        }
      >
        <div className="summary-grid">
          <dl className="kv">
            <dt>Namespace</dt>
            <dd>
              <code>{service.namespace}</code>
            </dd>
            <dt>Workload</dt>
            <dd>
              <code>{service.workload}</code>
            </dd>
            {service.deployment && (
              <>
                <dt>Image</dt>
                <dd>
                  <code>{service.deployment.image ?? '—'}</code>
                </dd>
                <dt>Revision</dt>
                <dd>
                  {service.deployment.revision}
                  {service.deployment.previousRevision !== null && (
                    <span className="muted"> (previous: {service.deployment.previousRevision})</span>
                  )}
                </dd>
              </>
            )}
          </dl>
          <dl className="kv">
            {service.deployment && (
              <>
                <dt>Replicas</dt>
                <dd>
                  {service.deployment.availableReplicas}/{service.deployment.replicas} available
                </dd>
                <dt>Deployment updated</dt>
                <dd>{service.deployment.updatedAt ? formatDateTime(service.deployment.updatedAt) : '—'}</dd>
              </>
            )}
            {service.health && (
              <>
                <dt>Ready replicas</dt>
                <dd>{service.health.readyReplicas}</dd>
                <dt>Restarts (last hour)</dt>
                <dd>{service.health.restartsLastHour}</dd>
                <dt>Last scanned</dt>
                <dd>{formatDateTime(service.health.lastScannedAt)}</dd>
              </>
            )}
          </dl>
        </div>

        <div className="util-row">
          <UtilizationBar
            label="CPU utilization"
            value={service.cpuPercent ?? 0}
            max={100}
            text={`${service.cpuPercent ?? 0}%`}
          />
          <UtilizationBar
            label="Memory utilization"
            value={service.memoryUsageMb ?? 0}
            max={service.memoryLimitMb ?? 512}
            text={`${service.memoryUsageMb ?? 0} / ${service.memoryLimitMb ?? 512} MB`}
          />
          <div className="util-restarts">
            <span className="util-label">Pod restarts</span>
            <span className={`restart-count ${(service.restartCount ?? 0) > 0 ? 'restart-count-warn' : ''}`}>
              {service.restartCount ?? service.health?.restartsLastHour ?? 0}
            </span>
          </div>
        </div>
      </Card>

      <FaultInjector serviceId={service.id} serviceName={service.name} onFaultInjected={reload} />

      <Card title="Related incidents">
        {incidents.length === 0 ? (
          <EmptyState title="No incidents for this service" message="Incidents created against this service are listed here." />
        ) : (
          <table className="table table-hover">
            <thead>
              <tr>
                <th>Incident</th>
                <th>Failure</th>
                <th>State</th>
                <th>Created</th>
                <th>Outcome</th>
              </tr>
            </thead>
            <tbody>
              {incidents.map((incident) => (
                <tr key={incident.id}>
                  <td>
                    <Link to={`/incidents/${incident.id}`}>{incident.id}</Link>
                  </td>
                  <td>
                    <code>{incident.failureType}</code>
                  </td>
                  <td>
                    <Badge tone={statusTone(incident.status)}>{incident.status}</Badge>
                  </td>
                  <td>{formatDateTime(incident.createdAt)}</td>
                  <td>{incident.outcome ?? <span className="muted">—</span>}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </Card>
    </div>
  )
}
