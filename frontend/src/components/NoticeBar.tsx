export type NoticeTone = 'success' | 'danger' | 'info' | 'warn'

interface NoticeBarProps {
  tone: NoticeTone
  text: string
  onClose?: () => void
}

/** In-application feedback after workflow operations (UI §21). */
export function NoticeBar({ tone, text, onClose }: NoticeBarProps) {
  return (
    <div className={`notice notice-${tone}`} role={tone === 'danger' ? 'alert' : 'status'}>
      <span className="notice-text">{text}</span>
      {onClose && (
        <button type="button" className="notice-close" onClick={onClose} aria-label="Dismiss notification">
          ×
        </button>
      )}
    </div>
  )
}
