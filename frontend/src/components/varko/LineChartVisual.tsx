import { motion } from 'framer-motion'

export function LineChartVisual() {
  const orbitPath = 'M 16 84 L 56 78 L 96 86 L 136 80 L 176 83 L 216 79 L 256 82'
  const tradPath = 'M 16 24 L 56 36 L 96 18 L 136 40 L 176 28 L 216 22 L 256 32'

  return (
    <div
      className="varko-visual-box"
      role="img"
      aria-label="MTTR trend: ORBIT consistently below 30 seconds vs Traditional above 400 seconds"
      style={{ padding: '18px', flexDirection: 'column', gap: 8, alignItems: 'stretch', justifyContent: 'space-between' }}
    >
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'baseline' }}>
        <span style={{ fontSize: 12, fontWeight: 700, color: 'var(--text)', fontFamily: 'var(--mono)', letterSpacing: '0.04em' }}>
          MTTR TREND
        </span>
        <span style={{ fontSize: 20, fontWeight: 700, color: 'var(--ok)', fontFamily: 'var(--mono)' }}>
          28.08s
          <span style={{ fontSize: 11, color: 'var(--text-muted)', fontWeight: 500, marginLeft: 5 }}>avg</span>
        </span>
      </div>

      <svg viewBox="0 0 272 110" width="100%" style={{ flex: 1, minHeight: 115 }} focusable="false">
        {[0, 1, 2, 3].map((i) => (
          <line
            key={i}
            x1="16"
            y1={18 + i * 24}
            x2="256"
            y2={18 + i * 24}
            stroke="var(--border-strong)"
            strokeWidth="0.6"
            strokeDasharray="3 3"
          />
        ))}

        <motion.path
          d={tradPath}
          fill="none"
          stroke="#64748b"
          strokeWidth="2"
          strokeLinecap="round"
          strokeDasharray="5 4"
          initial={{ pathLength: 0, opacity: 0 }}
          animate={{ pathLength: 1, opacity: 0.55 }}
          transition={{ duration: 1.2, delay: 0.25, ease: 'easeOut' }}
        />

        <motion.path
          d={`${orbitPath} L 256 102 L 16 102 Z`}
          fill="url(#orbitLineGlow)"
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          transition={{ duration: 0.8, delay: 0.5 }}
        />

        <motion.path
          d={orbitPath}
          fill="none"
          stroke="var(--ok)"
          strokeWidth="2.8"
          strokeLinecap="round"
          initial={{ pathLength: 0 }}
          animate={{ pathLength: 1 }}
          transition={{ duration: 1, delay: 0.12, ease: [0.22, 1, 0.36, 1] }}
        />

        {/* Animated live endpoint pulse */}
        <motion.circle
          cx="256"
          cy="82"
          r="4.5"
          fill="var(--ok)"
          initial={{ scale: 0 }}
          animate={{ scale: [1, 1.4, 1] }}
          transition={{ duration: 2, repeat: Infinity, ease: 'easeInOut', delay: 1 }}
        />

        <defs>
          <linearGradient id="orbitLineGlow" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor="var(--ok)" stopOpacity="0.24" />
            <stop offset="100%" stopColor="var(--ok)" stopOpacity="0" />
          </linearGradient>
        </defs>
      </svg>

      <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 11, color: 'var(--text-muted)', fontFamily: 'var(--mono)' }}>
        <span style={{ color: 'var(--text)', fontWeight: 600 }}>14.4× faster</span>
        <span style={{ display: 'flex', gap: 12, alignItems: 'center' }}>
          <span style={{ display: 'flex', alignItems: 'center', gap: 5 }}>
            <span style={{ width: 12, height: 3, background: 'var(--ok)', display: 'inline-block', borderRadius: 2 }} />
            ORBIT
          </span>
          <span style={{ display: 'flex', alignItems: 'center', gap: 5 }}>
            <span style={{ width: 12, height: 2, background: '#64748b', display: 'inline-block', borderRadius: 2, opacity: 0.7 }} />
            Trad (403.96s)
          </span>
        </span>
      </div>
    </div>
  )
}
