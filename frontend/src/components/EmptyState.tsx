import type { ReactNode } from 'react'

interface EmptyStateProps {
  title: string
  message?: string
  action?: ReactNode
}

export function EmptyState({ title, message, action }: EmptyStateProps) {
  return (
    <div className="state state-empty">
      <span className="state-title">{title}</span>
      {message && <span className="state-message">{message}</span>}
      {action && <div className="state-action">{action}</div>}
    </div>
  )
}
