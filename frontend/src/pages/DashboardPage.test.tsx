// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest'
import { cleanup, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import DashboardPage from './DashboardPage'
import { displayServiceStatus } from '../utils/serviceHealth'
import type { ServiceSummary } from '../services/api/types'

const apiMock = vi.hoisted(() => ({
  getProjects: vi.fn(),
  getServices: vi.fn(),
  getIncidents: vi.fn(),
  getPendingApprovals: vi.fn(),
}))

vi.mock('../services/api', () => ({ api: apiMock }))
vi.mock('../hooks/useLiveTelemetry', () => ({
  useLiveTelemetry: () => ({ live: true, toggle: vi.fn() }),
}))

afterEach(() => {
  cleanup()
  vi.clearAllMocks()
})

describe('Dashboard service health display', () => {
  it('treats missing, explicitly stale, and expired runtime observations as unknown', () => {
    const base: ServiceSummary = {
      id: 'svc-1',
      name: 'orders-service',
      namespace: 'orbit-demo',
      status: 'HEALTHY',
      source: 'KUBERNETES',
      observedAt: '2026-11-26T10:00:00Z',
      stale: false,
    }
    const now = Date.parse('2026-11-26T10:00:05Z')

    expect(displayServiceStatus(base, now)).toBe('HEALTHY')
    expect(displayServiceStatus({ ...base, observedAt: null }, now)).toBe('UNKNOWN')
    expect(displayServiceStatus({ ...base, stale: true }, now)).toBe('UNKNOWN')
    expect(displayServiceStatus(base, now + 11_000)).toBe('UNKNOWN')
  })

  it('shows the runtime source and leaves missing utilization unavailable', async () => {
    apiMock.getProjects.mockResolvedValue({ projects: [{ id: 'project-1' }] })
    apiMock.getServices.mockResolvedValue({
      services: [{
        id: 'svc-1',
        name: 'orders-service',
        namespace: 'orbit-demo',
        status: 'UNKNOWN',
        source: 'KUBERNETES',
        observedAt: null,
        stale: false,
        reason: 'cluster unavailable',
        cpuPercent: null,
        memoryUsageMb: null,
        memoryLimitMb: null,
      }],
    })
    apiMock.getIncidents.mockResolvedValue({ incidents: [] })
    apiMock.getPendingApprovals.mockResolvedValue({ approvals: [] })

    render(<MemoryRouter><DashboardPage /></MemoryRouter>)

    await waitFor(() => expect(screen.getByText('orders-service')).toBeDefined())
    expect(screen.getByText('KUBERNETES')).toBeDefined()
    expect(screen.getByText('UNKNOWN')).toBeDefined()
    expect(screen.getAllByText('Unavailable')).toHaveLength(2)
    expect(screen.getByText('cluster unavailable')).toBeDefined()
  })
})
