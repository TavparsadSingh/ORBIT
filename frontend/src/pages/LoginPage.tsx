import { useState } from 'react'
import type { FormEvent } from 'react'
import { Navigate, useLocation, useNavigate } from 'react-router-dom'
import { useAuth } from '../auth/useAuth'
import { Button } from '../components/Button'
import MagicBento, { type MagicBentoItem } from '../components/MagicBento'
import { NoticeBar } from '../components/NoticeBar'
import TechText from '../components/TechText'
import { env } from '../config/env'
import { useTheme } from '../theme/useTheme'

const LANDING_INSIGHTS: MagicBentoItem[] = [
  {
    id: 'landing-telemetry',
    label: 'Observability',
    title: 'Live Evidence',
    description: 'Prometheus metrics, pod logs & K8s events',
    visual: 'analytics',
  },
  {
    id: 'landing-slo',
    label: 'Reliability',
    title: 'Recovery Rate',
    description: 'Post-action verification on every mutation',
    visual: 'dashboard',
  },
  {
    id: 'landing-loop',
    label: 'Architecture',
    title: '5-Layer Closed Loop',
    description: 'Intent → Evidence → Reasoning → Control → Verification',
    visual: 'automation',
    colSpan: 2,
    rowSpan: 2,
  },
  {
    id: 'landing-safety',
    label: 'Governance',
    title: 'Fail-Closed Control',
    description: 'Allow-listed tools & human approval gate',
    visual: 'security',
  },
  {
    id: 'landing-stack',
    label: 'Ecosystem',
    title: 'K8s & AI Integration',
    description: 'Spring Boot control plane + LangGraph agent',
    visual: 'integration',
  },
]

export default function LoginPage() {
  const { user, login } = useAuth()
  const { theme } = useTheme()
  const navigate = useNavigate()
  const location = useLocation()
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  if (user) {
    return <Navigate to="/dashboard" replace />
  }

  const from = (location.state as { from?: { pathname: string } } | null)?.from?.pathname ?? '/dashboard'

  const handleSubmit = async (event: FormEvent) => {
    event.preventDefault()
    setBusy(true)
    setError(null)
    try {
      await login(username, password)
      navigate(from, { replace: true })
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Login failed.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="login-page">
      <div className="login-landing-shell">
        <div className="login-card">
          <div className="brand login-brand">
            <span className="brand-dot" aria-hidden="true" />
            <span className="brand-name">ORBIT</span>
            <span className="brand-sub">Agentic DevOps</span>
          </div>
          <p className="login-tagline">Evidence-grounded diagnosis → human approval → controlled recovery → verification.</p>
          <form className="login-form" onSubmit={handleSubmit}>
            {error && <NoticeBar tone="danger" text={error} />}
            <label className="field-label" htmlFor="username">
              Username
            </label>
            <input
              id="username"
              className="input"
              autoComplete="username"
              autoFocus
              value={username}
              onChange={(event) => setUsername(event.target.value)}
              required
            />
            <label className="field-label" htmlFor="password">
              Password
            </label>
            <input
              id="password"
              className="input"
              type="password"
              autoComplete="current-password"
              value={password}
              onChange={(event) => setPassword(event.target.value)}
              required
            />
            <Button type="submit" variant="primary" loading={busy}>
              Log in
            </Button>
          </form>
          {env.useMock && (
            <p className="login-hint">
              Mock API in use — demo credentials: <code>operator</code> / <code>orbit</code>
            </p>
          )}
        </div>
        <section className="login-insights" aria-label="ORBIT platform insights">
          <div style={{ width: '100%', height: '160px', position: 'relative', marginBottom: '12px' }}>
            <TechText
              text="ORBIT"
              fontWeight={600}
              fontSize={132}
              align="left"
              accentColor="#38bdf8"
              reveal="letter"
              dashLength={4}
              dashGap={2}
              specks={15}
              intro="none"
              introDuration={2}
              clickKick
              guides={false}
            />
          </div>
          <MagicBento
            items={LANDING_INSIGHTS}
            columns={4}
            rowHeight={168}
            gap={12}
            radius={20}
            theme={theme}
            glowColor="#38bdf8"
            enableBorderGlow={true}
            enableSpotlight={true}
            spotlightRadius={300}
            clickEffect={true}
          />
        </section>
      </div>
    </div>
  )
}
