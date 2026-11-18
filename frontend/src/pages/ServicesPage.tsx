import { useState } from 'react'
import { Link } from 'react-router-dom'
import { Badge } from '../components/Badge'
import { Button } from '../components/Button'
import { Card } from '../components/Card'
import { EmptyState } from '../components/EmptyState'
import { ErrorState } from '../components/ErrorState'
import { LoadingState } from '../components/LoadingState'
import { RegisterServiceModal } from '../components/service/RegisterServiceModal'
import { useAsyncData } from '../hooks/useAsyncData'
import { api } from '../services/api'
import type { IncidentSummary, ServiceDetails } from '../services/api/types'
import { statusTone } from '../utils/status'
import { isTerminal } from '../utils/workflow'

interface ServicesData {
  services: ServiceDetails[]
  incidents: IncidentSummary[]
}

async function loadServices(): Promise<ServicesData> {
  const projects = await api.getProjects()
  const projectId = projects.projects[0]?.id
  if (!projectId) return { services: [], incidents: [] }

  const [servicesRes, incidentsRes] = await Promise.all([
    api.getServices(projectId),
    api.getIncidents(projectId),
  ])
  const services = await Promise.all(servicesRes.services.map((summary) => api.getService(summary.id)))
  return { services, incidents: incidentsRes.incidents }
}

/** UI §6 — name, namespace, status, deployment/version, active incident. */
export default function ServicesPage() {
  const { data, error, loading, reload } = useAsyncData(loadServices, 'services')
  const [showRegisterModal, setShowRegisterModal] = useState(false)

  if (loading && !data) return <LoadingState message="Loading services…" />
  if (error) return <ErrorState error={error} onRetry={reload} />
  if (!data) return null

  const activeIncidentByService = new Map<string, IncidentSummary>()
  for (const incident of data.incidents) {
    if (!isTerminal(incident.status)) activeIncidentByService.set(incident.serviceId, incident)
  }

  return (
    <div className="page stack">
      <div className="page-head page-head-row">
        <div>
          <h1>Services</h1>
          <p className="page-sub">Registered Phase 1 services and their current operational state.</p>
        </div>
        <Button variant="primary" onClick={() => setShowRegisterModal(true)}>
          + Register Service
        </Button>
      </div>

      <RegisterServiceModal
        isOpen={showRegisterModal}
        onClose={() => setShowRegisterModal(false)}
        onServiceCreated={reload}
      />

      <Card>
        {data.services.length === 0 ? (
          <EmptyState title="No services registered" message="Services appear here once registered with ORBIT." />
        ) : (
          <table className="table table-hover">
            <thead>
              <tr>
                <th>Service</th>
                <th>Namespace</th>
                <th>Status</th>
                <th>Deployment</th>
                <th>Incident</th>
              </tr>
            </thead>
            <tbody>
              {data.services.map((service) => {
                const incident = activeIncidentByService.get(service.id)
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
    </div>
  )
}
