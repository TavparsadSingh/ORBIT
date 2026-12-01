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
import { RegisterServiceModal } from '../components/service/RegisterServiceModal'
import { PageTransition } from '../components/ui/PageTransition'
import { useAsyncData } from '../hooks/useAsyncData'
import { useLiveTelemetry } from '../hooks/useLiveTelemetry'
import { api } from '../services/api'
import type { IncidentSummary, ServiceDetails, ServiceStatus } from '../services/api/types'
import { statusTone } from '../utils/status'
import { isTerminal } from '../utils/workflow'

type ServiceFilter = 'ALL' | 'HEALTHY' | 'DEGRADED' | 'UNHEALTHY'

function matchesServiceFilter(status: ServiceStatus, filter: ServiceFilter): boolean {
  if (filter === 'ALL') return true
  if (filter === 'HEALTHY') return status === 'HEALTHY'
  if (filter === 'DEGRADED') return status === 'DEGRADED'
  return status === 'UNHEALTHY' || status === 'UNKNOWN'
}

interface ServicesData {
  projectId: string | null
  services: ServiceDetails[]
  incidents: IncidentSummary[]
}

async function loadServices(): Promise<ServicesData> {
  const projects = await api.getProjects()
  const projectId = projects.projects[0]?.id ?? null
  if (!projectId) return { projectId: null, services: [], incidents: [] }

  const [servicesRes, incidentsRes] = await Promise.all([
    api.getServices(projectId),
    api.getIncidents(projectId),
  ])
  const services = await Promise.all(servicesRes.services.map((summary) => api.getService(summary.id)))
  return { projectId, services, incidents: incidentsRes.incidents }
}

/** UI §6 — name, namespace, status, deployment/version, active incident. */
export default function ServicesPage() {
  const { data, error, loading, reload } = useAsyncData(loadServices, 'services')
  const [showRegisterModal, setShowRegisterModal] = useState(false)
  const [liveData, setLiveData] = useState<ServicesData | null>(null)
  const [statusFilter, setStatusFilter] = useState<ServiceFilter>('ALL')
  const [query, setQuery] = useState('')
  const projectIdRef = useRef<string | null>(null)
  useEffect(() => {
    projectIdRef.current = data?.projectId ?? null
  }, [data?.projectId])

  const liveSync = useLiveTelemetry(async () => {
    if (!projectIdRef.current) return
    const fresh = await loadServices()
    setLiveData(fresh)
  })

  if (loading && !data) return <LoadingState message="Loading services…" />
  if (error) return <ErrorState error={error} onRetry={reload} />
  if (!data) return null

  const view = liveData ?? data
  const activeIncidentByService = new Map<string, IncidentSummary>()
  for (const incident of view.incidents) {
    if (!isTerminal(incident.status)) activeIncidentByService.set(incident.serviceId, incident)
  }

  const normalizedQuery = query.trim().toLowerCase()
  const filteredServices = view.services.filter((service) => {
    if (!matchesServiceFilter(service.status, statusFilter)) return false
    if (!normalizedQuery) return true
    return (
      service.name.toLowerCase().includes(normalizedQuery) ||
      service.namespace.toLowerCase().includes(normalizedQuery) ||
      service.deployment.image.toLowerCase().includes(normalizedQuery)
    )
  })

  return (
    <PageTransition>
      <div className="page-head page-head-row">
        <div>
          <h1>Services</h1>
          <p className="page-sub">Registered Phase 1 services and their current operational state.</p>
        </div>
        <div style={{ display: 'flex', gap: '0.6rem', alignItems: 'center', flexWrap: 'wrap' }}>
          <LiveTelemetryPill live={liveSync.live} onToggle={liveSync.toggle} />
          <Button variant="primary" onClick={() => setShowRegisterModal(true)}>
            + Register Service
          </Button>
        </div>
      </div>

      <RegisterServiceModal
        isOpen={showRegisterModal}
        onClose={() => setShowRegisterModal(false)}
        onServiceCreated={reload}
      />

      {view.services.length > 0 && (
        <div className="filter-bar">
          <div className="filter-pills" role="group" aria-label="Filter services by health status">
            {(['ALL', 'HEALTHY', 'DEGRADED', 'UNHEALTHY'] as const).map((key) => (
              <button
                key={key}
                type="button"
                className={statusFilter === key ? 'filter-pill filter-pill-active' : 'filter-pill'}
                aria-pressed={statusFilter === key}
                onClick={() => setStatusFilter(key)}
              >
                {key === 'ALL' ? 'All' : key === 'HEALTHY' ? 'Healthy' : key === 'DEGRADED' ? 'Degraded' : 'Unhealthy'}
              </button>
            ))}
          </div>
          <input
            type="search"
            className="input filter-search"
            placeholder="Search service, namespace, image…"
            aria-label="Search services"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
          />
        </div>
      )}

      <Card>
        {view.services.length === 0 ? (
          <EmptyState title="No services registered" message="Services appear here once registered with ORBIT." />
        ) : filteredServices.length === 0 ? (
          <EmptyState
            title="No matching services"
            message="No services match the current status filter or search query."
            action={
              <Button
                variant="ghost"
                onClick={() => {
                  setStatusFilter('ALL')
                  setQuery('')
                }}
              >
                Clear filters
              </Button>
            }
          />
        ) : (
          <table className="table table-hover">
            <thead>
              <tr>
                <th>Service</th>
                <th>Namespace</th>
                <th>Status</th>
                <th>CPU</th>
                <th>Memory</th>
                <th>Restarts</th>
                <th>Deployment</th>
                <th>Incident</th>
              </tr>
            </thead>
            <tbody>
              {filteredServices.map((service) => {
                const incident = activeIncidentByService.get(service.id)
                const restarts = service.restartCount ?? service.health.restartsLastHour
                return (
                  <tr key={service.id}>
                    <td>
                      <Link to={`/services/${service.id}`}>{service.name}</Link>
                    </td>
                    <td>
                      <code>{service.namespace}</code>
                    </td>
                    <td>
                      <Badge tone={statusTone(service.status)}>{service.status}</Badge>
                    </td>
                    <td className="util-cell">
                      <UtilizationBar
                        label="CPU"
                        value={service.cpuPercent ?? 0}
                        max={100}
                        text={`${service.cpuPercent ?? 0}%`}
                      />
                    </td>
                    <td className="util-cell">
                      <UtilizationBar
                        label="MEM"
                        value={service.memoryUsageMb ?? 0}
                        max={service.memoryLimitMb ?? 512}
                        text={`${service.memoryUsageMb ?? 0}/${service.memoryLimitMb ?? 512} MB`}
                      />
                    </td>
                    <td>
                      <span className={`restart-count ${restarts > 0 ? 'restart-count-warn' : ''}`}>
                        {restarts}
                      </span>
                    </td>
                    <td className="mono">{service.deployment.image}</td>
                    <td>
                      {incident ? (
                        <Link to={`/incidents/${incident.id}`}>
                          <Badge tone={statusTone(incident.status)}>{incident.failureType}</Badge>
                        </Link>
                      ) : (
                        <span className="muted">—</span>
                      )}
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        )}
      </Card>
    </PageTransition>
  )
}
