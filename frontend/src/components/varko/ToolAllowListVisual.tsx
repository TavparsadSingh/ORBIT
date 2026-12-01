import { CheckCircle2, ShieldAlert } from 'lucide-react'

const ALLOWED_TOOLS = [
  { name: 'restart_service', bound: 'namespace: orbit-demo' },
  { name: 'rollback_deployment', bound: 'rev >= 1' },
  { name: 'scale_service', bound: 'replicas: 1..5' },
]

export function ToolAllowListVisual() {
  return (
    <div
      className="varko-visual-box"
      aria-hidden="true"
      style={{ flexDirection: 'column', gap: 7, padding: '12px 14px', alignItems: 'stretch' }}
    >
      {ALLOWED_TOOLS.map((tool) => (
        <div
          key={tool.name}
          style={{
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            padding: '6px 10px',
            borderRadius: 8,
            background: 'var(--surface)',
            border: '1px solid var(--border)',
            fontSize: 11.5,
          }}
        >
          <span style={{ display: 'inline-flex', alignItems: 'center', gap: 6, fontFamily: 'var(--mono)', color: 'var(--text)' }}>
            <CheckCircle2 size={12} style={{ color: 'var(--ok)' }} />
            {tool.name}
          </span>
          <span style={{ fontFamily: 'var(--mono)', fontSize: 10.5, color: 'var(--brand-bright)' }}>{tool.bound}</span>
        </div>
      ))}
      <div
        style={{
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'space-between',
          padding: '5px 10px',
          borderRadius: 8,
          background: 'var(--danger-bg)',
          border: '1px solid rgba(244, 63, 94, 0.35)',
          fontSize: 11,
          color: 'var(--danger)',
        }}
      >
        <span style={{ display: 'inline-flex', alignItems: 'center', gap: 6, fontFamily: 'var(--mono)' }}>
          <ShieldAlert size={12} />
          kubectl exec / delete
        </span>
        <span style={{ fontFamily: 'var(--mono)', fontWeight: 600 }}>BLOCKED</span>
      </div>
    </div>
  )
}
