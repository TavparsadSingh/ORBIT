import { type CSSProperties, type PointerEvent, type ReactNode, useCallback } from 'react'

interface SpotlightCardProps {
  children: ReactNode
  className?: string
  style?: CSSProperties
}

/**
 * Aceternity / ObsidianUI-inspired radial spotlight card.
 * Updates CSS variables directly on the DOM node so pointer movement triggers zero React re-renders.
 */
export function SpotlightCard({ children, className = '', style }: SpotlightCardProps) {
  const handlePointerMove = useCallback((event: PointerEvent<HTMLDivElement>) => {
    if (
      typeof window !== 'undefined' &&
      typeof window.matchMedia === 'function' &&
      window.matchMedia('(prefers-reduced-motion: reduce)').matches
    ) {
      return
    }
    const el = event.currentTarget
    const rect = el.getBoundingClientRect()
    if (rect.width === 0 || rect.height === 0) return

    const x = event.clientX - rect.left
    const y = event.clientY - rect.top
    el.style.setProperty('--spot-x', `${x}px`)
    el.style.setProperty('--spot-y', `${y}px`)
  }, [])

  return (
    <div
      className={`spotlight-card ${className}`.trim()}
      style={style}
      onPointerMove={handlePointerMove}
    >
      <div className="spotlight-overlay" aria-hidden="true" />
      <div className="spotlight-content">{children}</div>
    </div>
  )
}
