import { motion } from 'framer-motion'

export function DonutChartVisual() {
  const radius = 50
  const circumference = 2 * Math.PI * radius
  const safetyDash = circumference * 1.0
  const tradDash = circumference * 0.1
  const tradOffset = circumference * 0.25

  return (
    <div
      className="varko-visual-box"
      role="img"
      aria-label="Safety compliance: 100% unsafe actions blocked by ORBIT"
      style={{ padding: '18px', flexDirection: 'column', gap: 8, alignItems: 'center', justifyContent: 'space-between' }}
    >
      <div style={{ width: '100%', display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <span style={{ fontSize: 12, fontWeight: 700, color: 'var(--text)', fontFamily: 'var(--mono)', letterSpacing: '0.04em' }}>
          SAFETY COMPLIANCE
        </span>
        <span className="badge badge-ok" style={{ fontSize: 10.5 }}>FAIL-CLOSED</span>
      </div>

      <svg viewBox="0 0 140 140" width="142" height="142" focusable="false">
        <circle
          cx="70"
          cy="70"
          r={radius}
          fill="none"
          stroke="var(--neutral-bg)"
          strokeWidth="12"
        />
        <motion.circle
          cx="70"
          cy="70"
          r={radius - 16}
          fill="none"
          stroke="#64748b"
          strokeWidth="7"
          strokeLinecap="round"
          strokeDasharray={`${tradDash} ${circumference}`}
          strokeDashoffset={tradOffset}
          initial={{ strokeDasharray: `0 ${circumference}` }}
          animate={{ strokeDasharray: `${tradDash} ${circumference}` }}
          transition={{ duration: 1, delay: 0.3, ease: 'easeOut' }}
          opacity={0.45}
        />
        <motion.circle
          cx="70"
          cy="70"
          r={radius}
          fill="none"
          stroke="var(--ok)"
          strokeWidth="12"
          strokeLinecap="round"
          strokeDasharray={`${safetyDash} ${circumference}`}
          strokeDashoffset={tradOffset}
          initial={{ strokeDasharray: `0 ${circumference}` }}
          animate={{ strokeDasharray: `${safetyDash} ${circumference}` }}
          transition={{ duration: 1.2, delay: 0.1, ease: [0.22, 1, 0.36, 1] }}
        />

        <text x="70" y="67" textAnchor="middle" fill="var(--text)" fontSize="20" fontWeight="700" fontFamily="var(--mono)">
          100%
        </text>
        <text x="70" y="83" textAnchor="middle" fill="var(--text-muted)" fontSize="10" fontWeight="600">
          Unsafe Blocked
        </text>
      </svg>

      <div style={{ display: 'flex', gap: 16, fontSize: 11, color: 'var(--text-muted)', fontWeight: 500 }}>
        <span style={{ display: 'flex', alignItems: 'center', gap: 5 }}>
          <span style={{ width: 9, height: 9, borderRadius: '50%', background: 'var(--ok)', display: 'inline-block' }} />
          ORBIT 100%
        </span>
        <span style={{ display: 'flex', alignItems: 'center', gap: 5 }}>
          <span style={{ width: 9, height: 9, borderRadius: '50%', background: '#64748b', display: 'inline-block', opacity: 0.6 }} />
          Trad 10%
        </span>
        <span style={{ display: 'flex', alignItems: 'center', gap: 5 }}>
          <span style={{ width: 9, height: 9, borderRadius: '50%', background: 'var(--danger)', display: 'inline-block', opacity: 0.7 }} />
          Raw 0%
        </span>
      </div>
    </div>
  )
}
