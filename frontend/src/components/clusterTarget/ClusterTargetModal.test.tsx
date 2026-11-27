// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { ClusterTargetModal } from './ClusterTargetModal'
import { api } from '../../services/api'
import type { ClusterTarget } from '../../services/api/types'

vi.mock('../../services/api', () => ({
  api: {
    createClusterTarget: vi.fn(),
    updateClusterTarget: vi.fn(),
  },
}))

const mockTarget: ClusterTarget = {
  id: 'target-1',
  name: 'production-east',
  contextName: 'arn:aws:eks:us-east-1:123456789:cluster/prod-east',
  credentialRef: 'prod-east-kubeconfig',
  allowedNamespaces: ['orbit-demo', 'production'],
  enabled: true,
}

const createClusterTarget = vi.mocked(api.createClusterTarget)
const updateClusterTarget = vi.mocked(api.updateClusterTarget)

beforeEach(() => {
  createClusterTarget.mockResolvedValue(mockTarget)
  updateClusterTarget.mockResolvedValue(mockTarget)
})

afterEach(() => {
  cleanup()
})

function renderModal(props: { mode: 'create' | 'edit'; initialTarget?: ClusterTarget } = { mode: 'create' }) {
  return render(
    <ClusterTargetModal
      isOpen={true}
      onClose={vi.fn()}
      onSaved={vi.fn()}
      mode={props.mode}
      initialTarget={props.initialTarget}
      projectId="project-1"
    />
  )
}

describe('ClusterTargetModal', () => {
  it('renders create modal with correct title and fields', () => {
    renderModal({ mode: 'create' })

    expect(screen.getByText('Add Cluster Target')).toBeDefined()
    expect(screen.getByLabelText('Name *')).toBeDefined()
    expect(screen.getByLabelText('Context Name *')).toBeDefined()
    expect(screen.getByLabelText('Credential Reference *')).toBeDefined()
    expect(screen.getByLabelText('Allowed Namespaces (comma-separated) *')).toBeDefined()
    expect(screen.getByText('Add Target')).toBeDefined()
    expect(screen.queryByLabelText('Enabled')).toBeNull()
  })

  it('renders edit modal with pre-filled data', () => {
    renderModal({ mode: 'edit', initialTarget: mockTarget })

    expect(screen.getByText('Edit Cluster Target')).toBeDefined()
    expect(screen.getByDisplayValue('production-east')).toBeDefined()
    expect(screen.getByDisplayValue('arn:aws:eks:us-east-1:123456789:cluster/prod-east')).toBeDefined()
    expect(screen.getByDisplayValue('prod-east-kubeconfig')).toBeDefined()
    expect(screen.getByDisplayValue('orbit-demo, production')).toBeDefined()
    expect(screen.getByLabelText('Enabled')).toBeDefined()
    const enabledCheckbox = screen.getByLabelText('Enabled') as HTMLInputElement
    expect(enabledCheckbox.checked).toBe(true)
    expect(screen.getByText('Save Changes')).toBeDefined()
  })

  it('disables name field in edit mode', () => {
    renderModal({ mode: 'edit', initialTarget: mockTarget })

    const nameInput = screen.getByLabelText('Name *') as HTMLInputElement
    expect(nameInput.disabled).toBe(true)
  })

  it('shows validation error when name is empty', async () => {
    renderModal({ mode: 'create' })

    fireEvent.click(screen.getByText('Add Target'))

    await waitFor(() => {
      expect(screen.getByText('Name is required.')).toBeDefined()
    })
  })

  it('shows validation error when context name is empty', async () => {
    renderModal({ mode: 'create' })

    fireEvent.change(screen.getByLabelText('Name *'), { target: { value: 'test' } })
    fireEvent.click(screen.getByText('Add Target'))

    await waitFor(() => {
      expect(screen.getByText('Context name is required.')).toBeDefined()
    })
  })

  it('shows validation error when credential reference is empty', async () => {
    renderModal({ mode: 'create' })

    fireEvent.change(screen.getByLabelText('Name *'), { target: { value: 'test' } })
    fireEvent.change(screen.getByLabelText('Context Name *'), { target: { value: 'ctx' } })
    fireEvent.click(screen.getByText('Add Target'))

    await waitFor(() => {
      expect(screen.getByText('Credential reference is required.')).toBeDefined()
    })
  })

  it('shows validation error when no namespaces provided', async () => {
    renderModal({ mode: 'create' })

    fireEvent.change(screen.getByLabelText('Name *'), { target: { value: 'test' } })
    fireEvent.change(screen.getByLabelText('Context Name *'), { target: { value: 'ctx' } })
    fireEvent.change(screen.getByLabelText('Credential Reference *'), { target: { value: 'cred' } })
    fireEvent.click(screen.getByText('Add Target'))

    await waitFor(() => {
      expect(screen.getByText('At least one allowed namespace is required.')).toBeDefined()
    })
  })

  it('creates cluster target with correct payload', async () => {
    renderModal({ mode: 'create' })

    fireEvent.change(screen.getByLabelText('Name *'), { target: { value: 'new-target' } })
    fireEvent.change(screen.getByLabelText('Context Name *'), { target: { value: 'new-context' } })
    fireEvent.change(screen.getByLabelText('Credential Reference *'), { target: { value: 'new-cred' } })
    fireEvent.change(screen.getByLabelText('Allowed Namespaces (comma-separated) *'), { target: { value: 'ns1, ns2' } })
    fireEvent.click(screen.getByText('Add Target'))

    await waitFor(() => {
      expect(createClusterTarget).toHaveBeenCalledWith('project-1', {
        name: 'new-target',
        contextName: 'new-context',
        credentialRef: 'new-cred',
        allowedNamespaces: ['ns1', 'ns2'],
      })
    })
  })

  it('updates cluster target with correct payload', async () => {
    renderModal({ mode: 'edit', initialTarget: mockTarget })

    fireEvent.change(screen.getByLabelText('Context Name *'), { target: { value: 'updated-context' } })
    fireEvent.click(screen.getByLabelText('Enabled'))
    fireEvent.click(screen.getByText('Save Changes'))

    await waitFor(() => {
      expect(updateClusterTarget).toHaveBeenCalledWith('project-1', 'target-1', {
        name: 'production-east',
        contextName: 'updated-context',
        credentialRef: 'prod-east-kubeconfig',
        allowedNamespaces: ['orbit-demo', 'production'],
        enabled: false,
      })
    })
  })

  it('parses comma-separated namespaces correctly', async () => {
    renderModal({ mode: 'create' })

    fireEvent.change(screen.getByLabelText('Name *'), { target: { value: 'test' } })
    fireEvent.change(screen.getByLabelText('Context Name *'), { target: { value: 'ctx' } })
    fireEvent.change(screen.getByLabelText('Credential Reference *'), { target: { value: 'cred' } })
    fireEvent.change(screen.getByLabelText('Allowed Namespaces (comma-separated) *'), { target: { value: 'ns1 , ns2 , ns3' } })
    fireEvent.click(screen.getByText('Add Target'))

    await waitFor(() => {
      expect(createClusterTarget).toHaveBeenCalledWith('project-1', expect.objectContaining({
        allowedNamespaces: ['ns1', 'ns2', 'ns3'],
      }))
    })
  })

  it('shows API error in notice bar when create fails', async () => {
    createClusterTarget.mockRejectedValue(new Error('Invalid credential reference'))
    renderModal({ mode: 'create' })

    fireEvent.change(screen.getByLabelText('Name *'), { target: { value: 'test' } })
    fireEvent.change(screen.getByLabelText('Context Name *'), { target: { value: 'ctx' } })
    fireEvent.change(screen.getByLabelText('Credential Reference *'), { target: { value: 'cred' } })
    fireEvent.change(screen.getByLabelText('Allowed Namespaces (comma-separated) *'), { target: { value: 'ns1' } })
    fireEvent.click(screen.getByText('Add Target'))

    await waitFor(() => {
      expect(screen.getByText('Invalid credential reference')).toBeDefined()
    })
  })

  it('shows 403 error when update fails due to permissions', async () => {
    updateClusterTarget.mockRejectedValue(new Error('403 Forbidden: Insufficient permissions'))
    renderModal({ mode: 'edit', initialTarget: mockTarget })

    fireEvent.click(screen.getByText('Save Changes'))

    await waitFor(() => {
      expect(screen.getByText('403 Forbidden: Insufficient permissions')).toBeDefined()
    })
  })

  it('does not expose kubeconfig contents in UI', () => {
    renderModal({ mode: 'create' })

    // Only credential reference is shown, never the actual kubeconfig
    const credentialInput = screen.getByLabelText('Credential Reference *') as HTMLInputElement
    expect(credentialInput.placeholder).toBe('e.g. local-kind, prod-east-kubeconfig')
    // The hint text mentions "Reference to a kubeconfig secret" but not actual kubeconfig content
    expect(screen.queryByText(/apiVersion|kind|clusters|users|contexts|certificate-authority|client-certificate/)).toBeNull()
  })

  it('shows hint that credential ref points to backend vault secret', () => {
    renderModal({ mode: 'create' })

    expect(screen.getByText(/Reference to a kubeconfig secret stored in the backend vault/)).toBeDefined()
    expect(screen.getByText(/The secret contents are never returned to the UI/)).toBeDefined()
  })

  it('disables submit button while loading', async () => {
    let resolveCreate: (value: ClusterTarget) => void
    createClusterTarget.mockImplementation(() => new Promise((resolve) => { resolveCreate = resolve }))
    renderModal({ mode: 'create' })

    fireEvent.change(screen.getByLabelText('Name *'), { target: { value: 'test' } })
    fireEvent.change(screen.getByLabelText('Context Name *'), { target: { value: 'ctx' } })
    fireEvent.change(screen.getByLabelText('Credential Reference *'), { target: { value: 'cred' } })
    fireEvent.change(screen.getByLabelText('Allowed Namespaces (comma-separated) *'), { target: { value: 'ns1' } })
    fireEvent.click(screen.getByText('Add Target'))

    await waitFor(() => {
      const submitButton = screen.getByText('Saving...')
      expect(submitButton).toBeDefined()
      expect((submitButton as HTMLButtonElement).disabled).toBe(true)
    })

    resolveCreate!(mockTarget)
  })

  it('closes modal on cancel', () => {
    const onClose = vi.fn()
    render(
      <ClusterTargetModal
        isOpen={true}
        onClose={onClose}
        onSaved={vi.fn()}
        mode="create"
        projectId="project-1"
      />
    )

    fireEvent.click(screen.getByText('Cancel'))
    expect(onClose).toHaveBeenCalled()
  })

  it('closes modal on X button', () => {
    const onClose = vi.fn()
    render(
      <ClusterTargetModal
        isOpen={true}
        onClose={onClose}
        onSaved={vi.fn()}
        mode="create"
        projectId="project-1"
      />
    )

    fireEvent.click(screen.getByLabelText('Close modal'))
    expect(onClose).toHaveBeenCalled()
  })
})