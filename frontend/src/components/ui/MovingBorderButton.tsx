import { type ReactNode } from 'react'
import { Link } from 'react-router-dom'

interface MovingBorderButtonProps {
  children: ReactNode
  to?: string
  onClick?: () => void
  className?: string
}

/**
 * Aceternity-inspired rotating conic-gradient border CTA.
 * Focus-visible ring lives on the unclipped outer link/button so keyboard focus is never clipped.
 */
export function MovingBorderButton({ children, to, onClick, className = '' }: MovingBorderButtonProps) {
  if (to) {
    return (
      <Link to={to} className={`moving-border-wrap ${className}`.trim()}>
        <span className="moving-border-spin" aria-hidden="true" />
        <span className="moving-border-inner">{children}</span>
      </Link>
    )
  }

  return (
    <button type="button" onClick={onClick} className={`moving-border-wrap ${className}`.trim()}>
      <span className="moving-border-spin" aria-hidden="true" />
      <span className="moving-border-inner">{children}</span>
    </button>
  )
}
