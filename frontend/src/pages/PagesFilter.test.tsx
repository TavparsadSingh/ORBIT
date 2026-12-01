// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ToastProvider } from '../components/toast/ToastProvider'
import { mockApi } from '../services/mock/mockApi'
import IncidentsPage from './IncidentsPage'
import ServicesPage from './ServicesPage'

vi.mock('../services/api', () => ({ api: mockApi }))
vi.mock('../hooks/useLiveTelemetry', () => ({
  useLiveTelemetry: () => ({ live: false, toggle: vi.fn() }),
}))

describe('ServicesPage & IncidentsPage filters', () => {
  beforeEach(async () => {
    await mockApi.login({ username: 'operator', password: 'orbit' })
  })

  afterEach(() => {
    cleanup()
  })

  it('filters services by search query and shows filtered empty state with clear button', async () => {
    render(
      <ToastProvider>
        <MemoryRouter>
          <ServicesPage />
        </MemoryRouter>
      </ToastProvider>,
    )

    await waitFor(() => {
      expect(screen.getByRole('searchbox', { name: /Search services/i })).toBeTruthy()
    })

    const search = screen.getByRole('searchbox', { name: /Search services/i })
    fireEvent.change(search, { target: { value: 'nonexistent-svc-xyz' } })

    expect(screen.getByText('No matching services')).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: /Clear filters/i }))

    expect(screen.queryByText('No matching services')).toBeNull()
  })

  it('filters incidents by status pill and search query with clear button', async () => {
    render(
      <ToastProvider>
        <MemoryRouter>
          <IncidentsPage />
        </MemoryRouter>
      </ToastProvider>,
    )

    await waitFor(() => {
      expect(screen.getByRole('searchbox', { name: /Search incidents/i })).toBeTruthy()
    })

    fireEvent.click(screen.getByRole('button', { name: 'Failed / Rejected' }))
    const search = screen.getByRole('searchbox', { name: /Search incidents/i })
    fireEvent.change(search, { target: { value: 'nonexistent-inc-xyz' } })

    expect(screen.getByText('No matching incidents')).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: /Clear filters/i }))

    expect(screen.queryByText('No matching incidents')).toBeNull()
  })
})
