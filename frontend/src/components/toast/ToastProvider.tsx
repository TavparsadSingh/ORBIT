import { AnimatePresence, motion } from 'framer-motion'
import { AlertCircle, AlertTriangle, CheckCircle2, Info, X } from 'lucide-react'
import { useCallback, useMemo, useRef, useState, type ReactNode } from 'react'
import { ToastContext, type ToastApi, type ToastInput, type ToastTone } from './context'

interface ToastItem {
  id: string
  tone: ToastTone
  title: string
  message?: string
  durationMs: number
}

const DEFAULT_DURATION = 5200

function ToneIcon({ tone }: { tone: ToastTone }) {
  switch (tone) {
    case 'success':
      return <CheckCircle2 size={18} className="toast-icon" aria-hidden="true" />
    case 'error':
      return <AlertCircle size={18} className="toast-icon" aria-hidden="true" />
    case 'warning':
      return <AlertTriangle size={18} className="toast-icon" aria-hidden="true" />
    case 'info':
      return <Info size={18} className="toast-icon" aria-hidden="true" />
  }
}

function normalizeInput(input: ToastInput | string): ToastInput {
  return typeof input === 'string' ? { title: input } : input
}

export function ToastProvider({ children }: { children: ReactNode }) {
  const [toasts, setToasts] = useState<ToastItem[]>([])
  const timersRef = useRef<Map<string, ReturnType<typeof setTimeout>>>(new Map())

  const dismiss = useCallback((id: string) => {
    const existingTimer = timersRef.current.get(id)
    if (existingTimer) {
      clearTimeout(existingTimer)
      timersRef.current.delete(id)
    }
    setToasts((prev) => prev.filter((item) => item.id !== id))
  }, [])

  const push = useCallback(
    (tone: ToastTone, raw: ToastInput | string) => {
      const input = normalizeInput(raw)
      const id = input.id ?? `${tone}:${input.title}:${input.message ?? ''}`
      const durationMs = input.durationMs ?? DEFAULT_DURATION

      const existingTimer = timersRef.current.get(id)
      if (existingTimer) {
        clearTimeout(existingTimer)
      }

      setToasts((prev) => {
        const filtered = prev.filter((item) => item.id !== id)
        return [...filtered.slice(-3), { id, tone, title: input.title, message: input.message, durationMs }]
      })

      if (durationMs > 0) {
        const timer = setTimeout(() => {
          dismiss(id)
        }, durationMs)
        timersRef.current.set(id, timer)
      }
    },
    [dismiss],
  )

  const api = useMemo<ToastApi>(
    () => ({
      success: (input) => push('success', input),
      error: (input) => push('error', input),
      warning: (input) => push('warning', input),
      info: (input) => push('info', input),
      dismiss,
    }),
    [dismiss, push],
  )

  return (
    <ToastContext.Provider value={api}>
      {children}
      <div className="toast-stack" role="region" aria-label="Notifications" aria-live="polite">
        <AnimatePresence initial={false}>
          {toasts.map((item) => (
            <motion.div
              key={item.id}
              layout
              initial={{ opacity: 0, y: 18, scale: 0.96 }}
              animate={{ opacity: 1, y: 0, scale: 1 }}
              exit={{ opacity: 0, x: 24, scale: 0.95 }}
              transition={{ type: 'spring', stiffness: 380, damping: 28 }}
              className={`toast toast-${item.tone}`}
              role="status"
            >
              <ToneIcon tone={item.tone} />
              <div className="toast-content">
                <div className="toast-title">{item.title}</div>
                {item.message && <div className="toast-message">{item.message}</div>}
              </div>
              <button
                type="button"
                className="toast-close"
                aria-label={`Dismiss notification: ${item.title}`}
                onClick={() => dismiss(item.id)}
              >
                <X size={14} aria-hidden="true" />
              </button>
              {item.durationMs > 0 && (
                <span
                  className="toast-progress"
                  style={{ animationDuration: `${item.durationMs}ms` }}
                  aria-hidden="true"
                />
              )}
            </motion.div>
          ))}
        </AnimatePresence>
      </div>
    </ToastContext.Provider>
  )
}
