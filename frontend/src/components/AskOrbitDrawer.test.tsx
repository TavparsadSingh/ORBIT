// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'

const apiMock = vi.hoisted(() => ({
  getAiProviders: vi.fn(),
  getProjects: vi.fn(),
  getServices: vi.fn(),
  chatWithAgent: vi.fn(),
}))

vi.mock('../services/api', () => ({ api: apiMock }))

import { AskOrbitDrawer } from './AskOrbitDrawer'

const service = {
  id: 'service-uuid', name: 'orders', namespace: 'orbit-demo', status: 'DEGRADED',
  source: 'KUBERNETES', observedAt: '2026-11-28T00:00:00Z', stale: false,
}

function setupApi() {
  apiMock.getAiProviders.mockResolvedValue({
    providers: [
      { id: 'ollama', displayName: 'Local Ollama', configured: true, model: 'qwen-local', local: true },
      { id: 'openai-compatible', displayName: 'External API', configured: true, model: 'api-model', local: false },
    ],
    selectedProviderId: 'ollama',
  })
  apiMock.getProjects.mockResolvedValue({ projects: [{ id: 'project-1', name: 'Production' }] })
  apiMock.getServices.mockResolvedValue({ services: [service] })
  apiMock.chatWithAgent.mockResolvedValue({
    conversationId: 'conversation-1', providerId: 'ollama', model: 'qwen-local',
    answer: 'The observed rollout is degraded.',
    evidence: { source: 'KUBERNETES', status: 'DEGRADED', observedAt: service.observedAt, stale: false, reason: 'rollout incomplete' },
    proposal: { actionType: 'ROLLBACK', parameters: { targetRevision: 2 }, reason: 'The event references a failed image.' },
  })
}

describe('AskOrbitDrawer', () => {
  afterEach(() => cleanup())

  beforeEach(() => {
    vi.resetAllMocks()
    setupApi()
  })

  it('loads configured providers and shows evidence-bound read-only answers', async () => {
    render(<AskOrbitDrawer />)
    fireEvent.click(screen.getByRole('button', { name: 'Ask Orbit' }))

    await screen.findByRole('option', { name: 'orders · orbit-demo · DEGRADED' })
    expect((screen.getByLabelText('AI provider') as HTMLSelectElement).value).toBe('ollama')
    fireEvent.change(screen.getByLabelText('Message Orbit'), { target: { value: 'Why is this rollout degraded?' } })
    fireEvent.click(screen.getByRole('button', { name: 'Send' }))

    expect(await screen.findByText('The observed rollout is degraded.')).toBeTruthy()
    expect(screen.getByText(/Evidence: KUBERNETES · DEGRADED/)).toBeTruthy()
    expect(screen.getByText(/Proposal only · not executed/)).toBeTruthy()
    expect(apiMock.chatWithAgent).toHaveBeenCalledWith(expect.objectContaining({
      providerId: 'ollama', serviceId: 'service-uuid', message: 'Why is this rollout degraded?',
      externalDataConsent: false,
    }))
  })

  it('requires explicit consent before sending evidence to an external provider', async () => {
    render(<AskOrbitDrawer />)
    fireEvent.click(screen.getByRole('button', { name: 'Ask Orbit' }))
    await screen.findByRole('option', { name: 'orders · orbit-demo · DEGRADED' })
    fireEvent.change(screen.getByLabelText('AI provider'), { target: { value: 'openai-compatible' } })
    fireEvent.change(screen.getByLabelText('Message Orbit'), { target: { value: 'Explain these events.' } })

    const send = screen.getByRole('button', { name: 'Send' })
    expect((send as HTMLButtonElement).disabled).toBe(true)
    fireEvent.click(screen.getByLabelText(/Send this service’s Kubernetes evidence/))
    expect((send as HTMLButtonElement).disabled).toBe(false)
    fireEvent.click(send)

    await waitFor(() => expect(apiMock.chatWithAgent).toHaveBeenCalledWith(expect.objectContaining({
      providerId: 'openai-compatible', externalDataConsent: true,
    })))
  })

  it('shows provider failure without generating a made-up assistant response', async () => {
    apiMock.chatWithAgent.mockRejectedValue(new Error('The selected AI provider is unavailable.'))
    render(<AskOrbitDrawer />)
    fireEvent.click(screen.getByRole('button', { name: 'Ask Orbit' }))
    await screen.findByRole('option', { name: 'orders · orbit-demo · DEGRADED' })
    fireEvent.change(screen.getByLabelText('Message Orbit'), { target: { value: 'What is the current state?' } })
    fireEvent.click(screen.getByRole('button', { name: 'Send' }))

    expect((await screen.findByRole('alert')).textContent).toContain('The selected AI provider is unavailable.')
    expect(screen.queryByText(/I think the service/)).toBeNull()
  })

  it('does not offer stale, mock, or untimestamped services as live targets', async () => {
    apiMock.getServices.mockResolvedValue({ services: [
      { ...service, id: 'stale', stale: true },
      { ...service, id: 'simulator', source: 'SIMULATOR' },
      { ...service, id: 'pending', observedAt: null },
    ] })
    render(<AskOrbitDrawer />)
    fireEvent.click(screen.getByRole('button', { name: 'Ask Orbit' }))

    expect(await screen.findByText(/No fresh Kubernetes observation is available/)).toBeTruthy()
    expect(screen.queryByRole('option', { name: /stale|simulator|pending/i })).toBeNull()
  })
})
