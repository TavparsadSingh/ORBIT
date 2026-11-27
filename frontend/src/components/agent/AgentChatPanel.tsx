import { useState, useRef, useEffect, useCallback } from 'react'
import { api } from '../../services/api'
import type { AiProvider, ChatRequest, ChatEvidence, ChatProposal } from '../../services/api/types'
import { Button } from '../Button'
import { Card } from '../Card'
import { LoadingState } from '../LoadingState'
import { ErrorState } from '../ErrorState'
import { EmptyState } from '../EmptyState'
import { NoticeBar } from '../NoticeBar'
import { formatDateTime } from '../../utils/format'

interface Props {
  serviceId: string
  serviceName: string
}

interface ChatMessage {
  id: string
  role: 'user' | 'assistant'
  content: string
  timestamp: Date
  evidence?: ChatEvidence
  proposal?: ChatProposal | null
  providerId?: string
  model?: string
  conversationId?: string
  error?: string
}

const STORAGE_KEY = 'orbit-agent-chat-'

function AgentChatPanel({ serviceId, serviceName }: Props) {
  const [providers, setProviders] = useState<AiProvider[]>([])
  const [selectedProviderId, setSelectedProviderId] = useState<string | null>(null)
  const [messages, setMessages] = useState<ChatMessage[]>([])
  const [loading, setLoading] = useState(false)
  const [initialLoading, setInitialLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [conversationId, setConversationId] = useState<string | null>(null)
  const messagesEndRef = useRef<HTMLDivElement>(null)

  const scrollToBottom = useCallback(() => {
    if (messagesEndRef.current && typeof messagesEndRef.current.scrollIntoView === 'function') {
      messagesEndRef.current.scrollIntoView({ behavior: 'smooth' })
    }
  }, [])

  useEffect(() => {
    scrollToBottom()
  }, [messages, scrollToBottom])

  // Load providers on mount
  useEffect(() => {
    loadProviders()
  }, [])

  // Load chat history from localStorage
  useEffect(() => {
    if (selectedProviderId) {
      const stored = localStorage.getItem(`${STORAGE_KEY}${serviceId}-${selectedProviderId}`)
      if (stored) {
        try {
          const parsed = JSON.parse(stored) as ChatMessage[]
          setMessages(parsed.map(m => ({ ...m, timestamp: new Date(m.timestamp) })))
          if (parsed.length > 0) {
            const lastAssistant = [...parsed].reverse().find(m => m.role === 'assistant')
            if (lastAssistant?.conversationId) {
              setConversationId(lastAssistant.conversationId)
            }
          }
        } catch {
          // Ignore corrupted storage
        }
      }
    }
    setInitialLoading(false)
  }, [serviceId, selectedProviderId])

  // Save chat history to localStorage
  useEffect(() => {
    if (selectedProviderId && messages.length > 0) {
      localStorage.setItem(`${STORAGE_KEY}${serviceId}-${selectedProviderId}`, JSON.stringify(messages))
    }
  }, [messages, serviceId, selectedProviderId])

  async function loadProviders() {
    try {
      const response = await api.getProviders()
      setProviders(response.providers)
      if (response.selectedProviderId) {
        setSelectedProviderId(response.selectedProviderId)
      } else if (response.providers.length > 0) {
        const configured = response.providers.find(p => p.configured)
        setSelectedProviderId(configured?.id ?? response.providers[0].id)
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load AI providers')
    }
  }

  const configuredProviders = providers.filter(p => p.configured)
  const hasConfiguredProvider = configuredProviders.length > 0
  const canSend = hasConfiguredProvider && selectedProviderId && !loading

  async function handleSend(message: string) {
    if (!message.trim() || !selectedProviderId) return

    const userMessage: ChatMessage = {
      id: crypto.randomUUID(),
      role: 'user',
      content: message.trim(),
      timestamp: new Date(),
    }

    setMessages(prev => [...prev, userMessage])
    setLoading(true)
    setError(null)

    const request: ChatRequest = {
      serviceId,
      providerId: selectedProviderId,
      conversationId: conversationId ?? undefined,
      message: message.trim(),
    }

    try {
      const response = await api.chatWithAgent(request)
      setConversationId(response.conversationId)

      const assistantMessage: ChatMessage = {
        id: crypto.randomUUID(),
        role: 'assistant',
        content: response.answer,
        timestamp: new Date(),
        evidence: response.evidence,
        proposal: response.proposal,
        providerId: response.providerId,
        model: response.model,
      }

      setMessages(prev => [...prev, assistantMessage])
    } catch (err) {
      const errorMessage = err instanceof Error ? err.message : 'Failed to send message'
      setError(errorMessage)

      const errorMsg: ChatMessage = {
        id: crypto.randomUUID(),
        role: 'assistant',
        content: '',
        timestamp: new Date(),
        error: errorMessage,
      }
      setMessages(prev => [...prev, errorMsg])
    } finally {
      setLoading(false)
    }
  }

  function handleProviderChange(providerId: string) {
    setSelectedProviderId(providerId)
    setConversationId(null)
    setMessages([])
  }

  function handleRetry() {
    loadProviders()
  }

  function handleClear() {
    setMessages([])
    setConversationId(null)
    if (selectedProviderId) {
      localStorage.removeItem(`${STORAGE_KEY}${serviceId}-${selectedProviderId}`)
    }
  }

  if (initialLoading) {
    return (
      <Card title="Ask Orbit">
        <LoadingState message="Loading AI providers…" />
      </Card>
    )
  }

  if (error && providers.length === 0) {
    return (
      <Card title="Ask Orbit">
        <ErrorState error={new Error(error)} onRetry={handleRetry} />
      </Card>
    )
  }

  if (!hasConfiguredProvider) {
    return (
      <Card title="Ask Orbit">
        <EmptyState
          title="No AI providers configured"
          message="Configure an AI provider (Ollama or OpenAI-compatible) in the backend to enable the agent chat."
        />
      </Card>
    )
  }

  return (
    <Card title="Ask Orbit" className="agent-chat-panel">
      <div className="chat-header">
        <ProviderSelector
          providers={configuredProviders}
          selectedProviderId={selectedProviderId}
          onChange={handleProviderChange}
        />
        {messages.length > 0 && (
          <Button variant="ghost" onClick={handleClear} title="Clear conversation">
            Clear
          </Button>
        )}
      </div>

      <div className="chat-messages" role="log" aria-live="polite" aria-label="Conversation">
        {messages.length === 0 ? (
          <div className="chat-empty">
            <p className="muted">Start a conversation about <strong>{serviceName}</strong>.</p>
            <p className="muted">Ask about health, evidence, or request a diagnosis.</p>
          </div>
        ) : (
          messages.map(msg => (
            <ChatMessageComponent key={msg.id} message={msg} />
          ))
        )}
        <div ref={messagesEndRef} />
      </div>

      {error && (
        <NoticeBar tone="danger" text={error} onClose={() => setError(null)} />
      )}

      <ChatInput
        disabled={!canSend || loading}
        loading={loading}
        onSend={handleSend}
        placeholder={hasConfiguredProvider ? 'Ask about this service…' : 'No configured provider'}
      />
    </Card>
  )
}

interface ProviderSelectorProps {
  providers: AiProvider[]
  selectedProviderId: string | null
  onChange: (providerId: string) => void
}

function ProviderSelector({ providers, selectedProviderId, onChange }: ProviderSelectorProps) {
  return (
    <div className="provider-selector">
      <label htmlFor="provider-select" className="visually-hidden">AI Provider</label>
      <select
        id="provider-select"
        value={selectedProviderId ?? ''}
        onChange={e => onChange(e.target.value)}
        className="provider-select"
        aria-label="Select AI provider"
      >
        {providers.map(provider => (
          <option key={provider.id} value={provider.id}>
            {provider.displayName} — {provider.model} {provider.local ? '(local)' : '(remote)'}
          </option>
        ))}
      </select>
      <span className="provider-badge" aria-label="Provider status">
        {providers.find(p => p.id === selectedProviderId)?.local ? '🏠 Local' : '☁️ Remote'}
      </span>
    </div>
  )
}

interface ChatMessageComponentProps {
  message: ChatMessage
}

function ChatMessageComponent({ message }: ChatMessageComponentProps) {
  const isUser = message.role === 'user'
  const isError = Boolean(message.error)

  return (
    <div className={`chat-message ${isUser ? 'user' : 'assistant'} ${isError ? 'error' : ''}`}>
      <div className="message-header">
        <span className="message-role">{isUser ? 'You' : 'Orbit'}</span>
        {!isUser && message.providerId && (
          <span className="message-model" title={`Provider: ${message.providerId}${message.model ? `, Model: ${message.model}` : ''}`}>
            {message.providerId}{message.model && ` · ${message.model}`}
          </span>
        )}
        <time className="message-time" dateTime={message.timestamp.toISOString()}>
          {message.timestamp.toLocaleTimeString()}
        </time>
      </div>

      <div className="message-content">
        {isError ? (
          <div className="error-message" role="alert">
            <span className="error-icon" aria-hidden="true">⚠</span>
            <span>{message.error}</span>
          </div>
        ) : (
          <div className="message-text">{formatMessage(message.content)}</div>
        )}

        {message.evidence && <ChatEvidenceDisplay evidence={message.evidence} />}
        {message.proposal && <ChatProposalDisplay proposal={message.proposal} />}
      </div>
    </div>
  )
}

function formatMessage(content: string) {
  // Simple markdown-like formatting for code blocks and inline code
  return (
    <div
      dangerouslySetInnerHTML={{
        __html: content
          .replace(/&/g, '&')
          .replace(/</g, '<')
          .replace(/>/g, '>')
          .replace(/`([^`]+)`/g, '<code>$1</code>')
          .replace(/\n/g, '<br />'),
      }}
    />
  )
}

interface ChatEvidenceDisplayProps {
  evidence: ChatEvidence
}

function ChatEvidenceDisplay({ evidence }: ChatEvidenceDisplayProps) {
  const isStale = evidence.stale
  const statusClass = isStale ? 'stale' : evidence.status.toLowerCase()

  return (
    <details className="evidence-block">
      <summary className="evidence-summary">
        <span className="evidence-label">Evidence</span>
        <span className={`evidence-status ${statusClass}`}>
          {evidence.source} · {isStale ? 'Stale' : evidence.status}
        </span>
        {evidence.reason && <span className="evidence-reason">{evidence.reason}</span>}
      </summary>
      <div className="evidence-details">
        <dl>
          <dt>Source</dt>
          <dd>{evidence.source}</dd>
          <dt>Status</dt>
          <dd>{evidence.status}</dd>
          <dt>Observed</dt>
          <dd>{formatDateTime(evidence.observedAt)}</dd>
          <dt>Stale</dt>
          <dd>{isStale ? 'Yes' : 'No'}</dd>
          {evidence.reason && (
            <>
              <dt>Reason</dt>
              <dd>{evidence.reason}</dd>
            </>
          )}
        </dl>
      </div>
    </details>
  )
}

interface ChatProposalDisplayProps {
  proposal: ChatProposal
}

function ChatProposalDisplay({ proposal }: ChatProposalDisplayProps) {
  return (
    <details className="proposal-block">
      <summary className="proposal-summary">
        <span className="proposal-badge">Proposal</span>
        <span className="proposal-type">{proposal.actionType}</span>
        <span className="proposal-label">(Requires human approval — not executed)</span>
      </summary>
      <div className="proposal-details">
        <dl>
          <dt>Action</dt>
          <dd><code>{proposal.actionType}</code></dd>
          <dt>Reason</dt>
          <dd>{proposal.reason}</dd>
          <dt>Parameters</dt>
          <dd><pre>{JSON.stringify(proposal.parameters, null, 2)}</pre></dd>
        </dl>
        <p className="proposal-disclaimer">
          This is a model proposal. It must pass policy validation and receive explicit human approval before execution.
        </p>
      </div>
    </details>
  )
}

interface ChatInputProps {
  disabled: boolean
  loading: boolean
  onSend: (message: string) => void
  placeholder: string
}

function ChatInput({ disabled, loading, onSend, placeholder }: ChatInputProps) {
  const [value, setValue] = useState('')
  const textareaRef = useRef<HTMLTextAreaElement>(null)

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault()
    if (value.trim() && !disabled) {
      onSend(value)
      setValue('')
    }
  }

  const handleKeyDown = (e: React.KeyboardEvent) => {
    if (e.key === 'Enter' && !e.shiftKey) {
      e.preventDefault()
      if (value.trim() && !disabled) {
        onSend(value)
        setValue('')
      }
    }
  }

  return (
    <form className="chat-input-form" onSubmit={handleSubmit}>
      <textarea
        ref={textareaRef}
        value={value}
        onChange={e => setValue(e.target.value)}
        onKeyDown={handleKeyDown}
        disabled={disabled}
        placeholder={placeholder}
        className="chat-input"
        rows={3}
        aria-label="Message"
        aria-disabled={disabled}
      />
      <div className="chat-input-actions">
        <Button
          type="submit"
          variant="primary"
          disabled={disabled || !value.trim()}
          loading={loading}
          aria-busy={loading}
        >
          {loading ? 'Sending…' : 'Send'}
        </Button>
        {disabled && (
          <span className="input-disabled-hint" aria-live="polite">
            {loading ? 'Waiting for response…' : 'Select a configured provider to chat'}
          </span>
        )}
      </div>
    </form>
  )
}

export { AgentChatPanel }
export type { ChatMessage, ChatEvidence, ChatProposal }