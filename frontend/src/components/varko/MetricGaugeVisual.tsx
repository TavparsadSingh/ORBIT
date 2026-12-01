import { motion } from 'framer-motion'

export function MetricGaugeVisual() {
  return (
    <div
      className="varko-visual-box"
      role="img"
      aria-label="ORBIT evaluation gauge showing 100% RCA accuracy and 100% unsafe actions blocked"
    >
      <svg viewBox="0 0 220 135" width="100%" height="100%" focusable="false" style={{ maxWidth: 220 }}>
        {/* Background Arc */}
        <path
          d="M 30 105 A 80 80 0 0 1 190 105"
          fill="none"
          stroke="var(--neutral-bg)"
          strokeWidth="14"
          strokeLinecap="round"
        />
        {/* Active Lavender-to-Emerald Arc */}
        <motion.path
          d="M 30 105 A 80 80 0 0 1 190 105"
          fill="none"
          stroke="url(#varkoGaugeGrad)"
          strokeWidth="14"
          strokeLinecap="round"
          initial={{ pathLength: 0.15 }}
          animate={{ pathLength: 1 }}
          transition={{ duration: 1.1, ease: 'easeOut' }}
        />
        <defs>
          <linearGradient id="varkoGaugeGrad" x1="0%" y1="0%" x2="100%" y2="0%">
            <stop offset="0%" stopColor="var(--brand-bright)" />
            <stop offset="100%" stopColor="var(--ok)" />
          </linearGradient>
        </defs>

        {/* Needle */}
        <motion.g
          style={{ transformOrigin: '110px 105px' }}
          initial={{ rotate: -82 }}
          animate={{ rotate: 76 }}
          transition={{ type: 'spring', stiffness: 90, damping: 14, delay: 0.15 }}
        >
          <polygon points="107,105 113,105 110,42" fill="var(--brand-bright)" />
          <circle cx="110" cy="105" r="7" fill="var(--surface)" stroke="var(--brand-bright)" strokeWidth="2.5" />
        </motion.g>

        <text
          x="110"
          y="128"
          textAnchor="middle"
          fill="var(--text-muted)"
          fontSize="11"
          fontFamily="var(--mono)"
        >
          100% VERIFIED · 28.08s MTTR
        </text>
      </svg>
    </div>
  )
}
