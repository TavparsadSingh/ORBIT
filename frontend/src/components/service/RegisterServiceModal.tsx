import { useState, useEffect } from 'react'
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
  const [targetId, setTargetId] = useState('')
  const [workloadName, setWorkloadName] = useState('')
  const [selectorKey, setSelectorKey] = useState('app')
  const [selectorValue, setSelectorValue] = useState('')
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [targets, setTargets] = useState<Array<{ id: string; name: string }>>([])

  // Load targets when modal opens
  useEffect(() => {
    if (!isOpen) return
    let cancelled = false
    const loadTargets = async () => {
      try {
        const projects = await api.getProjects()
        const projectId = projects.projects[0]?.id
        if (projectId) {
          const response = await api.getClusterTargets(projectId)
          if (!cancelled) {
            setTargets(response.targets.filter(t => t.enabled))
          }
        }
      } catch {
        // Targets optional for now
      }
    }
    loadTargets()
    return () => { cancelled = true }
  }, [isOpen])

  if (!isOpen) return null

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (!name.trim()) {
      setError('Service name is required.')
      return
    }
    if (!targetId) {
      setError('Cluster target is required.')
      return
    }
    if (!workloadName.trim()) {
      setError('Workload name is required.')
      return
    }
    if (!selectorValue.trim()) {
      setError('Selector value is required.')
      return
    }

    setLoading(true)
    setError(null)

    try {
      const projects = await api.getProjects()
      const projectId = projects.projects[0]?.id
      if (!projectId) throw new Error('No project is available to receive the service.')

      await api.createService(projectId, {
        name: name.trim(),
        targetId,
        namespace: namespace.trim(),
        workloadName: workloadName.trim(),
        workloadKind: 'Deployment',
        selector: { [selectorKey.trim()]: selectorValue.trim() },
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
              Registers a workload on a cluster target. The workload must already exist in the target namespace.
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
                onChange={(e) => setName(e.target.value)}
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
              <label className="field-label" htmlFor="svc-target">Cluster Target</label>
              <select
                id="svc-target"
                className="text-input"
                value={targetId}
                onChange={(e) => setTargetId(e.target.value)}
                required
                disabled={targets.length === 0}
              >
                <option value="">Select a cluster target</option>
                {targets.map((t) => (
                  <option key={t.id} value={t.id}>{t.name}</option>
                ))}
                {targets.length === 0 && <option value="" disabled>No enabled targets available</option>}
              </select>
            </div>

            <div className="field-group">
              <label className="field-label" htmlFor="svc-workload">Workload Name</label>
              <input
                id="svc-workload"
                className="text-input"
                type="text"
                placeholder="e.g. notification-hub"
                value={workloadName}
                onChange={(e) => setWorkloadName(e.target.value)}
                required
              />
            </div>

            <div className="field-group">
              <label className="field-label" htmlFor="svc-selector-key">Selector Key</label>
              <input
                id="svc-selector-key"
                className="text-input"
                type="text"
                placeholder="e.g. app"
                value={selectorKey}
                onChange={(e) => setSelectorKey(e.target.value)}
                required
              />
            </div>

            <div className="field-group">
              <label className="field-label" htmlFor="svc-selector-value">Selector Value</label>
              <input
                id="svc-selector-value"
                className="text-input"
                type="text"
                placeholder="e.g. notification-hub"
                value={selectorValue}
                onChange={(e) => setSelectorValue(e.target.value)}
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
