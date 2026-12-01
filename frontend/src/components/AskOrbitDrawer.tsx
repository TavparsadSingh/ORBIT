import { useEffect, useMemo, useState, type FormEvent } from 'react'
import { api } from '../services/api'
import type { AgentEvidence, AgentMessage, AgentProposal, AiProvider, ServiceSummary } from '../services/api/types'

type AgentTurn = AgentMessage & {
  evidence?: AgentEvidence
  model?: string
  proposal?: AgentProposal | null
}

function formatTime(value?: string): string {
  if (!value) return 'Time unavailable'
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? 'Time unavailable' : date.toLocaleString()
}

export function AskOrbitDrawer() {
  const [open, setOpen] = useState(false)
  const [loading, setLoading] = useState(false)
  const [providers, setProviders] = useState<AiProvider[]>([])
  const [providerId, setProviderId] = useState('')
  const [projectId, setProjectId] = useState('')
  const [services, setServices] = useState<ServiceSummary[]>([])
  const [serviceId, setServiceId] = useState('')
  const [conversationId, setConversationId] = useState<string>()
  const [messages, setMessages] = useState<AgentTurn[]>([])
  const [message, setMessage] = useState('')
  const [externalConsent, setExternalConsent] = useState(false)
  const [error, setError] = useState<string>()

  const configuredProviders = useMemo(() => providers.filter((provider) => provider.configured), [providers])
  const selectedProvider = configuredProviders.find((provider) => provider.id === providerId)
  const liveServices = useMemo(() => services.filter((service) =>
    service.source === 'KUBERNETES' && service.stale !== true && Boolean(service.observedAt)), [services])

  const openDrawer = () => {
    setOpen(true)
    setLoading(true)
    setError(undefined)
    Promise.all([api.getAiProviders(), api.getProjects()])
      .then(async ([providerResponse, projectResponse]) => {
        const project = projectResponse.projects[0]
        if (!project) throw new Error('Your account has no project to inspect.')
        const serviceResponse = await api.getServices(project.id)
        const configured = providerResponse.providers.filter((provider) => provider.configured)
        setProviders(providerResponse.providers)
        setProviderId((current) => current || providerResponse.selectedProviderId || configured[0]?.id || '')
        setProjectId(project.id)
        setServices(serviceResponse.services)
        setServiceId((current) => current || serviceResponse.services.find((service) =>
          service.source === 'KUBERNETES' && service.stale !== true && service.observedAt)?.id || '')
      })
      .catch((reason: unknown) => setError(reason instanceof Error ? reason.message : 'Orbit could not load live services or providers.'))
      .finally(() => setLoading(false))
  }

  useEffect(() => {
    if (!open || !projectId) return
    const refresh = () => {
      api.getServices(projectId).then((result) => {
        setServices(result.services)
        setServiceId((current) => {
          if (result.services.some((service) => service.id === current && service.source === 'KUBERNETES' && service.stale !== true && service.observedAt)) return current
          return result.services.find((service) => service.source === 'KUBERNETES' && service.stale !== true && service.observedAt)?.id || ''
        })
      }).catch(() => { /* Keep the last timestamped observation visible; sending still fails closed in the backend. */ })
    }
    const timer = window.setInterval(refresh, 5000)
    return () => window.clearInterval(timer)
  }, [open, projectId])

  const changeProvider = (next: string) => {
    setProviderId(next)
    setMessages([])
    setConversationId(undefined)
    setExternalConsent(false)
  }

  const changeService = (next: string) => {
    setServiceId(next)
    setMessages([])
    setConversationId(undefined)
  }

  const sendMessage = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const content = message.trim()
    if (!content || !serviceId || !providerId || loading) return
    setLoading(true)
    setError(undefined)
    try {
      const result = await api.chatWithAgent({
        serviceId,
        providerId,
        conversationId,
        message: content,
        history: messages.map(({ role, content: turnContent }) => ({ role, content: turnContent })),
        externalDataConsent: selectedProvider?.local === false && externalConsent,
      })
      setConversationId(result.conversationId)
      setMessages((current) => [
        ...current,
        { role: 'user', content },
        { role: 'assistant', content: result.answer, evidence: result.evidence, model: result.model, proposal: result.proposal },
      ])
      setMessage('')
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Orbit could not reach the selected provider.')
    } finally {
      setLoading(false)
    }
  }

  return (
    <>
      <button type="button" className="ask-orbit-trigger" onClick={openDrawer} aria-haspopup="dialog">
        Ask Orbit
      </button>
      {open && (
        <div className="agent-overlay" onMouseDown={(event) => { if (event.target === event.currentTarget) setOpen(false) }}>
          <section className="agent-drawer" role="dialog" aria-modal="true" aria-labelledby="agent-title">
            <header className="agent-header">
              <div>
                <p className="agent-eyebrow">READ ONLY · LIVE EVIDENCE</p>
                <h2 id="agent-title">Ask Orbit</h2>
                <p>Discuss a registered workload. Orbit cannot execute or approve actions from this chat.</p>
              </div>
              <button type="button" className="agent-close" aria-label="Close Ask Orbit" onClick={() => setOpen(false)}>×</button>
            </header>

            <div className="agent-controls">
              <label>
                Service
                <select value={serviceId} onChange={(event) => changeService(event.target.value)} disabled={loading || liveServices.length === 0}>
                  {liveServices.length === 0 && <option value="">Waiting for fresh Kubernetes health…</option>}
                  {liveServices.map((service) => <option key={service.id} value={service.id}>{service.name} · {service.namespace} · {service.status}</option>)}
                </select>
              </label>
              <label>
                AI provider
                <select value={providerId} onChange={(event) => changeProvider(event.target.value)} disabled={loading || configuredProviders.length === 0}>
                  {configuredProviders.length === 0 && <option value="">No provider configured</option>}
                  {configuredProviders.map((provider) => <option key={provider.id} value={provider.id}>
                    {provider.displayName} · {provider.model}{provider.contextTokens ? ` · ${Math.round(provider.contextTokens / 1024)}K context` : ''}
                  </option>)}
                </select>
              </label>
            </div>

            {selectedProvider?.local === false && (
              <label className="agent-consent">
                <input type="checkbox" checked={externalConsent} onChange={(event) => setExternalConsent(event.target.checked)} />
                Send this service’s Kubernetes evidence to the selected external API for this chat.
              </label>
            )}

            {error && <div className="agent-error" role="alert">{error}</div>}
            {liveServices.length === 0 && !loading && !error && (
              <div className="agent-empty">No fresh Kubernetes observation is available. Configure and validate a cluster target, register a Deployment, then wait for its health timestamp.</div>
            )}
            {configuredProviders.length === 0 && !loading && !error && (
              <div className="agent-empty">No AI provider is configured. Configure Ollama locally or an OpenAI-compatible endpoint on the server. API credentials never belong in the browser.</div>
            )}

            <div className="agent-messages" aria-live="polite">
              {messages.length === 0 && <div className="agent-welcome">Ask about the selected workload’s current health, rollout, events, or logs.</div>}
              {messages.map((turn, index) => (
                <article className={`agent-message agent-message-${turn.role}`} key={`${index}-${turn.role}`}>
                  <strong>{turn.role === 'user' ? 'You' : `Orbit${turn.model ? ` · ${turn.model}` : ''}`}</strong>
                  <p>{turn.content}</p>
                  {turn.evidence && <small>Evidence: {turn.evidence.source} · {turn.evidence.status} · observed {formatTime(turn.evidence.observedAt)}{turn.evidence.stale ? ' · stale' : ''}</small>}
                  {turn.proposal && <div className="agent-proposal"><strong>Proposal only · not executed</strong><p>{turn.proposal.actionType}: {turn.proposal.reason}</p></div>}
                </article>
              ))}
              {loading && messages.length > 0 && <div className="agent-loading" role="status">Orbit is checking current evidence…</div>}
            </div>

            <form className="agent-composer" onSubmit={sendMessage}>
              <label className="sr-only" htmlFor="agent-message">Message Orbit</label>
              <textarea id="agent-message" value={message} maxLength={4000} rows={3} onChange={(event) => setMessage(event.target.value)} placeholder="Ask about this workload…" disabled={!serviceId || !providerId || loading} />
              <button type="submit" disabled={!message.trim() || !serviceId || !providerId || loading || (selectedProvider?.local === false && !externalConsent)}>{loading ? 'Working…' : 'Send'}</button>
            </form>
          </section>
        </div>
      )}
    </>
  )
}
