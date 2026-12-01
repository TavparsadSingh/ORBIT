interface Props {
  label: string
  value: number | null | undefined
  max: number | null | undefined
  /** Optional override text, e.g. "510 / 512 MB" or "92%". */
  text?: string
  unit?: string
}

function toneFor(percent: number): 'ok' | 'warn' | 'danger' {
  if (percent >= 85) return 'danger'
  if (percent >= 60) return 'warn'
  return 'ok'
}

/** Live utilization bar (green → amber → red thresholds). */
export function UtilizationBar({ label, value, max, text, unit = '' }: Props) {
  if (value == null || max == null || max <= 0) {
    return (
      <div className="util" role="group" aria-label={`${label}: unavailable`}>
        <div className="util-head">
          <span className="util-label">{label}</span>
          <span className="util-value">Unavailable</span>
        </div>
      </div>
    )
  }
  const safeMax = max > 0 ? max : 1
  const percent = Math.max(0, Math.min(100, Math.round((value / safeMax) * 100)))
  const tone = toneFor(percent)

  return (
    <div className="util" role="group" aria-label={`${label}: ${percent}%`}>
      <div className="util-head">
        <span className="util-label">{label}</span>
        <span className={`util-value util-value-${tone}`}>{text ?? `${percent}%${unit}`}</span>
      </div>
      <div className="util-track">
        <div className={`util-fill util-fill-${tone}`} style={{ width: `${percent}%` }} />
      </div>
    </div>
  )
}
