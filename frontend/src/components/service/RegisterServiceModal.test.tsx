// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { api } from '../../services/api'
import { RegisterServiceModal } from './RegisterServiceModal'

vi.mock('../../services/api', () => ({
  api: {
    getProjects: vi.fn(),
    getClusterTargets: vi.fn(),
    createService: vi.fn(),
  },
}))

afterEach(() => {
  cleanup()
  vi.clearAllMocks()
})

describe('RegisterServiceModal', () => {
  it('registers only the selected target and explicit Deployment identity', async () => {
    const onClose = vi.fn()
    const onServiceCreated = vi.fn()
    vi.mocked(api.getProjects).mockResolvedValue({
      projects: [{ id: 'project-1', name: 'Payments' }],
    })
    vi.mocked(api.getClusterTargets).mockResolvedValue({
      targets: [{
        id: 'target-1',
        name: 'Local Kind',
        contextName: 'kind-orbit-cluster',
        credentialRef: 'local-kind',
        allowedNamespaces: ['orbit-demo'],
        enabled: true,
      }],
    })
    vi.mocked(api.createService).mockResolvedValue({} as Awaited<ReturnType<typeof api.createService>>)

    render(<RegisterServiceModal isOpen onClose={onClose} onServiceCreated={onServiceCreated} />)

    await waitFor(() => expect(api.getClusterTargets).toHaveBeenCalledWith('project-1'))
    fireEvent.change(screen.getByLabelText('Service display name'), { target: { value: 'Checkout API' } })
    fireEvent.change(screen.getByLabelText('Deployment name'), { target: { value: 'checkout-api' } })
    fireEvent.change(screen.getByLabelText('Selector label value'), { target: { value: 'checkout-api' } })
    fireEvent.click(screen.getByRole('button', { name: 'Verify and Register' }))

    await waitFor(() => {
      expect(api.createService).toHaveBeenCalledWith('project-1', {
        name: 'Checkout API',
        targetId: 'target-1',
        namespace: 'orbit-demo',
        workloadName: 'checkout-api',
        workloadKind: 'Deployment',
        selector: { app: 'checkout-api' },
      })
      expect(onServiceCreated).toHaveBeenCalledOnce()
      expect(onClose).toHaveBeenCalledOnce()
    })
  })

  it('cannot submit when no target is available', async () => {
    vi.mocked(api.getProjects).mockResolvedValue({ projects: [{ id: 'project-1', name: 'Payments' }] })
    vi.mocked(api.getClusterTargets).mockResolvedValue({ targets: [] })

    render(<RegisterServiceModal isOpen onClose={vi.fn()} onServiceCreated={vi.fn()} />)

    await waitFor(() => expect(api.getClusterTargets).toHaveBeenCalledWith('project-1'))
    expect((screen.getByRole('button', { name: 'Verify and Register' }) as HTMLButtonElement).disabled).toBe(true)
    expect(screen.getByText('No cluster target is configured. Ask a project admin to add one.')).toBeDefined()
    expect(api.createService).not.toHaveBeenCalled()
  })
})
