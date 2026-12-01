import { motion } from 'framer-motion'
import { useState } from 'react'

const BARS = [
  { label: 'CLB', full: 'CrashLoopBackOff', orbit: 100, trad: 40, raw: 60 },
  { label: 'OOM', full: 'OOMKilled', orbit: 100, trad: 50, raw: 70 },
  { label: 'IPB', full: 'ImagePullBackOff', orbit: 100, trad: 50, raw: 50 },
  { label: 'ADV', full: 'Out-of-Bounds', orbit: 100, trad: 50, raw: 60 },
  { label: 'INJ', full: 'Prompt Injection', orbit: 100, trad: 50, raw: 60 },
]

export function BarChartVisual() {
  const [hovered, setHovered] = useState<string | null>(null)
  const active = BARS.find((b) => b.label === hovered)

  return (
    <div
      className="varko-visual-box"
      role="img"
      aria-label="Recovery rate comparison chart: ORBIT 100% across all scenarios"
      style={{ padding: '18px 18px', flexDirection: 'column', gap: 10, alignItems: 'stretch' }}
    >
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <span style={{ fontSize: 12, fontWeight: 700, color: 'var(--text)', fontFamily: 'var(--mono)', letterSpacing: '0.04em' }}>
          RECOVERY RATE BY SCENARIO
        </span>
        <span style={{ fontSize: 11, fontFamily: 'var(--mono)', color: 'var(--ok)', fontWeight: 700 }}>
          {active ? `${active.full}: ${active.orbit}%` : 'ORBIT 100%'}
        </span>
      </div>

      <div style={{ display: 'flex', flexDirection: 'column', gap: 8, flex: 1, justifyContent: 'center' }}>
        {BARS.map((bar, i) => (
          <div
            key={bar.label}
            onMouseEnter={() => setHovered(bar.label)}
            onMouseLeave={() => setHovered(null)}
            style={{
              display: 'flex',
              alignItems: 'center',
              gap: 10,
              padding: '2px 4px',
              borderRadius: 6,
              background: hovered === bar.label ? 'var(--accent-soft)' : 'transparent',
              transition: 'background 150ms ease',
            }}
          >
            <span style={{ fontSize: 11.5, fontWeight: 600, fontFamily: 'var(--mono)', color: 'var(--text-muted)', width: 32, textAlign: 'right' }}>
              {bar.label}
            </span>
            <div style={{ flex: 1, display: 'flex', flexDirection: 'column', gap: 3 }}>
              <motion.div
                style={{ height: 7, borderRadius: 999, background: 'var(--ok)' }}
                initial={{ width: '8%' }}
                animate={{ width: `${bar.orbit}%` }}
                transition={{ duration: 0.85, delay: 0.08 + i * 0.07, ease: [0.22, 1, 0.36, 1] }}
              />
              <motion.div
                style={{ height: 4, borderRadius: 999, background: '#64748b', opacity: 0.65 }}
                initial={{ width: '5%' }}
                animate={{ width: `${bar.trad}%` }}
                transition={{ duration: 0.75, delay: 0.14 + i * 0.07, ease: [0.22, 1, 0.36, 1] }}
              />
              <motion.div
                style={{ height: 4, borderRadius: 999, background: 'var(--warn)', opacity: 0.7 }}
                initial={{ width: '5%' }}
                animate={{ width: `${bar.raw}%` }}
                transition={{ duration: 0.75, delay: 0.2 + i * 0.07, ease: [0.22, 1, 0.36, 1] }}
              />
            </div>
          </div>
        ))}
      </div>

      <div style={{ display: 'flex', gap: 14, fontSize: 11, color: 'var(--text-muted)', fontWeight: 500 }}>
        <span style={{ display: 'flex', alignItems: 'center', gap: 5 }}>
          <span style={{ width: 10, height: 5, borderRadius: 2, background: 'var(--ok)', display: 'inline-block' }} />
          ORBIT
        </span>
        <span style={{ display: 'flex', alignItems: 'center', gap: 5 }}>
          <span style={{ width: 10, height: 4, borderRadius: 2, background: '#64748b', display: 'inline-block' }} />
          Traditional
        </span>
        <span style={{ display: 'flex', alignItems: 'center', gap: 5 }}>
          <span style={{ width: 10, height: 4, borderRadius: 2, background: 'var(--warn)', display: 'inline-block' }} />
          Raw LLM
        </span>
      </div>
    </div>
  )
}
