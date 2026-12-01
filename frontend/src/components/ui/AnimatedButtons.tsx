import { ArrowRight } from 'lucide-react'
import { type ReactNode } from 'react'
import { Link } from 'react-router-dom'

interface AnimatedButtonProps {
  children: ReactNode
  href?: string
  to?: string
  onClick?: () => void
  className?: string
}

/**
 * ObsidianUI / Transitions.dev-inspired Discover pill button:
 * Expanding lavender indicator dot + smooth arrow swap on hover.
 */
export function DiscoverButton({ children, href, to, onClick, className = '' }: AnimatedButtonProps) {
  const inner = (
    <>
      <span className="discover-dot" aria-hidden="true" />
      <span className="discover-label">{children}</span>
      <span className="discover-arrow" aria-hidden="true">
        <ArrowRight size={15} />
      </span>
    </>
  )

  if (to) {
    return (
      <Link to={to} className={`discover-btn ${className}`.trim()}>
        {inner}
      </Link>
    )
  }

  if (href) {
    return (
      <a href={href} className={`discover-btn ${className}`.trim()}>
        {inner}
      </a>
    )
  }

  return (
    <button type="button" onClick={onClick} className={`discover-btn ${className}`.trim()}>
      {inner}
    </button>
  )
}

/**
 * Aceternity / MagicUI-inspired Shimmer CTA button with a sweeping light glint.
 */
export function ShimmerButton({ children, to, onClick, className = '' }: AnimatedButtonProps) {
  const content = (
    <>
      <span className="shimmer-sweep" aria-hidden="true" />
      <span className="shimmer-content">{children}</span>
    </>
  )

  if (to) {
    return (
      <Link to={to} className={`shimmer-btn ${className}`.trim()}>
        {content}
      </Link>
    )
  }

  return (
    <button type="button" onClick={onClick} className={`shimmer-btn ${className}`.trim()}>
      {content}
    </button>
  )
}
