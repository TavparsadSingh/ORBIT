import { Bot, Cloud, Database, Lock, Server, Activity } from 'lucide-react'

const SPOKES = [
  { label: 'K8s', icon: Server },
  { label: 'AI', icon: Bot },
  { label: 'Prom', icon: Activity },
  { label: 'DB', icon: Database },
  { label: 'RBAC', icon: Lock },
]

export function ArchitectureHubVisual() {
  return (
    <div
      className="varko-visual-box"
      aria-hidden="true"
      style={{ flexDirection: 'column', gap: 14, padding: '14px 16px' }}
    >
      <div
        style={{
          display: 'inline-flex',
          alignItems: 'center',
          gap: 8,
          padding: '8px 18px',
          borderRadius: 999,
          background: 'var(--accent-soft)',
          border: '1px solid var(--border-glow)',
          color: 'var(--text)',
          fontSize: 12.5,
          fontWeight: 600,
        }}
      >
        <Cloud size={15} style={{ color: 'var(--brand-bright)' }} />
        <span>Spring Boot Control Plane</span>
      </div>

      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'center', gap: 10, flexWrap: 'wrap' }}>
        {SPOKES.map((spoke) => {
          const Icon = spoke.icon
          return (
            <div
              key={spoke.label}
              style={{
                display: 'flex',
                flexDirection: 'column',
                alignItems: 'center',
                gap: 4,
              }}
            >
              <div
                style={{
                  width: 36,
                  height: 36,
                  borderRadius: '999px',
                  background: 'var(--surface)',
                  border: '1px solid var(--border-strong)',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  color: 'var(--brand-bright)',
                }}
              >
                <Icon size={15} />
              </div>
              <span style={{ fontSize: 10.5, fontFamily: 'var(--mono)', color: 'var(--text-muted)' }}>
                {spoke.label}
              </span>
            </div>
          )
        })}
      </div>
    </div>
  )
}
