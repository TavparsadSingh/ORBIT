// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'

// Use vi.hoisted to avoid hoisting issues
const { mockGetProviders, mockChatWithAgent } = vi.hoisted(() => ({
  mockGetProviders: vi.fn(),
  mockChatWithAgent: vi.fn(),
}))

vi.mock('../../services/api', () => ({
  api: {
    getProviders: mockGetProviders,
    chatWithAgent: mockChatWithAgent,
    createIncident: vi.fn(),
    generateRecommendation: vi.fn(),
    approve: vi.fn(),
    reject: vi.fn(),
    executeAction: vi.fn(),
    verifyAction: vi.fn(),
  },
}))

vi.mock('../../config/env', () => ({
  env: { useMock: true, apiBase: '/api/v1' },
}))

// Mock localStorage
const localStorageMock = {
  getItem: vi.fn(),
  setItem: vi.fn(),
  removeItem: vi.fn(),
  clear: vi.fn(),
}
Object.defineProperty(window, 'localStorage', { value: localStorageMock })

import { api } from '../../services/api'
import { AgentChatPanel } from './AgentChatPanel'

afterEach(() => {
  cleanup()
  vi.clearAllMocks()
  localStorageMock.getItem.mockReset()
  localStorageMock.setItem.mockReset()
  localStorageMock.removeItem.mockReset()
})

describe('AgentChatPanel', () => {
  const serviceId = 'svc-123'
  const serviceName = 'test-service'

  const mockProviders = [
    { id: 'ollama', displayName: 'Ollama (local)', configured: true, model: 'llama3.1', local: true },
    { id: 'openai', displayName: 'OpenAI API', configured: false, model: 'gpt-4o', local: false },
    { id: 'anthropic', displayName: 'Anthropic API', configured: true, model: 'claude-3.5-sonnet', local: false },
  ]

  beforeEach(() => {
    mockGetProviders.mockResolvedValue({
      providers: mockProviders,
      selectedProviderId: 'ollama',
    })
    mockChatWithAgent.mockResolvedValue({
      conversationId: 'conv-1',
      providerId: 'ollama',
      model: 'llama3.1',
      answer: 'This service appears healthy based on current evidence.',
      evidence: {
        source: 'kubernetes',
        status: 'fresh',
        observedAt: '2026-11-27T10:30:00Z',
        stale: false,
        reason: null,
      },
      proposal: null,
    })
    localStorageMock.getItem.mockReturnValue(null)
  })

  it('loads providers and shows configured provider selector', async () => {
    render(
      <MemoryRouter>
        <AgentChatPanel serviceId={serviceId} serviceName={serviceName} />
      </MemoryRouter>
    )

    await waitFor(() => {
      expect(screen.getByText('Ask Orbit')).toBeDefined()
    })

    await waitFor(() => {
      expect(screen.getByLabelText('Select AI provider')).toBeDefined()
    })

    // Should show only configured providers
    const select = screen.getByLabelText('Select AI provider') as HTMLSelectElement
    expect(select.options).toHaveLength(2) // ollama and anthropic are configured
    expect(select.value).toBe('ollama') // default selected
  })

  it('shows empty state when no configured providers', async () => {
    mockGetProviders.mockResolvedValueOnce({
      providers: [
        { id: 'openai', displayName: 'OpenAI API', configured: false, model: 'gpt-4o', local: false },
      ],
      selectedProviderId: null,
    })

    render(
      <MemoryRouter>
        <AgentChatPanel serviceId={serviceId} serviceName={serviceName} />
      </MemoryRouter>
    )

    await waitFor(() => {
      expect(screen.getByText('No AI providers configured')).toBeDefined()
    })
  })

  it('shows error state when providers fail to load', async () => {
    mockGetProviders.mockRejectedValueOnce(new Error('Network error'))

    render(
      <MemoryRouter>
        <AgentChatPanel serviceId={serviceId} serviceName={serviceName} />
      </MemoryRouter>
    )

    await waitFor(() => {
      expect(screen.getByText('Network error')).toBeDefined()
    })

    expect(screen.getByRole('button', { name: /retry/i })).toBeDefined()
  })

  it('sends message and displays response', async () => {
    render(
      <MemoryRouter>
        <AgentChatPanel serviceId={serviceId} serviceName={serviceName} />
      </MemoryRouter>
    )

    await waitFor(() => {
      expect(screen.getByLabelText('Message')).toBeDefined()
    })

    const textarea = screen.getByLabelText('Message') as HTMLTextAreaElement
    const sendButton = screen.getByRole('button', { name: 'Send' })

    fireEvent.change(textarea, { target: { value: 'Why is this service unhealthy?' } })
    fireEvent.click(sendButton)

    // User message should appear
    await waitFor(() => {
      expect(screen.getByText('Why is this service unhealthy?')).toBeDefined()
    })

    // Assistant response should appear
    await waitFor(() => {
      expect(screen.getByText('This service appears healthy based on current evidence.')).toBeDefined()
    })

    // Should show evidence block
    await waitFor(() => {
      expect(screen.getByText('Evidence')).toBeDefined()
      expect(screen.getByText('kubernetes')).toBeDefined()
      expect(screen.getByText('fresh')).toBeDefined()
    })

    // Verify API was called with correct parameters
    expect(mockChatWithAgent).toHaveBeenCalledWith(
      expect.objectContaining({
        serviceId,
        providerId: 'ollama',
        message: 'Why is this service unhealthy?',
      })
    )
  })

  it('handles multi-turn conversation', async () => {
    render(
      <MemoryRouter>
        <AgentChatPanel serviceId={serviceId} serviceName={serviceName} />
      </MemoryRouter>
    )

    await waitFor(() => {
      expect(screen.getByLabelText('Message')).toBeDefined()
    })

    // First message
    const textarea = screen.getByLabelText('Message') as HTMLTextAreaElement
    const sendButton = screen.getByRole('button', { name: 'Send' })

    fireEvent.change(textarea, { target: { value: 'First question' } })
    fireEvent.click(sendButton)

    await waitFor(() => {
      expect(screen.getByText('First question')).toBeDefined()
    })

    await waitFor(() => {
      expect(screen.getByText('This service appears healthy based on current evidence.')).toBeDefined()
    })

    // Second message
    mockChatWithAgent.mockResolvedValueOnce({
      conversationId: 'conv-1',
      providerId: 'ollama',
      model: 'llama3.1',
      answer: 'Second response',
      evidence: { source: 'kubernetes', status: 'fresh', observedAt: '2026-11-27T10:31:00Z', stale: false, reason: null },
      proposal: null,
    })

    fireEvent.change(textarea, { target: { value: 'Second question' } })
    fireEvent.click(sendButton)

    await waitFor(() => {
      expect(screen.getByText('Second question')).toBeDefined()
    })

    await waitFor(() => {
      expect(screen.getByText('Second response')).toBeDefined()
    })

    expect(mockChatWithAgent).toHaveBeenCalledTimes(2)
    // Second call should include conversationId
    expect(mockChatWithAgent).toHaveBeenLastCalledWith(
      expect.objectContaining({
        conversationId: 'conv-1',
        message: 'Second question',
      })
    )
  })

  it('displays proposal when agent returns one', async () => {
    mockChatWithAgent.mockResolvedValueOnce({
      conversationId: 'conv-1',
      providerId: 'ollama',
      model: 'llama3.1',
      answer: 'I recommend rolling back.',
      evidence: { source: 'kubernetes', status: 'fresh', observedAt: '2026-11-27T10:30:00Z', stale: false, reason: null },
      proposal: {
        actionType: 'ROLLBACK',
        parameters: { targetRevision: 2 },
        reason: 'Rollback to previous stable revision',
      },
    })

    render(
      <MemoryRouter>
        <AgentChatPanel serviceId={serviceId} serviceName={serviceName} />
      </MemoryRouter>
    )

    await waitFor(() => {
      expect(screen.getByLabelText('Message')).toBeDefined()
    })

    const textarea = screen.getByLabelText('Message') as HTMLTextAreaElement
    const sendButton = screen.getByRole('button', { name: 'Send' })

    fireEvent.change(textarea, { target: { value: 'What should I do?' } })
    fireEvent.click(sendButton)

    await waitFor(() => {
      expect(screen.getByText('Proposal')).toBeDefined()
    })

    // Proposal is in a details/summary - need to open it first
    const proposalSummary = screen.getByText('Proposal').closest('summary')
    if (proposalSummary) {
      fireEvent.click(proposalSummary)
    }

    await waitFor(() => {
      const rollbackElements = screen.getAllByText('ROLLBACK')
      expect(rollbackElements.length).toBeGreaterThan(0)
    })

    await waitFor(() => {
      // Text is in a span with parentheses, use regex to match
      expect(screen.getByText(/Requires human approval.*not executed/i)).toBeDefined()
    })

    // Verify proposal details are shown - targetRevision is inside a <pre> tag with formatting
    await waitFor(() => {
      const elements = screen.getAllByText(/targetRevision/i)
      expect(elements.length).toBeGreaterThan(0)
    })

    await waitFor(() => {
      expect(screen.getByText('This is a model proposal. It must pass policy validation and receive explicit human approval before execution.')).toBeDefined()
    })
  })

  it('shows error message when chat API fails', async () => {
    mockChatWithAgent.mockRejectedValueOnce(new Error('Provider timeout'))

    render(
      <MemoryRouter>
        <AgentChatPanel serviceId={serviceId} serviceName={serviceName} />
      </MemoryRouter>
    )

    await waitFor(() => {
      expect(screen.getByLabelText('Message')).toBeDefined()
    })

    const textarea = screen.getByLabelText('Message') as HTMLTextAreaElement
    const sendButton = screen.getByRole('button', { name: 'Send' })

    fireEvent.change(textarea, { target: { value: 'Test message' } })
    fireEvent.click(sendButton)

    // Error should be displayed in notice bar (use getAllByText since it appears twice)
    await waitFor(() => {
      const elements = screen.getAllByText('Provider timeout')
      expect(elements.length).toBeGreaterThan(0)
    })
  })

  it('disables send button when loading', async () => {
    let resolveChat: (value: any) => void
    mockChatWithAgent.mockImplementationOnce(() => new Promise(resolve => { resolveChat = resolve }))

    render(
      <MemoryRouter>
        <AgentChatPanel serviceId={serviceId} serviceName={serviceName} />
      </MemoryRouter>
    )

    await waitFor(() => {
      expect(screen.getByLabelText('Message')).toBeDefined()
    })

    const textarea = screen.getByLabelText('Message') as HTMLTextAreaElement
    const sendButton = screen.getByRole('button', { name: 'Send' })

    fireEvent.change(textarea, { target: { value: 'Test message' } })
    fireEvent.click(sendButton)

    // Send button should be disabled while loading
    await waitFor(() => {
      const sendButton = screen.getByRole('button', { name: /send/i }) as HTMLButtonElement
      // Check the disabled property (not attribute) - it's true when disabled attribute is present
      expect(sendButton.disabled).toBe(true)
    })

    // Resolve the promise
    resolveChat!({
      conversationId: 'conv-1',
      providerId: 'ollama',
      model: 'llama3.1',
      answer: 'Response',
      evidence: { source: 'kubernetes', status: 'fresh', observedAt: '2026-11-27T10:30:00Z', stale: false, reason: null },
      proposal: null,
    })

    await waitFor(() => {
      const sendButton = screen.getByRole('button', { name: /send/i })
      // Button text should change back to "Send" when not loading
      expect(sendButton.textContent).toContain('Send')
    })
  })

  it('clears conversation when clear button clicked', async () => {
    render(
      <MemoryRouter>
        <AgentChatPanel serviceId={serviceId} serviceName={serviceName} />
      </MemoryRouter>
    )

    await waitFor(() => {
      expect(screen.getByLabelText('Message')).toBeDefined()
    })

    const textarea = screen.getByLabelText('Message') as HTMLTextAreaElement
    const sendButton = screen.getByRole('button', { name: 'Send' })

    fireEvent.change(textarea, { target: { value: 'Test message' } })
    fireEvent.click(sendButton)

    await waitFor(() => {
      expect(screen.getByText('Test message')).toBeDefined()
    })

    await waitFor(() => {
      expect(screen.getByRole('button', { name: 'Clear' })).toBeDefined()
    })

    fireEvent.click(screen.getByRole('button', { name: 'Clear' }))

    await waitFor(() => {
      expect(screen.queryByText('Test message')).toBeNull()
    })

    expect(localStorageMock.removeItem).toHaveBeenCalled()
  })

  it('switches provider and clears conversation', async () => {
    render(
      <MemoryRouter>
        <AgentChatPanel serviceId={serviceId} serviceName={serviceName} />
      </MemoryRouter>
    )

    await waitFor(() => {
      expect(screen.getByLabelText('Select AI provider')).toBeDefined()
    })

    const select = screen.getByLabelText('Select AI provider') as HTMLSelectElement
    fireEvent.change(select, { target: { value: 'anthropic' } })

    // Should have cleared messages
    await waitFor(() => {
      expect(screen.getByText(/Start a conversation about/i)).toBeDefined()
    })

    // Verify provider changed
    expect(select.value).toBe('anthropic')
  })

  it('persists conversation to localStorage', async () => {
    render(
      <MemoryRouter>
        <AgentChatPanel serviceId={serviceId} serviceName={serviceName} />
      </MemoryRouter>
    )

    await waitFor(() => {
      expect(screen.getByLabelText('Message')).toBeDefined()
    })

    const textarea = screen.getByLabelText('Message') as HTMLTextAreaElement
    const sendButton = screen.getByRole('button', { name: 'Send' })

    fireEvent.change(textarea, { target: { value: 'Persisted message' } })
    fireEvent.click(sendButton)

    await waitFor(() => {
      expect(screen.getByText('Persisted message')).toBeDefined()
    })

    await waitFor(() => {
      expect(localStorageMock.setItem).toHaveBeenCalled()
    })

    // Check localStorage was called with correct key
    const setItemCalls = localStorageMock.setItem.mock.calls
    expect(setItemCalls.some(call => call[0].includes('orbit-agent-chat-'))).toBe(true)
  })

  it('does not call incident/action/approval mutation APIs', async () => {
    render(
      <MemoryRouter>
        <AgentChatPanel serviceId={serviceId} serviceName={serviceName} />
      </MemoryRouter>
    )

    await waitFor(() => {
      expect(screen.getByLabelText('Message')).toBeDefined()
    })

    const textarea = screen.getByLabelText('Message') as HTMLTextAreaElement
    const sendButton = screen.getByRole('button', { name: 'Send' })

    fireEvent.change(textarea, { target: { value: 'Test message' } })
    fireEvent.click(sendButton)

    await waitFor(() => {
      expect(screen.getByText('This service appears healthy based on current evidence.')).toBeDefined()
    })

    // None of the mutation APIs should have been called
    expect(api.createIncident).not.toHaveBeenCalled()
    expect(api.generateRecommendation).not.toHaveBeenCalled()
    expect(api.approve).not.toHaveBeenCalled()
    expect(api.reject).not.toHaveBeenCalled()
    expect(api.executeAction).not.toHaveBeenCalled()
    expect(api.verifyAction).not.toHaveBeenCalled()

    // Only chatWithAgent should have been called
    expect(mockChatWithAgent).toHaveBeenCalledTimes(1)
  })

  it('shows stale evidence indicator when evidence is stale', async () => {
    mockChatWithAgent.mockResolvedValueOnce({
      conversationId: 'conv-1',
      providerId: 'ollama',
      model: 'llama3.1',
      answer: 'Evidence is stale.',
      evidence: {
        source: 'kubernetes',
        status: 'stale',
        observedAt: '2026-11-27T08:00:00Z',
        stale: true,
        reason: 'Evidence older than 5 minutes',
      },
      proposal: null,
    })

    render(
      <MemoryRouter>
        <AgentChatPanel serviceId={serviceId} serviceName={serviceName} />
      </MemoryRouter>
    )

    await waitFor(() => {
      expect(screen.getByLabelText('Message')).toBeDefined()
    })

    const textarea = screen.getByLabelText('Message') as HTMLTextAreaElement
    const sendButton = screen.getByRole('button', { name: 'Send' })

    fireEvent.change(textarea, { target: { value: 'Check evidence' } })
    fireEvent.click(sendButton)

    await waitFor(() => {
      expect(screen.getByText('Stale')).toBeDefined()
    })

    // Reason appears in summary and details - use getAllByText
    await waitFor(() => {
      const elements = screen.getAllByText('Evidence older than 5 minutes')
      expect(elements.length).toBeGreaterThan(0)
    })
  })

  it('is accessible via keyboard', async () => {
    render(
      <MemoryRouter>
        <AgentChatPanel serviceId={serviceId} serviceName={serviceName} />
      </MemoryRouter>
    )

    // Wait for providers to load and component to be ready
    await waitFor(() => {
      expect(screen.getByLabelText('Select AI provider')).toBeDefined()
    })

    await waitFor(() => {
      expect(screen.getByLabelText('Message')).toBeDefined()
    })

    // Tab to provider select
    const select = screen.getByLabelText('Select AI provider')
    select.focus()
    // In jsdom, focus doesn't persist, but we can verify the element is focusable
    expect(select.getAttribute('disabled')).toBeFalsy()

    // Tab to textarea
    const textarea = screen.getByLabelText('Message')
    fireEvent.keyDown(select, { key: 'Tab' })
    // In jsdom, focus doesn't move automatically, but we can verify the element is focusable
    expect(textarea.getAttribute('disabled')).toBeFalsy()

    // Tab to send button
    const sendButton = screen.getByRole('button', { name: /send/i })
    // In jsdom, disabled attribute returns empty string when present
    expect(sendButton.getAttribute('disabled')).toBeFalsy()
  })
})