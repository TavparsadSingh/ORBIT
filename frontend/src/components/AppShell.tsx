import { Bot } from 'lucide-react'
import { useEffect, useState } from 'react'
import { NavLink, Outlet, useNavigate } from 'react-router-dom'
import { useAuth } from '../auth/useAuth'
import { env } from '../config/env'
import { resetDemoState } from '../services/mock/mockApi'
import { useTheme } from '../theme/useTheme'
import { AskOrbitDrawer } from './AskOrbitDrawer'
import { RotateCredentialsModal } from './auth/RotateCredentialsModal'
import { Button } from './Button'
import { NoticeBar } from './NoticeBar'
import { useToast } from './toast/useToast'

export function AppShell() {
  const { user, logout } = useAuth()
  const { theme, toggleTheme } = useTheme()
  const toast = useToast()
  const navigate = useNavigate()
  const [resetNotice, setResetNotice] = useState<string | null>(null)
  const [askOpen, setAskOpen] = useState(false)

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      const target = event.target as HTMLElement | null
      const tag = target?.tagName?.toLowerCase()
      if (tag === 'input' || tag === 'textarea' || tag === 'select' || target?.isContentEditable) {
        return
      }
      if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'k') {
        event.preventDefault()
        setAskOpen((prev) => !prev)
      }
    }
    window.addEventListener('keydown', onKeyDown)
    return () => window.removeEventListener('keydown', onKeyDown)
  }, [])

  const handleLogout = () => {
    logout()
    navigate('/login', { replace: true })
  }

  const handleResetDemo = () => {
    resetDemoState()
    const msg = 'Demo state reset: clean seed state (INC-001..INC-004) restored.'
    setResetNotice(msg)
    toast.info({ id: 'demo-reset', title: 'Demo State Reset', message: msg })
    if (typeof window !== 'undefined') {
      window.dispatchEvent(new CustomEvent('orbit:demo-reset'))
    }
  }

  return (
    <div className="shell">
      <header className="topbar">
        <div className="brand">
          <span className="brand-dot" aria-hidden="true" />
          <span className="brand-name">ORBIT</span>
          <span className="brand-sub">Agentic DevOps</span>
        </div>
        <nav className="mainnav" aria-label="Main navigation">
          <NavLink to="/dashboard" className={({ isActive }) => (isActive ? 'navlink navlink-active' : 'navlink')}>
            Dashboard
          </NavLink>
          <NavLink to="/services" className={({ isActive }) => (isActive ? 'navlink navlink-active' : 'navlink')}>
            Services
          </NavLink>
          <NavLink to="/incidents" className={({ isActive }) => (isActive ? 'navlink navlink-active' : 'navlink')}>
            Incidents
          </NavLink>
          <NavLink to="/evaluation" className={({ isActive }) => (isActive ? 'navlink navlink-active' : 'navlink')}>
            Evaluation Lab
          </NavLink>
          <NavLink to="/about" className={({ isActive }) => (isActive ? 'navlink navlink-active' : 'navlink')}>
            About
          </NavLink>
        </nav>
        <div className="topbar-right">
          <button
            type="button"
            className="btn btn-ai"
            onClick={() => setAskOpen(true)}
            title="Ask ORBIT AI about cluster crashes, health, or pending approvals (Ctrl+K)"
          >
            <Bot size={15} aria-hidden="true" />
            <span>Ask ORBIT</span>
            <span className="kbd">⌘K</span>
          </button>
          <button
            type="button"
            className="theme-toggle"
            onClick={toggleTheme}
            aria-label={theme === 'dark' ? 'Switch to light mode' : 'Switch to dark mode'}
            title={theme === 'dark' ? 'Switch to light mode' : 'Switch to dark mode'}
          >
            <span aria-hidden="true">{theme === 'dark' ? '☀' : '☾'}</span>
            <span className="theme-toggle-label">{theme === 'dark' ? 'Light' : 'Dark'}</span>
          </button>
          {!env.useMock && (
            <span
              className="pill"
              style={{ background: '#064e3b', color: '#6ee7b7', border: '1px solid #059669', fontSize: '0.75rem', fontWeight: 600, display: 'inline-flex', alignItems: 'center', gap: '0.35rem' }}
              title="Session secured with BCrypt password hashing and HMAC-SHA256 signed HttpOnly JWT"
            >
              🔒 BCrypt + JWT Session
            </span>
          )}
          {env.useMock && (
            <>
              <span className="pill pill-mock" title="The UI is running against the in-browser mock API (documented contract)">
                mock api
              </span>
              <Button
                variant="ghost"
                title="Clear sessionStorage and reset mock incidents to initial seed (INC-001..INC-004)"
                onClick={handleResetDemo}
              >
                Reset Demo
              </Button>
            </>
          )}
          <span className="user-chip" title="Signed-in operator">
            <span className="user-name">{user?.username}</span>
            <span className="user-role">{user?.role}</span>
          </span>
          <Button variant="ghost" onClick={handleLogout}>
            Log out
          </Button>
        </div>
      </header>
      <main className="main">
        <RotateCredentialsModal />
        {resetNotice && (
          <div style={{ marginBottom: 16 }}>
            <NoticeBar tone="info" text={resetNotice} onClose={() => setResetNotice(null)} />
          </div>
        )}
        <Outlet />
      </main>
      <AskOrbitDrawer open={askOpen} onClose={() => setAskOpen(false)} />
      <footer className="footer">
        ORBIT Phase 1 — evidence-grounded diagnosis → human approval → controlled recovery → verification.
      </footer>
    </div>
  )
}
