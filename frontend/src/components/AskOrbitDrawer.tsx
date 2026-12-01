import { AnimatePresence, motion } from 'framer-motion'
import { ArrowRight, Bot, Loader2, Send, Sparkles, X } from 'lucide-react'
import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../services/api'
import { analyzeOperatorQuery, type AssistantAnswer } from '../utils/assistantQuery'
import { useToast } from './toast/useToast'

interface Props {
  open: boolean
  onClose: () => void
}

const QUICK_PROMPTS = [
  'Did any services crash in the last 24 hours?',
  'Which services are degraded right now?',
  'What approvals are pending?',
  'Summarize current system status',
]

export function AskOrbitDrawer({ open, onClose }: Props) {
  const toast = useToast()
  const [query, setQuery] = useState('')
  const [loading, setLoading] = useState(false)
  const [answer, setAnswer] = useState<AssistantAnswer | null>(null)

  const runQuery = useCallback(
    async (questionText: string) => {
      const trimmed = questionText.trim()
      if (!trimmed) return
      setQuery(trimmed)
      setLoading(true)
      try {
        const projectsRes = await api.getProjects()
        const projectId = projectsRes.projects[0]?.id
        const [servicesRes, incidentsRes, approvalsRes] = await Promise.all([
          projectId ? api.getServices(projectId) : Promise.resolve({ services: [] }),
          projectId ? api.getIncidents(projectId) : Promise.resolve({ incidents: [] }),
          api.getPendingApprovals(),
        ])

        const result = analyzeOperatorQuery(trimmed, {
          services: servicesRes.services,
          incidents: incidentsRes.incidents,
          approvals: approvalsRes.approvals,
        })
        setAnswer(result)
      } catch (err) {
        const message = err instanceof Error ? err.message : 'Unable to query ORBIT state'
        toast.error({ id: 'ask-orbit-error', title: 'ORBIT AI Query Failed', message })
      } finally {
        setLoading(false)
      }
    },
    [toast],
  )

  useEffect(() => {
    if (!open) return
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose()
    }
    window.addEventListener('keydown', onKeyDown)
    return () => window.removeEventListener('keydown', onKeyDown)
  }, [open, onClose])

  const handleSubmit = (e: FormEvent) => {
    e.preventDefault()
    void runQuery(query)
  }

  return (
    <AnimatePresence>
      {open && (
        <motion.div
          className="ask-overlay"
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          exit={{ opacity: 0 }}
          onClick={onClose}
          role="dialog"
          aria-modal="true"
          aria-label="Ask ORBIT AI Assistant"
        >
          <motion.div
            className="ask-drawer"
            initial={{ opacity: 0, y: -16, scale: 0.98 }}
            animate={{ opacity: 1, y: 0, scale: 1 }}
            exit={{ opacity: 0, y: -12, scale: 0.98 }}
            transition={{ type: 'spring', stiffness: 380, damping: 30 }}
            onClick={(e) => e.stopPropagation()}
          >
            <div className="ask-head">
              <div className="ask-title-row">
                <Bot size={18} style={{ color: 'var(--info)' }} aria-hidden="true" />
                <span>Ask ORBIT AI</span>
                <span className="badge badge-info">Read-Only Evidence Mode</span>
              </div>
              <button type="button" className="toast-close" onClick={onClose} aria-label="Close Ask ORBIT AI">
                <X size={16} aria-hidden="true" />
              </button>
            </div>

            <div className="ask-body">
              <form className="ask-form" onSubmit={handleSubmit}>
                <input
                  type="text"
                  className="ask-input"
                  placeholder="Ask e.g. Did any services crash in the last 24 hours?"
                  value={query}
                  onChange={(e) => setQuery(e.target.value)}
                  autoFocus
                />
                <button type="submit" className="btn btn-primary" disabled={loading || !query.trim()}>
                  {loading ? <Loader2 size={15} className="spin" aria-hidden="true" /> : <Send size={15} aria-hidden="true" />}
                  <span style={{ marginLeft: 6 }}>Ask</span>
                </button>
              </form>

              <div className="ask-chips" aria-label="Suggested questions">
                {QUICK_PROMPTS.map((prompt) => (
                  <button
                    key={prompt}
                    type="button"
                    className="ask-chip"
                    onClick={() => void runQuery(prompt)}
                  >
                    <Sparkles size={11} style={{ marginRight: 5, verticalAlign: '-1px' }} aria-hidden="true" />
                    {prompt}
                  </button>
                ))}
              </div>

              {loading && (
                <div className="ask-answer-card" style={{ alignItems: 'center', padding: 24 }}>
                  <Loader2 size={20} className="spin" style={{ color: 'var(--info)' }} aria-hidden="true" />
                  <span className="muted" style={{ fontSize: 13 }}>
                    Scanning live services, incidents, and approval records…
                  </span>
                </div>
              )}

              {!loading && answer && (
                <motion.div
                  className="ask-answer-card"
                  initial={{ opacity: 0, y: 8 }}
                  animate={{ opacity: 1, y: 0 }}
                >
                  <div style={{ fontWeight: 600, fontSize: 15 }}>{answer.headline}</div>
                  <div className="muted" style={{ fontSize: 13, lineHeight: 1.5 }}>{answer.summary}</div>

                  {answer.items.length > 0 && (
                    <div className="ask-evidence-list">
                      {answer.items.map((item) => (
                        <Link
                          key={`${item.label}-${item.linkTo}`}
                          to={item.linkTo}
                          onClick={onClose}
                          className="ask-evidence-item"
                          style={{ textDecoration: 'none', color: 'inherit' }}
                        >
                          <div>
                            <div style={{ fontWeight: 600 }}>{item.label}</div>
                            <div className="muted" style={{ fontSize: 12 }}>{item.detail}</div>
                          </div>
                          <ArrowRight size={14} style={{ color: 'var(--info)', flexShrink: 0 }} aria-hidden="true" />
                        </Link>
                      ))}
                    </div>
                  )}
                </motion.div>
              )}
            </div>
          </motion.div>
        </motion.div>
      )}
    </AnimatePresence>
  )
}
