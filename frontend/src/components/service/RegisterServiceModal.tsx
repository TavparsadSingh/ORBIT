import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { api } from '../../services/api'
import type { ClusterTarget } from '../../services/api/types'
import { Button } from '../Button'
import { NoticeBar } from '../NoticeBar'

interface Props {
  isOpen: boolean
  onClose: () => void
  onServiceCreated: () => void
}

export function RegisterServiceModal({ isOpen, onClose, onServiceCreated }: Props) {
  const [projectId, setProjectId] = useState<string | null>(null)
  const [targets, setTargets] = useState<ClusterTarget[]>([])
  const [targetId, setTargetId] = useState('')
  const [name, setName] = useState('')
  const [namespace, setNamespace] = useState('')
  const [workloadName, setWorkloadName] = useState('')
  const [selectorKey, setSelectorKey] = useState('app')
  const [selectorValue, setSelectorValue] = useState('')
  const [loading, setLoading] = useState(false)
  const [loadingTargets, setLoadingTargets] = useState(false)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (!isOpen) return
    let cancelled = false
    setLoadingTargets(true)
    setError(null)
    void (async () => {
      try {
        const projects = await api.getProjects()
        const id = projects.projects[0]?.id ?? null
        if (!id) throw new Error('No project is available to receive the service.')
        const response = await api.getClusterTargets(id)
        if (cancelled) return
        setProjectId(id)
        setTargets(response.targets)
        const enabled = response.targets.find((target) => target.enabled)
        setTargetId(enabled?.id ?? '')
        setNamespace(enabled?.allowedNamespaces[0] ?? '')
      } catch (err) {
        if (!cancelled) setError(err instanceof Error ? err.message : 'Failed to load cluster targets')
      } finally {
        if (!cancelled) setLoadingTargets(false)
      }
    })()
    return () => {
      cancelled = true
    }
  }, [isOpen])

  if (!isOpen) return null

  const selectedTarget = targets.find((target) => target.id === targetId)

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (!projectId) {
      setError('No project is available to receive the service.')
      return
    }
    if (!selectedTarget || !selectedTarget.enabled) {
      setError('Select an enabled cluster target.')
      return
    }
    if (!name.trim()) {
      setError('Service display name is required.')
      return
    }
    if (!namespace || !selectedTarget.allowedNamespaces.includes(namespace)) {
      setError('Namespace must be allowed by the selected target.')
      return
    }
    if (!workloadName.trim()) {
      setError('Deployment name is required.')
      return
    }
    if (!selectorKey.trim() || !selectorValue.trim()) {
      setError('A selector label key and value are required.')
      return
    }

    setLoading(true)
    setError(null)

    try {
      await api.createService(projectId, {
        name: name.trim(),
        targetId: selectedTarget.id,
        namespace,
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
      <div className="modal-dialog" style={{ maxWidth: 560 }}>
        <div className="modal-header">
          <h2 style={{ margin: 0, fontSize: '1.2rem', display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
            <span>☸️</span> Register Kubernetes Deployment
          </h2>
          <button type="button" className="notice-close" onClick={onClose} aria-label="Close modal">×</button>
        </div>

        <form onSubmit={handleSubmit}>
          <div className="modal-body" style={{ display: 'flex', flexDirection: 'column', gap: '1rem' }}>
            <p className="field-hint" style={{ margin: 0 }}>
              ORBIT verifies the Deployment and its exact selector against the selected read-only target before saving.
              Credential files and paths are never sent to the browser.
            </p>

            {error && <NoticeBar tone="danger" text={error} onClose={() => setError(null)} />}
            {!loadingTargets && targets.length === 0 && (
              <NoticeBar tone="warn" text="No cluster target is configured. Ask a project admin to add one." />
            )}

            <div className="field-group">
              <label className="field-label" htmlFor="svc-target">Cluster target</label>
              <select
                id="svc-target"
                className="text-input"
                value={targetId}
                onChange={(e) => {
                  const next = targets.find((target) => target.id === e.target.value)
                  setTargetId(e.target.value)
                  setNamespace(next?.allowedNamespaces[0] ?? '')
                }}
                required
              >
                <option value="">Select a target…</option>
                {targets.map((target) => (
                  <option key={target.id} value={target.id} disabled={!target.enabled}>
                    {target.name} · {target.contextName}{target.enabled ? '' : ' (disabled)'}
                  </option>
                ))}
              </select>
            </div>

            <div className="field-group">
              <label className="field-label" htmlFor="svc-name">Service display name</label>
              <input
                id="svc-name"
                className="text-input"
                type="text"
                placeholder="e.g. Checkout API"
                value={name}
                onChange={(e) => setName(e.target.value)}
                required
              />
            </div>

            <div className="field-group">
              <label className="field-label" htmlFor="svc-ns">Namespace</label>
              <select
                id="svc-ns"
                className="text-input"
                value={namespace}
                onChange={(e) => setNamespace(e.target.value)}
                required
              >
                <option value="">Select a namespace…</option>
                {(selectedTarget?.allowedNamespaces ?? []).map((allowed) => (
                  <option key={allowed} value={allowed}>{allowed}</option>
                ))}
              </select>
            </div>

            <div className="field-group">
              <label className="field-label" htmlFor="svc-workload">Deployment name</label>
              <input
                id="svc-workload"
                className="text-input"
                type="text"
                placeholder="e.g. checkout-api"
                value={workloadName}
                onChange={(e) => {
                  setWorkloadName(e.target.value)
                  if (selectorKey === 'app' && (!selectorValue || selectorValue === workloadName)) {
                    setSelectorValue(e.target.value)
                  }
                }}
                required
              />
            </div>

            <div className="field-group">
              <label className="field-label">Deployment selector (matchLabels)</label>
              <div style={{ display: 'flex', gap: '0.5rem' }}>
                <input
                  aria-label="Selector label key"
                  className="text-input"
                  type="text"
                  value={selectorKey}
                  onChange={(e) => setSelectorKey(e.target.value)}
                  required
                />
                <input
                  aria-label="Selector label value"
                  className="text-input"
                  type="text"
                  value={selectorValue}
                  onChange={(e) => setSelectorValue(e.target.value)}
                  required
                />
              </div>
              <span className="field-hint">Must exactly equal the Deployment&apos;s spec.selector.matchLabels.</span>
            </div>
          </div>

          <div className="modal-footer" style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.75rem', marginTop: '1.25rem' }}>
            <Button type="button" variant="ghost" onClick={onClose}>Cancel</Button>
            <Button type="submit" variant="primary" disabled={loading || loadingTargets || targets.length === 0}>
              {loading ? 'Verifying…' : 'Verify and Register'}
            </Button>
          </div>
        </form>
      </div>
    </div>
  )
}
