import { motion } from 'framer-motion'
import { ArrowRight } from 'lucide-react'
import { useState } from 'react'
import type { FormEvent } from 'react'
import { Link, Navigate, useLocation, useNavigate } from 'react-router-dom'
import { useAuth } from '../auth/useAuth'
import { Button } from '../components/Button'
import { NoticeBar } from '../components/NoticeBar'
import { useToast } from '../components/toast/useToast'
import { env } from '../config/env'
import { SpotlightCard } from '../components/ui/SpotlightCard'

export default function LoginPage() {
  const { user, login } = useAuth()
  const toast = useToast()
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
      toast.success({ id: 'login-ok', title: 'Signed in', message: `Welcome back, ${username}.` })
      navigate(from, { replace: true })
    } catch (reason) {
      const msg = reason instanceof Error ? reason.message : 'Login failed.'
      setError(msg)
      toast.error({ id: 'login-fail', title: 'Authentication Failed', message: msg })
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="login-page">
      <div className="varko-aura" aria-hidden="true" />
      <motion.div
        initial={{ opacity: 0, y: 14, scale: 0.98 }}
        animate={{ opacity: 1, y: 0, scale: 1 }}
        transition={{ duration: 0.3, ease: 'easeOut' }}
        style={{ width: '100%', maxWidth: 380, position: 'relative', zIndex: 1 }}
      >
        <SpotlightCard className="login-card">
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
        <div style={{ marginTop: 16, paddingTop: 14, borderTop: '1px solid var(--border)', textAlign: 'center' }}>
          <Link to="/about" className="link" style={{ fontSize: 13, display: 'inline-flex', alignItems: 'center', gap: 6 }}>
            <span>Why ORBIT? See how it differs from other tools</span>
            <ArrowRight size={13} aria-hidden="true" />
          </Link>
        </div>
        </SpotlightCard>
      </motion.div>
    </div>
  )
}
