import { Activity, Database, FileText, Terminal } from 'lucide-react'

export function OrbitalRingVisual() {
  return (
    <div className="varko-visual-box" aria-hidden="true">
      <svg
        viewBox="0 0 240 160"
        width="100%"
        height="100%"
        focusable="false"
        style={{ maxWidth: 240 }}
      >
        <circle
          cx="120"
          cy="80"
          r="66"
          fill="none"
          stroke="var(--border-strong)"
          strokeWidth="1"
          strokeDasharray="4 4"
          className="varko-spin-slow"
        />
        <circle
          cx="120"
          cy="80"
          r="42"
          fill="none"
          stroke="var(--border-glow)"
          strokeWidth="1.2"
          strokeDasharray="6 4"
          className="varko-spin-reverse"
        />
        <circle cx="120" cy="80" r="22" fill="var(--accent-soft)" stroke="var(--brand-bright)" strokeWidth="1.5" />
      </svg>

      <div
        style={{
          position: 'absolute',
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
          color: 'var(--brand-bright)',
        }}
      >
        <Activity size={18} />
      </div>

      {/* Orbital nodes */}
      <div
        style={{
          position: 'absolute',
          top: 14,
          left: '50%',
          transform: 'translateX(-50%)',
          padding: 6,
          borderRadius: '999px',
          background: 'var(--surface)',
          border: '1px solid var(--border-strong)',
          color: 'var(--brand-bright)',
          display: 'flex',
        }}
      >
        <Terminal size={12} />
      </div>
      <div
        style={{
          position: 'absolute',
          bottom: 14,
          left: '50%',
          transform: 'translateX(-50%)',
          padding: 6,
          borderRadius: '999px',
          background: 'var(--surface)',
          border: '1px solid var(--border-strong)',
          color: 'var(--info)',
          display: 'flex',
        }}
      >
        <Database size={12} />
      </div>
      <div
        style={{
          position: 'absolute',
          left: 34,
          top: '50%',
          transform: 'translateY(-50%)',
          padding: 6,
          borderRadius: '999px',
          background: 'var(--surface)',
          border: '1px solid var(--border-strong)',
          color: 'var(--brand-bright)',
          display: 'flex',
        }}
      >
        <FileText size={12} />
      </div>
    </div>
  )
}
