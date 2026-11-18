import { Link } from 'react-router-dom'
import { Badge } from '../components/Badge'
import { Card } from '../components/Card'
import { EmptyState } from '../components/EmptyState'
import { ErrorState } from '../components/ErrorState'
import { LoadingState } from '../components/LoadingState'
import { useAsyncData } from '../hooks/useAsyncData'
import { api } from '../services/api'
import type { IncidentSummary } from '../services/api/types'
import { formatDateTime } from '../utils/format'
import { statusTone } from '../utils/status'

async function loadIncidents(): Promise<IncidentSummary[]> {
  const projects = await api.getProjects()
  const projectId = projects.projects[0]?.id
  if (!projectId) return []
  return (await api.getIncidents(projectId)).incidents
}

/** UI §8 — current and historical incidents with all required columns. */
export default function IncidentsPage() {
  const { data, error, loading, reload } = useAsyncData(loadIncidents, 'incidents')

  if (loading && !data) return <LoadingState message="Loading incidents…" />
  if (error) return <ErrorState error={error} onRetry={reload} />
  if (!data) return null

  return (
    <div className="page stack">
      <div className="page-head">
        <h1>Incidents</h1>
        <p className="page-sub">Current and historical incidents with their workflow state and outcome.</p>
      </div>

      <Card>
        {data.length === 0 ? (
          <EmptyState
            title="No incidents"
            message="Investigations created from a service page appear here."
          />
        ) : (
          <table className="table table-hover">
            <thead>
              <tr>
                <th>Incident</th>
                <th>Service</th>
                <th>Failure</th>
                <th>Source</th>
                <th>State</th>
                <th>Created</th>
                <th>Outcome</th>
              </tr>
            </thead>
            <tbody>
              {data.map((incident) => (
                <tr key={incident.id}>
                  <td>
                    <Link to={`/incidents/${incident.id}`}>{incident.id}</Link>
                  </td>
                  <td>{incident.serviceName}</td>
                  <td>
                    <code>{incident.failureType}</code>
                  </td>
                  <td>{incident.source}</td>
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
