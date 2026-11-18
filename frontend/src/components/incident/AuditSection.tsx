import { Card } from '../Card'
import { EmptyState } from '../EmptyState'
import { LoadingState } from '../LoadingState'
import { Timeline } from '../Timeline'
import type { AuditEvent } from '../../services/api/types'

interface AuditSectionProps {
  events: AuditEvent[]
  loading: boolean
}

/** UI §19 — chronological timeline reconstructing what happened. */
export function AuditSection({ events, loading }: AuditSectionProps) {
  return (
    <Card
      title="8. Audit History"
      actions={events.length > 0 ? <span className="muted">{events.length} events</span> : null}
    >
      {loading && events.length === 0 ? (
        <LoadingState message="Loading audit history…" />
      ) : events.length === 0 ? (
        <EmptyState title="No audit entries yet" message="Audit events are appended as the workflow progresses." />
      ) : (
        <Timeline events={events} />
      )}
    </Card>
  )
}
