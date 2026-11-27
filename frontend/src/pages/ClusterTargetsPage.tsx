import { useState } from 'react'
import { useParams } from 'react-router-dom'
import { Badge } from '../components/Badge'
import { Button } from '../components/Button'
import { Card } from '../components/Card'
import { EmptyState } from '../components/EmptyState'
import { ErrorState } from '../components/ErrorState'
import { LoadingState } from '../components/LoadingState'
import { ClusterTargetModal } from '../components/clusterTarget/ClusterTargetModal'
import { useAsyncData } from '../hooks/useAsyncData'
import { api } from '../services/api'
import type { ClusterTarget } from '../services/api/types'

interface ClusterTargetsData {
  projectId: string
  targets: ClusterTarget[]
}

async function loadClusterTargets(projectId: string): Promise<ClusterTargetsData> {
  const response = await api.getClusterTargets(projectId)
  return { projectId, targets: response.targets }
}

export default function ClusterTargetsPage() {
  const { projectId } = useParams<{ projectId: string }>()
  const effectiveProjectId = projectId ?? 'project-1'
  const { data, error, loading, reload } = useAsyncData(
    () => loadClusterTargets(effectiveProjectId),
    `cluster-targets-${effectiveProjectId}`
  )
  const [showModal, setShowModal] = useState<{ isOpen: boolean; mode: 'create' | 'edit'; target?: ClusterTarget }>({
    isOpen: false,
    mode: 'create',
  })

  if (loading && !data) return <LoadingState message="Loading cluster targets…" />
  if (error) return <ErrorState error={error} onRetry={reload} />
  if (!data) return null

  const handleCreate = () => {
    setShowModal({ isOpen: true, mode: 'create' })
  }

  const handleEdit = (target: ClusterTarget) => {
    setShowModal({ isOpen: true, mode: 'edit', target })
  }

  const handleCloseModal = () => {
    setShowModal({ isOpen: false, mode: 'create' })
  }

  const handleTargetSaved = () => {
    reload()
    handleCloseModal()
  }

  return (
    <div className="page stack">
      <div className="page-head page-head-row">
        <div>
          <h1>Cluster Targets</h1>
          <p className="page-sub">
            Registered Kubernetes clusters available for service workloads. Each target defines a context,
            credential reference, and allowed namespaces.
          </p>
        </div>
        <Button variant="primary" onClick={handleCreate}>
          + Add Cluster Target
        </Button>
      </div>

      <ClusterTargetModal
        isOpen={showModal.isOpen}
        onClose={handleCloseModal}
        onSaved={handleTargetSaved}
        mode={showModal.mode}
        initialTarget={showModal.target}
        projectId={effectiveProjectId}
      />

      <Card>
        {data.targets.length === 0 ? (
          <EmptyState
            title="No cluster targets registered"
            message="Cluster targets appear here once added. Each target represents a Kubernetes cluster context with a credential reference."
            action={<Button variant="primary" onClick={handleCreate}>Add Cluster Target</Button>}
          />
        ) : (
          <table className="table table-hover">
            <thead>
              <tr>
                <th>Name</th>
                <th>Context</th>
                <th>Credential Ref</th>
                <th>Allowed Namespaces</th>
                <th>Status</th>
                <th>Actions</th>
              </tr>
            </thead>
            <tbody>
              {data.targets.map((target) => (
                <tr key={target.id}>
                  <td className="mono">{target.name}</td>
                  <td className="mono">{target.contextName}</td>
                  <td className="mono">{target.credentialRef}</td>
                  <td>
                    {target.allowedNamespaces.length === 0 ? (
                      <span className="muted">—</span>
                    ) : (
                      <span className="mono">{target.allowedNamespaces.join(', ')}</span>
                    )}
                  </td>
                  <td>
                    <Badge tone={target.enabled ? 'ok' : 'warn'}>
                      {target.enabled ? 'Enabled' : 'Disabled'}
                    </Badge>
                  </td>
                  <td>
                    <div style={{ display: 'flex', gap: '0.5rem' }}>
                      <Button variant="ghost" onClick={() => handleEdit(target)} title="Edit">
                        Edit
                      </Button>
                      <Button
                        variant={target.enabled ? 'danger' : 'primary'}
                        onClick={() => handleToggle(effectiveProjectId, target)}
                        title={target.enabled ? 'Disable' : 'Enable'}
                      >
                        {target.enabled ? 'Disable' : 'Enable'}
                      </Button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </Card>
    </div>
  )
}

async function handleToggle(projectId: string, target: ClusterTarget) {
  try {
    await api.updateClusterTarget(projectId, target.id, {
      ...target,
      enabled: !target.enabled,
    })
  } catch (err) {
    console.error('Failed to toggle cluster target:', err)
  }
}