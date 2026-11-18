import { useState } from 'react'
import type { FormEvent } from 'react'
import { api } from '../../services/api'
import { Button } from '../Button'
import { NoticeBar } from '../NoticeBar'

interface Props {
  isOpen: boolean
  onClose: () => void
  onServiceCreated: () => void
}

export function RegisterServiceModal({ isOpen, onClose, onServiceCreated }: Props) {
  const [name, setName] = useState('')
  const [namespace, setNamespace] = useState('orbit-demo')
  const [image, setImage] = useState('')
  const [replicas, setReplicas] = useState(2)
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState<string | null>(null)

  if (!isOpen) return null

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (!name.trim()) {
      setError('Service name is required.')
      return
    }

    setLoading(true)
    setError(null)

    try {
      const projects = await api.getProjects()
      const projectId = projects.projects[0]?.id
      if (!projectId) throw new Error('No project is available to receive the service.')

      await api.createService(projectId, {
        name: name.trim().toLowerCase(),
        namespace: namespace.trim(),
        image: image.trim() || `registry.orbit.internal/${name.trim().toLowerCase()}:v1.0`,
        replicas,
      })

      onServiceCreated()
      onClose()
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to register service')
    } finally {
      setLoading(false)
    }
  }

  return (
    <div className="modal-backdrop" role="dialog" aria-modal="true">
      <div className="modal-dialog" style={{ maxWidth: 500 }}>
        <div className="modal-header">
          <h2 style={{ margin: 0, fontSize: '1.2rem', display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
            <span>☸️</span> Register Microservice Workload
          </h2>
          <button type="button" className="notice-close" onClick={onClose} aria-label="Close modal">×</button>
        </div>

        <form onSubmit={handleSubmit}>
          <div className="modal-body" style={{ display: 'flex', flexDirection: 'column', gap: '1rem' }}>
            <p className="field-hint" style={{ margin: 0 }}>
              Provisions a Kubernetes Deployment descriptor and initializes live state in the Cluster Runtime.
            </p>

            {error && <NoticeBar tone="danger" text={error} onClose={() => setError(null)} />}

            <div className="field-group">
              <label className="field-label" htmlFor="svc-name">Service Name</label>
              <input
                id="svc-name"
                className="text-input"
                type="text"
                placeholder="e.g. notification-hub, checkout-api"
                value={name}
                onChange={(e) => {
                  setName(e.target.value)
                  if (!image) setImage(`registry.orbit.internal/${e.target.value.toLowerCase()}:v1.0`)
                }}
                required
              />
            </div>

            <div className="field-group">
              <label className="field-label" htmlFor="svc-ns">Namespace</label>
              <input
                id="svc-ns"
                className="text-input"
                type="text"
                value={namespace}
                onChange={(e) => setNamespace(e.target.value)}
                required
              />
            </div>

            <div className="field-group">
              <label className="field-label" htmlFor="svc-image">Container Image</label>
              <input
                id="svc-image"
                className="text-input"
                type="text"
                placeholder="registry.orbit.internal/app:v1.0"
                value={image}
                onChange={(e) => setImage(e.target.value)}
              />
            </div>

            <div className="field-group">
              <label className="field-label" htmlFor="svc-replicas">Desired Replicas (1–5)</label>
              <input
                id="svc-replicas"
                className="text-input"
                type="number"
                min={1}
                max={5}
                value={replicas}
                onChange={(e) => setReplicas(parseInt(e.target.value, 10) || 1)}
                required
              />
            </div>
          </div>

          <div className="modal-footer" style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.75rem', marginTop: '1.25rem' }}>
            <Button type="button" variant="ghost" onClick={onClose}>Cancel</Button>
            <Button type="submit" variant="primary" disabled={loading}>
              {loading ? 'Provisioning...' : 'Provision in Cluster'}
            </Button>
          </div>
        </form>
      </div>
    </div>
  )
}
