/**
 * Static reminder of the closed loop the dashboard summarizes
 * (docs/UI_UX_REQUIREMENTS.md §28, docs/ARCHITECTURE.md layer model).
 */
const STAGES = [
  'Intent',
  'Evidence',
  'Diagnosis',
  'Recommendation',
  'Risk & policy',
  'Human approval',
  'Controlled action',
  'Verification',
  'Audit',
]

export function WorkflowLegend() {
  return (
    <ol className="legend" aria-label="ORBIT workflow">
      {STAGES.map((stage) => (
        <li key={stage} className="legend-item">
          <span className="legend-chip">{stage}</span>
        </li>
      ))}
    </ol>
  )
}
