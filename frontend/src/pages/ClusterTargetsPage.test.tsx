// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import ClusterTargetsPage from './ClusterTargetsPage'
import { api } from '../services/api'
import type { ClusterTarget } from '../services/api/types'

vi.mock('../services/api', () => ({
  api: {
    getClusterTargets: vi.fn(),
    createClusterTarget: vi.fn(),
    updateClusterTarget: vi.fn(),
    getProjects: vi.fn(),
  },
}))

const mockClusterTargets: ClusterTarget[] = [
  {
    id: 'target-1',
    name: 'production-east',
    contextName: 'arn:aws:eks:us-east-1:123456789:cluster/prod-east',
    credentialRef: 'prod-east-kubeconfig',
    allowedNamespaces: ['orbit-demo', 'production'],
    enabled: true,
  },
  {
    id: 'target-2',
    name: 'staging-west',
    contextName: 'kind-orbit-cluster',
    credentialRef: 'local-kind',
    allowedNamespaces: ['staging'],
    enabled: false,
  },
]

const mockProjects = { projects: [{ id: 'project-1', name: 'ORBIT Demo' }] }

const getClusterTargets = vi.mocked(api.getClusterTargets)
const createClusterTarget = vi.mocked(api.createClusterTarget)
const updateClusterTarget = vi.mocked(api.updateClusterTarget)
const getProjects = vi.mocked(api.getProjects)

beforeEach(() => {
  getClusterTargets.mockResolvedValue({ targets: mockClusterTargets })
  getProjects.mockResolvedValue(mockProjects)
  createClusterTarget.mockResolvedValue(mockClusterTargets[0])
  updateClusterTarget.mockResolvedValue(mockClusterTargets[0])
})

afterEach(() => {
  cleanup()
})

function renderPage() {
  return render(
    <MemoryRouter initialEntries={['/projects/project-1/cluster-targets']}>
      <ClusterTargetsPage />
    </MemoryRouter>
  )
}

async function waitForPageReady() {
  await waitFor(() => {
    expect(screen.queryByText('Loading cluster targets…')).toBeNull()
  })
}

describe('ClusterTargetsPage', () => {
  it('renders cluster targets table with data', async () => {
    renderPage()
    await waitForPageReady()

    expect(screen.getByText('production-east')).toBeDefined()
    expect(screen.getByText('staging-west')).toBeDefined()
    expect(screen.getByText('arn:aws:eks:us-east-1:123456789:cluster/prod-east')).toBeDefined()
    expect(screen.getByText('kind-orbit-cluster')).toBeDefined()
    expect(screen.getByText('prod-east-kubeconfig')).toBeDefined()
    expect(screen.getByText('local-kind')).toBeDefined()
    expect(screen.getByText('orbit-demo, production')).toBeDefined()
    expect(screen.getByText('staging')).toBeDefined()
  })

  it('shows Enabled/Disabled badges correctly', async () => {
    renderPage()
    await waitForPageReady()

    const badges = screen.getAllByText(/Enabled|Disabled/)
    expect(badges[0].textContent).toBe('Enabled')
    expect(badges[1].textContent).toBe('Disabled')
  })

  it('shows empty state when no targets exist', async () => {
    getClusterTargets.mockResolvedValue({ targets: [] })
    renderPage()
    await waitForPageReady()

    expect(screen.getByText('No cluster targets registered')).toBeDefined()
    expect(screen.getByText(/Cluster targets appear here once added/)).toBeDefined()
  })

  it('opens create modal when Add Cluster Target is clicked', async () => {
    renderPage()
    await waitForPageReady()

    expect(screen.getByText('+ Add Cluster Target')).toBeDefined()

    fireEvent.click(screen.getByText('+ Add Cluster Target'))

    await waitFor(() => {
      expect(screen.getByText('Add Cluster Target')).toBeDefined()
      expect(screen.getByLabelText('Name *')).toBeDefined()
      expect(screen.getByLabelText('Context Name *')).toBeDefined()
      expect(screen.getByLabelText('Credential Reference *')).toBeDefined()
      expect(screen.getByLabelText('Allowed Namespaces (comma-separated) *')).toBeDefined()
    })
  })

  it('opens edit modal with pre-filled data when Edit is clicked', async () => {
    renderPage()
    await waitForPageReady()

    const editButtons = screen.getAllByText('Edit')
    fireEvent.click(editButtons[0])

    await waitFor(() => {
      expect(screen.getByText('Edit Cluster Target')).toBeDefined()
      expect(screen.getByDisplayValue('production-east')).toBeDefined()
      expect(screen.getByDisplayValue('arn:aws:eks:us-east-1:123456789:cluster/prod-east')).toBeDefined()
      expect(screen.getByDisplayValue('prod-east-kubeconfig')).toBeDefined()
      expect(screen.getByDisplayValue('orbit-demo, production')).toBeDefined()
    })

    // Name should be disabled in edit mode
    const nameInput = screen.getByLabelText('Name *') as HTMLInputElement
    expect(nameInput.disabled).toBe(true)
  })

  it('shows validation errors for empty required fields', async () => {
    renderPage()
    await waitForPageReady()

    fireEvent.click(screen.getByText('+ Add Cluster Target'))

    await waitFor(() => {
      fireEvent.click(screen.getByText('Add Target'))
    })

    await waitFor(() => {
      expect(screen.getByText('Name is required.')).toBeDefined()
    })
  })

  it('shows validation error when no namespaces provided', async () => {
    renderPage()
    await waitForPageReady()

    fireEvent.click(screen.getByText('+ Add Cluster Target'))

    await waitFor(() => {
      fireEvent.change(screen.getByLabelText('Name *'), { target: { value: 'test-target' } })
      fireEvent.change(screen.getByLabelText('Context Name *'), { target: { value: 'test-context' } })
      fireEvent.change(screen.getByLabelText('Credential Reference *'), { target: { value: 'test-cred' } })
      fireEvent.click(screen.getByText('Add Target'))
    })

    await waitFor(() => {
      expect(screen.getByText('At least one allowed namespace is required.')).toBeDefined()
    })
  })

  it('creates new cluster target successfully', async () => {
    renderPage()
    await waitForPageReady()

    fireEvent.click(screen.getByText('+ Add Cluster Target'))

    await waitFor(() => {
      fireEvent.change(screen.getByLabelText('Name *'), { target: { value: 'new-target' } })
      fireEvent.change(screen.getByLabelText('Context Name *'), { target: { value: 'new-context' } })
      fireEvent.change(screen.getByLabelText('Credential Reference *'), { target: { value: 'new-cred' } })
      fireEvent.change(screen.getByLabelText('Allowed Namespaces (comma-separated) *'), { target: { value: 'ns1, ns2' } })
      fireEvent.click(screen.getByText('Add Target'))
    })

    await waitFor(() => {
      expect(createClusterTarget).toHaveBeenCalledWith('project-1', {
        name: 'new-target',
        contextName: 'new-context',
        credentialRef: 'new-cred',
        allowedNamespaces: ['ns1', 'ns2'],
      })
    })
  })

  it('updates existing cluster target successfully', async () => {
    renderPage()
    await waitForPageReady()

    const editButtons = screen.getAllByText('Edit')
    fireEvent.click(editButtons[0])

    await waitFor(() => {
      fireEvent.change(screen.getByLabelText('Context Name *'), { target: { value: 'updated-context' } })
      fireEvent.click(screen.getByText('Save Changes'))
    })

    await waitFor(() => {
      expect(updateClusterTarget).toHaveBeenCalledWith('project-1', 'target-1', expect.objectContaining({
        name: 'production-east',
        contextName: 'updated-context',
        enabled: true,
      }))
    })
  })

  it('toggles enabled state when Enable/Disable button clicked', async () => {
    renderPage()
    await waitForPageReady()

    const disableButtons = screen.getAllByText('Disable')
    fireEvent.click(disableButtons[0])

    await waitFor(() => {
      expect(updateClusterTarget).toHaveBeenCalledWith('project-1', 'target-1', expect.objectContaining({
        enabled: false,
      }))
    })
  })

  it('shows API error in modal when create fails', async () => {
    createClusterTarget.mockRejectedValue(new Error('API Error: Invalid credential reference'))
    renderPage()
    await waitForPageReady()

    fireEvent.click(screen.getByText('+ Add Cluster Target'))

    await waitFor(() => {
      fireEvent.change(screen.getByLabelText('Name *'), { target: { value: 'test-target' } })
      fireEvent.change(screen.getByLabelText('Context Name *'), { target: { value: 'test-context' } })
      fireEvent.change(screen.getByLabelText('Credential Reference *'), { target: { value: 'test-cred' } })
      fireEvent.change(screen.getByLabelText('Allowed Namespaces (comma-separated) *'), { target: { value: 'ns1' } })
      fireEvent.click(screen.getByText('Add Target'))
    })

    await waitFor(() => {
      expect(screen.getByText('API Error: Invalid credential reference')).toBeDefined()
    })
  })

  it('shows 403 error when user lacks PROJECT_ADMIN access', async () => {
    createClusterTarget.mockRejectedValue(new Error('403 Forbidden: Insufficient permissions'))
    renderPage()
    await waitForPageReady()

    fireEvent.click(screen.getByText('+ Add Cluster Target'))

    await waitFor(() => {
      fireEvent.change(screen.getByLabelText('Name *'), { target: { value: 'test-target' } })
      fireEvent.change(screen.getByLabelText('Context Name *'), { target: { value: 'test-context' } })
      fireEvent.change(screen.getByLabelText('Credential Reference *'), { target: { value: 'test-cred' } })
      fireEvent.change(screen.getByLabelText('Allowed Namespaces (comma-separated) *'), { target: { value: 'ns1' } })
      fireEvent.click(screen.getByText('Add Target'))
    })

    await waitFor(() => {
      expect(screen.getByText('403 Forbidden: Insufficient permissions')).toBeDefined()
    })
  })

  it('does not display kubeconfig contents or secrets in UI', async () => {
    renderPage()
    await waitForPageReady()

    // Credential ref should be shown as reference only
    expect(screen.getByText('prod-east-kubeconfig')).toBeDefined()
    expect(screen.getByText('local-kind')).toBeDefined()
    // No actual kubeconfig content should be present (match kubeconfig field patterns with colons)
    expect(screen.queryByText(/apiVersion:|kind:|clusters:|users:|contexts:/)).toBeNull()
  })
})