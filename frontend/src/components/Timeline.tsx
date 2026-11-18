import type { AuditEvent } from '../services/api/types'
import { formatDay, formatTime } from '../utils/format'

interface TimelineProps {
  events: AuditEvent[]
}

/** Chronological audit timeline (UI §19). */
export function Timeline({ events }: TimelineProps) {
  return (
    <ol className="timeline">
      {events.map((event, index) => {
        const day = formatDay(event.timestamp)
        const showDay = index === 0 || formatDay(events[index - 1].timestamp) !== day
        return (
          <li key={event.id} className="timeline-item">
            <span className="timeline-marker" aria-hidden="true" />
            <div className="timeline-when">
              <time dateTime={event.timestamp} className="timeline-clock">
                {formatTime(event.timestamp)}
              </time>
              {showDay && <span className="timeline-day">{day}</span>}
            </div>
            <div className="timeline-what">
              <span className="timeline-label">{event.label}</span>
              {event.detail && <span className="timeline-detail">{event.detail}</span>}
            </div>
          </li>
        )
      })}
    </ol>
  )
}
