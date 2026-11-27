import { useState } from 'react'
import type { FormEvent } from 'react'
import { api } from '../../services/api'
import { Button } from '../Button'
import { NoticeBar } from '../NoticeBar'
import type { ClusterTarget, CreateClusterTargetRequest, UpdateClusterTargetRequest } from '../../services/api/types'

interface Props {
  isOpen: boolean
  onClose: () => void
  onSaved: () => void
  mode: 'create' | 'edit'
  initialTarget?: ClusterTarget
  projectId: string
}

export function ClusterTargetModal({ isOpen, onClose, onSaved, mode, initialTarget, projectId }: Props) {
  const [name, setName] = useState('')
  const [contextName, setContextName] = useState('')
  const [credentialRef, setCredentialRef] = useState('')
  const [allowedNamespaces, setAllowedNamespaces] = useState('')
  const [enabled, setEnabled] = useState(true)
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState<string | null>(null)

  if (!isOpen) return null

  const isEdit = mode === 'edit'

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)

    const trimmedName = name.trim()
    const trimmedContextName = contextName.trim()
    const trimmedCredentialRef = credentialRef.trim()
    const namespaces = allowedNamespaces
      .split(',')
      .map((ns) => ns.trim())
      .filter((ns) => ns.length > 0)

    if (!trimmedName) {
      setError('Name is required.')
      return
    }
    if (!trimmedContextName) {
      setError('Context name is required.')
      return
    }
    if (!trimmedCredentialRef) {
      setError('Credential reference is required.')
      return
    }
    if (namespaces.length === 0) {
      setError('At least one allowed namespace is required.')
      return
    }

    setLoading(true)

    try {
      if (!projectId) throw new Error('No project is available to receive the cluster target.')

      if (isEdit && initialTarget) {
        const req: UpdateClusterTargetRequest = {
          name: trimmedName,
          contextName: trimmedContextName,
          credentialRef: trimmedCredentialRef,
          allowedNamespaces: namespaces,
          enabled,
        }
        await api.updateClusterTarget(projectId, initialTarget.id, req)
      } else {
        const req: CreateClusterTargetRequest = {
          name: trimmedName,
          contextName: trimmedContextName,
          credentialRef: trimmedCredentialRef,
          allowedNamespaces: namespaces,
        }
        await api.createClusterTarget(projectId, req)
      }

      onSaved()
      onClose()
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to save cluster target')
    } finally {
      setLoading(false)
    }
  }

  // Initialize form with existing target data when editing
  // This effect runs when the modal opens with an initialTarget
  if (isEdit && initialTarget && !name) {
    setName(initialTarget.name)
    setContextName(initialTarget.contextName)
    setCredentialRef(initialTarget.credentialRef)
    setAllowedNamespaces(initialTarget.allowedNamespaces.join(', '))
    setEnabled(initialTarget.enabled)
  }

  const title = isEdit ? 'Edit Cluster Target' : 'Add Cluster Target'
  const submitLabel = isEdit ? 'Save Changes' : 'Add Target'

  return (
    <div className="modal-backdrop" role="dialog" aria-modal="true">
      <div className="modal-dialog" style={{ maxWidth: 560 }}>
        <div className="modal-header">
          <h2 style={{ margin: 0, fontSize: '1.2rem', display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
            <span>☸️</span> {title}
          </h2>
          <button type="button" className="notice-close" onClick={onClose} aria-label="Close modal">
            ×
          </button>
        </div>

        <form onSubmit={handleSubmit} noValidate>
          <div className="modal-body" style={{ display: 'flex', flexDirection: 'column', gap: '1rem' }}>
            <p className="field-hint" style={{ margin: 0 }}>
              Defines a Kubernetes cluster context for service workloads. The credential reference points to a
              secret stored securely in the backend; kubeconfig contents are never exposed to the UI.
            </p>

            {error && <NoticeBar tone="danger" text={error} onClose={() => setError(null)} />}

            <div className="field-group">
              <label className="field-label" htmlFor="target-name">
                Name <span className="required" aria-hidden="true">*</span>
              </label>
              <input
                id="target-name"
                className="text-input"
                type="text"
                placeholder="e.g. production-east, staging-west"
                value={name}
                onChange={(e) => setName(e.target.value)}
                required
                disabled={isEdit} // Name is immutable after creation per backend contract
              />
              {isEdit && (
                <span className="field-hint" style={{ marginTop: '0.25rem' }}>Name cannot be changed after creation.</span>
              )}
            </div>

            <div className="field-group">
              <label className="field-label" htmlFor="target-context">
                Context Name <span className="required" aria-hidden="true">*</span>
              </label>
              <input
                id="target-context"
                className="text-input"
                type="text"
                placeholder="e.g. kind-orbit-cluster, arn:aws:eks:region:account:cluster/name"
                value={contextName}
                onChange={(e) => setContextName(e.target.value)}
                required
              />
            </div>

            <div className="field-group">
              <label className="field-label" htmlFor="target-credential">
                Credential Reference <span className="required" aria-hidden="true">*</span>
              </label>
              <input
                id="target-credential"
                className="text-input"
                type="text"
                placeholder="e.g. local-kind, prod-east-kubeconfig"
                value={credentialRef}
                onChange={(e) => setCredentialRef(e.target.value)}
                required
              />
              <span className="field-hint" style={{ marginTop: '0.25rem' }}>
                Reference to a kubeconfig secret stored in the backend vault. The secret contents are never returned to
                the UI.
              </span>
            </div>

            <div className="field-group">
              <label className="field-label" htmlFor="target-namespaces">
                Allowed Namespaces (comma-separated) <span className="required" aria-hidden="true">*</span>
              </label>
              <input
                id="target-namespaces"
                className="text-input"
                type="text"
                placeholder="orbit-demo, production"
                value={allowedNamespaces}
                onChange={(e) => setAllowedNamespaces(e.target.value)}
                required
              />
              <span className="field-hint" style={{ marginTop: '0.25rem' }}>
                Services registered to this target must deploy into one of these namespaces.
              </span>
            </div>

            {isEdit && (
              <div className="field-group">
                <label className="field-label" style={{ display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
                  <input
                    type="checkbox"
                    checked={enabled}
                    onChange={(e) => setEnabled(e.target.checked)}
                    style={{ width: '1rem', height: '1rem' }}
                  />
                  <span>Enabled</span>
                </label>
                <span className="field-hint" style={{ marginTop: '0.25rem' }}>
                  Disabled targets cannot be selected for new service registrations.
                </span>
              </div>
            )}
          </div>

          <div className="modal-footer" style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.75rem', marginTop: '1.25rem' }}>
            <Button type="button" variant="ghost" onClick={onClose}>
              Cancel
            </Button>
            <Button type="submit" variant="primary" disabled={loading}>
              {loading ? 'Saving...' : submitLabel}
            </Button>
          </div>
        </form>
      </div>
    </div>
  )
}