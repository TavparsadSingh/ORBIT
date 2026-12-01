import { motion } from 'framer-motion'
import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { Badge } from '../components/Badge'
import { Button } from '../components/Button'
import { Card } from '../components/Card'
import { EmptyState } from '../components/EmptyState'
import { ErrorState } from '../components/ErrorState'
import { LiveTelemetryPill } from '../components/LiveTelemetryPill'
import { LoadingState } from '../components/LoadingState'
import { SystemHealthStrip } from '../components/SystemHealthStrip'
import { useToast } from '../components/toast/useToast'
import { UtilizationBar } from '../components/UtilizationBar'
import { NewIncidentModal } from '../components/incident/NewIncidentModal'
import { RegisterServiceModal } from '../components/service/RegisterServiceModal'
import { WorkflowLegend } from '../components/WorkflowLegend'
import { useAsyncData } from '../hooks/useAsyncData'
import { useLiveTelemetry } from '../hooks/useLiveTelemetry'
import { api } from '../services/api'
import type { Approval, Incident, IncidentSummary, ServiceSummary } from '../services/api/types'
import { formatDateTime } from '../utils/format'
import { statusTone, isMockMode } from '../utils/workflow'
import { isMockMode as isMockModeUtils } from '../utils/mockMode'

interface DashboardData {
  projectId: string | null
  services: ServiceSummary[]
  summaries: IncidentSummary[]
  approvals: Approval[]
  recentActions: Incident[]
  recentVerifications: Incident[]
}

const EMPTY: DashboardData = {
  projectId: null,
  services: [],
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

  const [servicesRes, incidentsRes, approvalsRes] = await Promise.all([
    api.getServices(projectId),
    api.getIncidents(projectId),
    api.getPendingApprovals(),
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
    summaries,
    approvals: approvalsRes.approvals,
    recentActions,
    recentVerifications,
  }
}

/** UI §5 — counts, service health, active incident, recent actions/outcomes. */
export default function DashboardPage() {
  const { data, error, loading, reload } = useAsyncData(loadDashboard, 'dashboard')
  const toast = useToast()
  const [showNewModal, setShowNewModal] = useState(false)
  const [showRegisterModal, setShowRegisterModal] = useState(false)
  const [liveServices, setLiveServices] = useState<ServiceSummary[] | null>(null)
  const [telemetryError, setTelemetryError] = useState(false)
  const [apiStatus, setApiStatus] = useState<'UP' | 'DOWN' | 'CHECKING'>('UP')
  const [lastSyncedAt, setLastSyncedAt] = useState<string | null>(null)
  const hadTelemetryErrorRef = useRef(false)
  const projectIdRef = useRef<string | null>(null)
  useEffect(() => {
    projectIdRef.current = data?.projectId ?? null
  }, [data?.projectId])

  useEffect(() => {
    if (typeof api.getHealth !== 'function') return
    let active = true
    api.getHealth()
      .then((res) => {
        if (active) setApiStatus(res.status === 'UP' ? 'UP' : 'DOWN')
      })
      .catch(() => {
        if (active) setApiStatus('DOWN')
      })
    return () => {
      active = false
    }
  }, [])

  const liveSync = useLiveTelemetry(async () => {
    const projectId = projectIdRef.current
    if (!projectId) return
    try {
      const response = await api.getServices(projectId)
      setLiveServices(response.services)
      setTelemetryError(false)
      setApiStatus('UP')
      setLastSyncedAt(new Date().toLocaleTimeString())
      hadTelemetryErrorRef.current = false
    } catch {
      setLiveServices((current) => (current ?? data?.services ?? []).map((service) => ({
        ...service,
        status: 'UNKNOWN',
        stale: true,
        reason: 'Health refresh failed',
      })))
      setTelemetryError(true)
      setApiStatus('DOWN')
      if (!hadTelemetryErrorRef.current) {
        hadTelemetryErrorRef.current = true
        toast.error({
          id: 'telemetry-refresh-failed',
          title: 'Telemetry Refresh Failed',
          message: 'Unable to reach control plane for live service metrics. Retrying automatically.',
        })
      }
    }
  })

  if (loading && !data) return <LoadingState message="Loading dashboard…" />
  if (error) return <ErrorState error={error} onRetry={reload} />
  if (!data) return null

  const { summaries, approvals, recentActions, recentVerifications, projectId } = data
  const services = (liveServices ?? data.services).map((service) => ({
    ...service,
    status: displayServiceStatus(service),
    // Show evidence freshness and source in live mode.
    isEvidenceFresh: !service.stale && service.observedAt !== null,
    sourceDisplay: isMockModeUtils()
      ? service.source ?? 'Source unknown'
      : service.source === 'KUBERNETES'
        ? 'Kubernetes (live)'
        : service.source ?? 'Source unknown',
  }))
  const active = summaries.filter((summary) => !isTerminal(summary.status))
  const healthy = services.filter((service) => service.status === 'HEALTHY').length
  const degraded = services.filter((service) => service.status === 'DEGRADED').length
  const unhealthy = services.filter((service) => service.status === 'UNHEALTHY').length
  const unknown = services.filter((service) => service.status === 'UNKNOWN').length
  const focus = active[0]

  return (
    <motion.div
      className="page stack"
      initial={{ opacity: 0, y: 10 }}
      animate={{ opacity: 1, y: 0 }}
      transition={{ duration: 0.25, ease: 'easeOut' }}
    >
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

      <SystemHealthStrip
        apiStatus={apiStatus}
        services={services}
        telemetryPaused={!liveSync.live}
        telemetryError={telemetryError}
        lastSyncedAt={lastSyncedAt}
      />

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
        <Stat label="Active incidents" value={active.length} tone={active.length > 0 ? 'warn' : 'ok'} />
        <Stat label="Pending approvals" value={approvals.length} tone={approvals.length > 0 ? 'warn' : 'ok'} />
      </div>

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
                    <span className="muted">{service.source === 'SIMULATOR' ? 'Simulated' : service.source ?? 'Source unknown'}</span>
                    <div className="service-live-metrics">
                      <UtilizationBar
                        label="CPU"
                        value={service.cpuPercent}
                        max={100}
                        text={service.cpuPercent == null ? 'Unavailable' : `${service.cpuPercent}%`}
                      />
                      <UtilizationBar
                        label="MEM"
                        value={service.memoryUsageMb}
                        max={service.memoryLimitMb}
                        text={service.memoryUsageMb == null || service.memoryLimitMb == null
                          ? 'Unavailable'
                          : `${service.memoryUsageMb}/${service.memoryLimitMb} MB`}
                      />
                    </div>
                    <Badge tone={statusTone(service.status)}>{service.status}</Badge>
                    <span className="muted">
                      {service.observedAt ? `Observed ${formatDateTime(service.observedAt)}` : 'No successful observation'}
                    </span>
                    {service.isEvidenceFresh && (
                      <span className="muted">
                        {service.sourceDisplay}
                      </span>
                    )}
                    {!service.isEvidenceFresh && service.stale && (
                      <span className="muted" style={{ color: 'var(--danger)' }}>
                        Stale evidence — last refresh failed
                      </span>
                    )}
                    {(service.status === 'UNKNOWN' || service.reason) && (
                      <span className="muted">{service.reason ?? 'Health is unavailable or expired.'}</span>
                    )}
                  </li>
                ))}
              </ul>
              <p className="muted">
                {healthy} healthy · {degraded} degraded · {unhealthy} unhealthy · {unknown} unknown
              </p>
              {telemetryError && <p role="alert">Health refresh failed. Current service states are unknown.</p>}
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
    </motion.div>
  )
}
