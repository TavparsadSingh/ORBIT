import { motion } from 'framer-motion'
import { type ReactNode } from 'react'

/**
 * Transitions.dev / Astryx-inspired page entrance wrapper.
 * Animates only GPU-composited properties (opacity + transform) so sticky headers remain intact.
 */
export function PageTransition({ children, className = 'page stack' }: { children: ReactNode; className?: string }) {
  return (
    <motion.div
      className={className}
      initial={{ opacity: 0, y: 8 }}
      animate={{ opacity: 1, y: 0 }}
      transition={{ duration: 0.22, ease: [0.22, 1, 0.36, 1] }}
    >
      {children}
    </motion.div>
  )
}
