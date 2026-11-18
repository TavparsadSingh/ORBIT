import { Button } from './Button'

interface ErrorStateProps {
  error: Error
  onRetry?: () => void
}

/** Error state showing the actual domain/API message (UI §20). */
export function ErrorState({ error, onRetry }: ErrorStateProps) {
  return (
    <div className="state state-error" role="alert">
      <span className="state-title">Error</span>
      <span className="state-message">{error.message}</span>
      {onRetry && (
        <Button variant="secondary" onClick={onRetry}>
          Retry
        </Button>
      )}
    </div>
  )
}
