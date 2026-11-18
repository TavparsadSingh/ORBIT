import { Button } from '../Button'
import { Card } from '../Card'
import { EmptyState } from '../EmptyState'
import type { Incident } from '../../services/api/types'
import { formatPercent } from '../../utils/format'

interface DiagnosisSectionProps {
  incident: Incident
  busy: boolean
  onRequestDiagnosis: () => void
}

/** UI §12 — likely cause, confidence, supporting evidence, explanation. */
export function DiagnosisSection({ incident, busy, onRequestDiagnosis }: DiagnosisSectionProps) {
  const canRequest = incident.evidence !== null && incident.diagnosis === null
  const diagnosis = incident.diagnosis

  return (
    <Card
      title="3. Diagnosis"
      actions={
        canRequest && (
          <Button variant="primary" loading={busy} onClick={onRequestDiagnosis}>
            Request Diagnosis
          </Button>
        )
      }
    >
      {!incident.evidence ? (
        <EmptyState
          title="Evidence required first"
          message="Diagnosis must be evidence-grounded: collect evidence, then request the diagnosis."
        />
      ) : !diagnosis ? (
        <EmptyState
          title="No diagnosis yet"
          message="Evidence is ready. Request a diagnosis to see the likely cause, its confidence and the supporting evidence."
        />
      ) : (
        <div className="diagnosis">
          <div className="diag-field">
            <span className="field-label">Likely cause</span>
            <p className="diag-cause">
              <strong>{diagnosis.diagnosis.summary}</strong>{' '}
              <code>{diagnosis.diagnosis.category}</code>
            </p>
          </div>
          <div className="diag-field">
            <span className="field-label">Confidence</span>
            <div className="confidence">
              <div className="meter" role="meter" aria-valuenow={Math.round(diagnosis.diagnosis.confidence * 100)} aria-valuemin={0} aria-valuemax={100}>
                <div
                  className="meter-fill"
                  style={{ width: formatPercent(diagnosis.diagnosis.confidence) }}
                />
              </div>
              <span className="mono confidence-value">{formatPercent(diagnosis.diagnosis.confidence)}</span>
            </div>
          </div>
          <div className="diag-field">
            <span className="field-label">Supporting evidence</span>
            <ul className="ref-list">
              {diagnosis.diagnosis.evidenceReferences.map((reference) => (
                <li key={reference}>
                  <span className="ref-check" aria-hidden="true">
                    ✓
                  </span>{' '}
                  <code>{reference}</code>
                </li>
              ))}
            </ul>
          </div>
          <div className="diag-field">
            <span className="field-label">Explanation</span>
            <p>{diagnosis.diagnosis.explanation}</p>
          </div>
        </div>
      )}
    </Card>
  )
}
