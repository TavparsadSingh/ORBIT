import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { api } from '../../services/api'
import { Button } from '../Button'
import { NoticeBar } from '../NoticeBar'

interface Preset {
  label: string
  serviceId: string
  failureType: string
  description: string
}

const PRESETS: Preset[] = [
  {
    label: 'CrashLoop (orders)',
    serviceId: 'svc-orders',
    failureType: 'CrashLoopBackOff',
    description: 'orders service is crash-looping after deploy v2.4; checkout worker lock wedged',
  },
  {
    label: 'OOMKilled (payments)',
    serviceId: 'svc-payments',
    failureType: 'OOMKilled',
    description: 'payments pod hit OOMKilled memory limit (512Mi) during batch reconciliation',
  },
  {
    label: 'ImagePull (inventory)',
    serviceId: 'svc-inventory',
    failureType: 'ImagePullBackOff',
    description: 'inventory deployment stuck in ImagePullBackOff; manifest unknown for image tag',
  },
]

interface NewIncidentModalProps {
  isOpen: boolean
  onClose: () => void
  projectId?: string
}

export function NewIncidentModal({ isOpen, onClose, projectId = 'project-1' }: NewIncidentModalProps) {
  const navigate = useNavigate()
  const [serviceId, setServiceId] = useState<string>('svc-orders')
  const [failureType, setFailureType] = useState<string>('CrashLoopBackOff')
  const [description, setDescription] = useState<string>(PRESETS[0].description)
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState<string | null>(null)

  if (!isOpen) return null

  const handleSelectPreset = (preset: Preset) => {
    setServiceId(preset.serviceId)
    setFailureType(preset.failureType)
    setDescription(preset.description)
  }

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault()
    if (!description.trim()) return
    setLoading(true)
    setError(null)
    try {
      const res = await api.createIncident({
        projectId,
        serviceId,
        source: 'OPERATOR',
        description: `[${failureType}] ${description.trim()}`,
      })
      onClose()
      navigate(`/incidents/${res.incidentId}`)
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to create incident.')
    } finally {
      setLoading(false)
    }
  }

  return (
    <div className="modal-backdrop" role="dialog" aria-modal="true" aria-labelledby="modal-title">
      <div className="modal-dialog">
        <header className="modal-head">
          <h2 id="modal-title" className="modal-title">
            New Incident / NL Intent Simulator
          </h2>
          <button type="button" className="notice-close" onClick={onClose} aria-label="Close modal">
            ✕
          </button>
        </header>

        <form onSubmit={handleSubmit}>
          <div className="modal-body">
            {error && <NoticeBar tone="danger" text={error} onClose={() => setError(null)} />}

            <div>
              <label className="field-label" htmlFor="preset-selection">
                Quick NL Presets (Phase 1 Failures)
              </label>
              <div id="preset-selection" className="preset-chips">
                {PRESETS.map((preset) => {
                  const isActive = serviceId === preset.serviceId && failureType === preset.failureType
                  return (
                    <button
                      key={preset.label}
                      type="button"
                      className={`chip-btn ${isActive ? 'chip-btn-active' : ''}`}
                      onClick={() => handleSelectPreset(preset)}
                    >
                      {preset.label}
                    </button>
                  )
                })}
              </div>
            </div>

            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
              <div>
                <label className="field-label" htmlFor="target-service">
                  Target Service
                </label>
                <select
                  id="target-service"
                  className="input"
                  value={serviceId}
                  onChange={(e) => setServiceId(e.target.value)}
                >
                  <option value="svc-orders">orders (svc-orders)</option>
                  <option value="svc-payments">payments (svc-payments)</option>
                  <option value="svc-inventory">inventory (svc-inventory)</option>
                </select>
              </div>

              <div>
                <label className="field-label" htmlFor="failure-type">
                  Failure Class
                </label>
                <select
                  id="failure-type"
                  className="input"
                  value={failureType}
                  onChange={(e) => setFailureType(e.target.value)}
                >
                  <option value="CrashLoopBackOff">CrashLoopBackOff</option>
                  <option value="OOMKilled">OOMKilled</option>
                  <option value="ImagePullBackOff">ImagePullBackOff</option>
                </select>
              </div>
            </div>

            <div>
              <label className="field-label" htmlFor="incident-description">
                Natural-Language Operational Request / Intent
              </label>
              <textarea
                id="incident-description"
                className="textarea"
                rows={3}
                value={description}
                onChange={(e) => setDescription(e.target.value)}
                placeholder="Type natural-language operational symptoms (e.g. orders service is crash-looping after deploy v2.4)..."
                required
              />
              <span className="muted" style={{ fontSize: '11.5px', marginTop: 4, display: 'block' }}>
                Intent will initiate the closed loop: Evidence → Reasoning → Risk/Policy → Approval → Execution → Verification.
              </span>
            </div>
          </div>

          <footer className="modal-footer">
            <Button variant="ghost" onClick={onClose} disabled={loading}>
              Cancel
            </Button>
            <Button variant="primary" type="submit" loading={loading}>
              Create & Investigate
            </Button>
          </footer>
        </form>
      </div>
    </div>
  )
}
