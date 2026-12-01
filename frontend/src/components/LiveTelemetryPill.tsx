import { isMockMode } from '../utils/mockMode'

interface Props {
  live: boolean
  onToggle: () => void
  intervalSeconds?: number
}

/** Dashboard / Services header pill: pulsing live indicator + pause/resume control.
 *  Shows LIVE or SIMULATOR status clearly. */
export function LiveTelemetryPill({ live, onToggle, intervalSeconds = 3 }: Props) {
  const modeLabel = isMockMode()
    ? 'SIMULATOR • '
    : ''
  const modeClass = isMockMode() ? 'live-pill-sim' : live ? 'live-pill-on' : 'live-pill-off'
  return (
    <span className={`live-pill ${modeClass}`}>
      <span className={`live-dot ${live ? 'live-dot-on' : ''}`} aria-hidden="true" />
      <span className="live-label">
        {modeLabel}LIVE TELEMETRY • {intervalSeconds}s
      </span>
      <button
        type="button"
        className="live-toggle"
        onClick={onToggle}
        aria-label={live ? 'Pause live telemetry sync' : 'Resume live telemetry sync'}
        title={live ? 'Pause live telemetry sync' : 'Resume live telemetry sync'}
      >
        {live ? '❚❚ Pause' : '▶ Resume'}
      </button>
    </span>
  )
}
