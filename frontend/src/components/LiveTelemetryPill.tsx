interface Props {
  live: boolean
  onToggle: () => void
  intervalSeconds?: number
}

/** Dashboard / Services header pill: pulsing live indicator + pause/resume control. */
export function LiveTelemetryPill({ live, onToggle, intervalSeconds = 3 }: Props) {
  return (
    <span className={`live-pill ${live ? 'live-pill-on' : 'live-pill-off'}`}>
      <span className={`live-dot ${live ? 'live-dot-on' : ''}`} aria-hidden="true" />
      <span className="live-label">
        LIVE TELEMETRY • {intervalSeconds}s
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
