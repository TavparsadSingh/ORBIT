import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { Badge } from '../components/Badge'
import { Button } from '../components/Button'
import { Card } from '../components/Card'
import { EmptyState } from '../components/EmptyState'
import { ErrorState } from '../components/ErrorState'
import { LiveTelemetryPill } from '../components/LiveTelemetryPill'
import { LoadingState } from '../components/LoadingState'
import { UtilizationBar } from '../components/UtilizationBar'
import { NewIncidentModal } from '../components/incident/NewIncidentModal'
import { RegisterServiceModal } from '../components/service/RegisterServiceModal'
import { WorkflowLegend } from '../components/WorkflowLegend'
import { useAsyncData } from '../hooks/useAsyncData'
import { useLiveTelemetry } from '../hooks/useLiveTelemetry'
import { api } from '../services/api'
import type { Approval, ClusterTarget, Incident, IncidentSummary, ServiceSummary } from '../services/api/types'
import { formatDateTime } from '../utils/format'
import { statusTone } from '../utils/status'
import { actionLabel, currentStageName, isTerminal, verificationLabel } from '../utils/workflow'

interface DashboardData {
  projectId: string | null
  services: ServiceSummary[]
  targets: ClusterTarget[]
  summaries: IncidentSummary[]
  approvals: Approval[]
  recentActions: Incident[]
  recentVerifications: Incident[]
}

const EMPTY: DashboardData = {
  projectId: null,
  services: [],
  targets: [],
  summaries: [],
  approvals: [],
  recentActions: [],
  recentVerifications: [],
}

function Stat({ label, value, tone = 'neutral' }: { label: string; value: number; tone?: 'ok' | 'warn' | 'neutral' }) {
  return (
    <div className={`stat stat-${tone}`}>
      <span className="stat-value">{value}</span>
      <span className="stat-label">{label}</span>
    </div>
  )
}

async function loadDashboard(): Promise<DashboardData> {
  const projects = await api.getProjects()
  const projectId = projects.projects[0]?.id ?? null
  if (!projectId) return EMPTY

  const [servicesRes, incidentsRes, approvalsRes, targetsRes] = await Promise.all([
    api.getServices(projectId),
    api.getIncidents(projectId),
    api.getPendingApprovals(),
    api.getClusterTargets(projectId),
  ])
  const summaries = incidentsRes.incidents
  const incidents = await Promise.all(summaries.map((summary) => api.getIncident(summary.id)))

  const recentActions = incidents
    .filter((incident) => incident.action !== null)
    .sort((a, b) => ((a.action?.updatedAt ?? '') < (b.action?.updatedAt ?? '') ? 1 : -1))
    .slice(0, 5)
  const recentVerifications = incidents
    .filter((incident) => incident.verification !== null)
    .sort((a, b) => ((a.verification?.completedAt ?? '') < (b.verification?.completedAt ?? '') ? 1 : -1))
    .slice(0, 5)

  return {
    projectId,
    services: servicesRes.services,
    targets: targetsRes.targets,
    summaries,
    approvals: approvalsRes.approvals,
    recentActions,
    recentVerifications,
  }
}

/** UI §5 — counts, service health, active incident, recent actions/outcomes. */
export default function DashboardPage() {
  const { data, error, loading, reload } = useAsyncData(loadDashboard, 'dashboard')
  const [showNewModal, setShowNewModal] = useState(false)
  const [showRegisterModal, setShowRegisterModal] = useState(false)
  const [liveServices, setLiveServices] = useState<ServiceSummary[] | null>(null)
  const projectIdRef = useRef<string | null>(null)
  useEffect(() => {
    projectIdRef.current = data?.projectId ?? null
  }, [data?.projectId])

  const liveSync = useLiveTelemetry(async () => {
    const projectId = projectIdRef.current
    if (!projectId) return
    const response = await api.getServices(projectId)
    setLiveServices(response.services)
  })

  if (loading && !data) return <LoadingState message="Loading dashboard…" />
  if (error) return <ErrorState error={error} onRetry={reload} />
  if (!data) return null

  const { summaries, approvals, recentActions, recentVerifications, projectId, targets } = data
  const services = liveServices ?? data.services
  const active = summaries.filter((summary) => !isTerminal(summary.status))
  const healthy = services.filter((service) => service.status === 'HEALTHY').length
  const degraded = services.filter((service) => service.status === 'DEGRADED').length
  const unhealthy = services.filter((service) => service.status === 'UNHEALTHY').length
  const focus = active[0]

  return (
    <div className="page stack">
      <div className="page-head page-head-row">
        <div>
          <h1>Dashboard</h1>
          <p className="page-sub">Operational overview — services, incidents, approvals, recovery outcomes.</p>
        </div>
        <div style={{ display: 'flex', gap: '0.6rem', alignItems: 'center', flexWrap: 'wrap' }}>
          <LiveTelemetryPill live={liveSync.live} onToggle={liveSync.toggle} />
          <Button variant="ghost" onClick={() => setShowRegisterModal(true)}>
            + Register Service
          </Button>
          <Button variant="primary" onClick={() => setShowNewModal(true)}>
            + New Incident / NL Intent
          </Button>
        </div>
      </div>

      <RegisterServiceModal
        isOpen={showRegisterModal}
        onClose={() => setShowRegisterModal(false)}
        onServiceCreated={reload}
      />

      <NewIncidentModal
        isOpen={showNewModal}
        onClose={() => setShowNewModal(false)}
        projectId={projectId ?? 'project-1'}
      />

      <div className="stat-row">
        <Stat label="Services" value={services.length} />
        <Stat label="Cluster targets" value={targets.length} />
        <Stat label="Active incidents" value={active.length} tone={active.length > 0 ? 'warn' : 'ok'} />
        <Stat label="Pending approvals" value={approvals.length} tone={approvals.length > 0 ? 'warn' : 'ok'} />
      </div>

      <Card title="Cluster targets" actions={<span className="muted">Read-only kubeconfig mounts</span>}>
        {targets.length === 0 ? (
          <EmptyState title="No cluster targets" message="A project admin must add and enable a target before Services can be observed." />
        ) : (
          <ul className="service-list">
            {targets.map((target) => (
              <li key={target.id} className="service-list-item">
                <strong>{target.name}</strong>
                <span className="muted mono">{target.contextName}</span>
                <span className="muted">{target.allowedNamespaces.join(', ')}</span>
                <Badge tone={target.enabled ? 'ok' : 'warn'}>{target.enabled ? 'ENABLED' : 'DISABLED'}</Badge>
              </li>
            ))}
          </ul>
        )}
      </Card>

      <div className="grid-2">
        <Card title="Services" actions={<Link className="link" to="/services">View all</Link>}>
          {services.length === 0 ? (
            <EmptyState title="No services registered" message="Phase 1 services appear here once registered." />
          ) : (
            <>
              <ul className="service-list">
                {services.map((service) => (
                  <li key={service.id} className="service-list-item">
                    <Link to={`/services/${service.id}`}>{service.name}</Link>
                    <span className="muted">{service.namespace}</span>
                    <div className="service-live-metrics">
                      <UtilizationBar
                        label="CPU"
                        value={service.cpuPercent ?? 0}
                        max={100}
                        text={`${service.cpuPercent ?? 0}%`}
                      />
                      <UtilizationBar
                        label="MEM"
                        value={service.memoryUsageMb ?? 0}
                        max={service.memoryLimitMb ?? 512}
                        text={`${service.memoryUsageMb ?? 0}/${service.memoryLimitMb ?? 512} MB`}
                      />
                    </div>
                    <Badge tone={statusTone(service.status)}>{service.status}</Badge>
                  </li>
                ))}
              </ul>
              <p className="muted">
                {healthy} healthy · {degraded} degraded · {unhealthy} unhealthy
              </p>
            </>
          )}
        </Card>

        <Card title="Active incident" actions={<Link className="link" to="/incidents">All incidents</Link>}>
          {!focus ? (
            <EmptyState title="No active incidents" message="Every known incident has reached a final state." />
          ) : (
            <div className="active-incident">
              <div className="active-incident-head">
                <Link to={`/incidents/${focus.id}`}>
                  <strong>{focus.id}</strong>
                </Link>
                <span className="muted">{focus.serviceName}</span>
                <Badge tone={statusTone(focus.status)}>{focus.status}</Badge>
              </div>
              <code>{focus.failureType}</code>
              <p className="active-incident-stage">{currentStageName(focus.status)}</p>
              <Link className="btn btn-primary" to={`/incidents/${focus.id}`}>
                Open incident
              </Link>
            </div>
          )}
          {active.length > 1 && (
            <p className="muted">
              +{active.length - 1} more in <Link to="/incidents">Incidents</Link>
            </p>
          )}
        </Card>
      </div>

      <div className="grid-2">
        <Card title="Recent actions">
          {recentActions.length === 0 ? (
            <EmptyState title="No actions yet" message="Approved actions appear here with their execution state." />
          ) : (
            <table className="table">
              <thead>
                <tr>
                  <th>Incident</th>
                  <th>Action</th>
                  <th>Target</th>
                  <th>State</th>
                  <th>Updated</th>
                </tr>
              </thead>
              <tbody>
                {recentActions.map((incident) => {
                  const action = incident.action
                  if (!action) return null
                  return (
                    <tr key={incident.id}>
                      <td>
                        <Link to={`/incidents/${incident.id}`}>{incident.id}</Link>
                      </td>
                      <td>{actionLabel(action.type)}</td>
                      <td>{action.targetServiceId}</td>
                      <td>
                        <Badge tone={statusTone(action.state)}>{action.state}</Badge>
                      </td>
                      <td>{formatDateTime(action.updatedAt)}</td>
                    </tr>
                  )
                })}
              </tbody>
            </table>
          )}
        </Card>

        <Card title="Recent verification outcomes">
          {recentVerifications.length === 0 ? (
            <EmptyState title="No verifications yet" message="Post-action verification results appear here." />
          ) : (
            <table className="table">
              <thead>
                <tr>
                  <th>Incident</th>
                  <th>Service</th>
                  <th>Outcome</th>
                  <th>Completed</th>
                </tr>
              </thead>
              <tbody>
                {recentVerifications.map((incident) => {
                  const verification = incident.verification
                  if (!verification) return null
                  return (
                    <tr key={incident.id}>
                      <td>
                        <Link to={`/incidents/${incident.id}`}>{incident.id}</Link>
                      </td>
                      <td>{incident.serviceName}</td>
                      <td>
                        <Badge tone={statusTone(verification.status)}>{verificationLabel(verification.status)}</Badge>
                      </td>
                      <td>{formatDateTime(verification.completedAt)}</td>
                    </tr>
                  )
                })}
              </tbody>
            </table>
          )}
        </Card>
      </div>

      <Card title="Workflow">
        <WorkflowLegend />
      </Card>
    </div>
  )
}
