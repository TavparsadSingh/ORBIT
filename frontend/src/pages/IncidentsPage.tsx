import { useState } from 'react'
import { Link } from 'react-router-dom'
import { Badge } from '../components/Badge'
import { Button } from '../components/Button'
import { Card } from '../components/Card'
import { EmptyState } from '../components/EmptyState'
import { ErrorState } from '../components/ErrorState'
import { LoadingState } from '../components/LoadingState'
import { NewIncidentModal } from '../components/incident/NewIncidentModal'
import { PageTransition } from '../components/ui/PageTransition'
import { useAsyncData } from '../hooks/useAsyncData'
import { api } from '../services/api'
import type { IncidentState, IncidentSummary } from '../services/api/types'
import { formatDateTime } from '../utils/format'
import { statusTone } from '../utils/status'
import { isTerminal } from '../utils/workflow'

type IncidentFilter = 'ALL' | 'ACTIVE' | 'RESOLVED' | 'FAILED'

function matchesIncidentFilter(status: IncidentState, filter: IncidentFilter): boolean {
  if (filter === 'ALL') return true
  if (filter === 'ACTIVE') return !isTerminal(status)
  if (filter === 'RESOLVED') return status === 'RESOLVED' || status === 'SUCCESS'
  return status === 'FAILED' || status === 'REJECTED' || status === 'INCONCLUSIVE'
}

async function loadIncidents(): Promise<IncidentSummary[]> {
  const projects = await api.getProjects()
  const projectId = projects.projects[0]?.id
  if (!projectId) return []
  return (await api.getIncidents(projectId)).incidents
}

/** UI §8 — current and historical incidents with all required columns. */
export default function IncidentsPage() {
  const { data, error, loading, reload } = useAsyncData(loadIncidents, 'incidents')
  const [showNewModal, setShowNewModal] = useState(false)
  const [statusFilter, setStatusFilter] = useState<IncidentFilter>('ALL')
  const [query, setQuery] = useState('')

  if (loading && !data) return <LoadingState message="Loading incidents…" />
  if (error) return <ErrorState error={error} onRetry={reload} />
  if (!data) return null

  const normalizedQuery = query.trim().toLowerCase()
  const filtered = data.filter((incident) => {
    if (!matchesIncidentFilter(incident.status, statusFilter)) return false
    if (!normalizedQuery) return true
    return (
      incident.id.toLowerCase().includes(normalizedQuery) ||
      incident.serviceName.toLowerCase().includes(normalizedQuery) ||
      incident.failureType.toLowerCase().includes(normalizedQuery)
    )
  })

  return (
    <PageTransition>
      <div className="page-head page-head-row">
        <div>
          <h1>Incidents</h1>
          <p className="page-sub">Current and historical incidents with their workflow state and outcome.</p>
        </div>
        <Button variant="primary" onClick={() => setShowNewModal(true)}>
          + New Incident / NL Intent
        </Button>
      </div>

      <NewIncidentModal
        isOpen={showNewModal}
        onClose={() => setShowNewModal(false)}
      />

      {data.length > 0 && (
        <div className="filter-bar">
          <div className="filter-pills" role="group" aria-label="Filter incidents by status">
            {(['ALL', 'ACTIVE', 'RESOLVED', 'FAILED'] as const).map((key) => (
              <button
                key={key}
                type="button"
                className={statusFilter === key ? 'filter-pill filter-pill-active' : 'filter-pill'}
                aria-pressed={statusFilter === key}
                onClick={() => setStatusFilter(key)}
              >
                {key === 'ALL' ? 'All' : key === 'ACTIVE' ? 'Active' : key === 'RESOLVED' ? 'Resolved' : 'Failed / Rejected'}
              </button>
            ))}
          </div>
          <input
            type="search"
            className="input filter-search"
            placeholder="Search ID, service, failure…"
            aria-label="Search incidents"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
          />
        </div>
      )}

      <Card>
        {data.length === 0 ? (
          <EmptyState
            title="No incidents"
            message="Investigations created from a service page appear here."
          />
        ) : filtered.length === 0 ? (
          <EmptyState
            title="No matching incidents"
            message="No incidents match the current filter or search query."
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
              {filtered.map((incident) => (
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
    </PageTransition>
  )
}
