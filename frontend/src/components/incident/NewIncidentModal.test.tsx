// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { NewIncidentModal } from './NewIncidentModal'
import { api } from '../../services/api'

vi.mock('../../services/api', () => ({
  api: {
    createIncident: vi.fn().mockResolvedValue({ incidentId: 'INC-009', status: 'INVESTIGATING' }),
  },
}))

const mockNavigate = vi.fn()
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return {
    ...actual,
    useNavigate: () => mockNavigate,
  }
})

afterEach(() => {
  cleanup()
  vi.clearAllMocks()
})

describe('NewIncidentModal', () => {
  it('does not render when isOpen is false', () => {
    render(
      <MemoryRouter>
        <NewIncidentModal isOpen={false} onClose={vi.fn()} />
      </MemoryRouter>,
    )
    expect(screen.queryByText(/New Incident \/ NL Intent Simulator/i)).toBeNull()
  })

  it('renders presets and fields when open', () => {
    render(
      <MemoryRouter>
        <NewIncidentModal isOpen={true} onClose={vi.fn()} />
      </MemoryRouter>,
    )
    expect(screen.getByText(/New Incident \/ NL Intent Simulator/i)).toBeDefined()
    expect(screen.getByText('CrashLoop (orders)')).toBeDefined()
    expect(screen.getByText('OOMKilled (payments)')).toBeDefined()
    expect(screen.getByText('ImagePull (inventory)')).toBeDefined()
  })

  it('selects preset and updates form fields', () => {
    render(
      <MemoryRouter>
        <NewIncidentModal isOpen={true} onClose={vi.fn()} />
      </MemoryRouter>,
    )

    const oomChip = screen.getByText('OOMKilled (payments)')
    fireEvent.click(oomChip)

    const serviceSelect = screen.getByLabelText('Target Service') as HTMLSelectElement
    const failureSelect = screen.getByLabelText('Failure Class') as HTMLSelectElement
    const textarea = screen.getByLabelText(/Natural-Language Operational Request/i) as HTMLTextAreaElement

    expect(serviceSelect.value).toBe('svc-payments')
    expect(failureSelect.value).toBe('OOMKilled')
    expect(textarea.value).toContain('payments pod hit OOMKilled')
  })

  it('submits incident and navigates to the new incident page', async () => {
    const onClose = vi.fn()
    render(
      <MemoryRouter>
        <NewIncidentModal isOpen={true} onClose={onClose} projectId="project-1" />
      </MemoryRouter>,
    )

    const submitBtn = screen.getByRole('button', { name: 'Create & Investigate' })
    fireEvent.click(submitBtn)

    await waitFor(() => {
      expect(api.createIncident).toHaveBeenCalledWith(
        expect.objectContaining({
          projectId: 'project-1',
          source: 'OPERATOR',
        }),
      )
      expect(onClose).toHaveBeenCalled()
      expect(mockNavigate).toHaveBeenCalledWith('/incidents/INC-009')
    })
  })
})
