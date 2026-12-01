import { useState } from 'react'
import { Outlet, useLocation, useNavigate } from 'react-router-dom'
import { useAuth } from '../auth/useAuth'
import { env } from '../config/env'
import { Button } from './Button'
import GooeyNav, { type GooeyNavItem } from './GooeyNav'
import { NoticeBar } from './NoticeBar'
import { resetDemoState } from '../services/mock/mockApi'
import { RotateCredentialsModal } from './auth/RotateCredentialsModal'
import { useTheme } from '../theme/useTheme'

const NAV_ITEMS: GooeyNavItem[] = [
  { label: 'Dashboard', href: '/dashboard' },
  { label: 'Services', href: '/services' },
  { label: 'Incidents', href: '/incidents' },
  { label: 'Evaluation Lab', href: '/evaluation' },
]

function resolveNavIndex(pathname: string): number {
  const idx = NAV_ITEMS.findIndex((item) => item.href && (pathname === item.href || pathname.startsWith(`${item.href}/`)))
  return idx >= 0 ? idx : 0
}

export function AppShell() {
  const { user, logout } = useAuth()
  const { theme, toggleTheme } = useTheme()
  const location = useLocation()
  const navigate = useNavigate()
  const [resetNotice, setResetNotice] = useState<string | null>(null)
  const activeNavIndex = resolveNavIndex(location.pathname)

  const handleLogout = () => {
    logout()
    navigate('/login', { replace: true })
  }

  const handleResetDemo = () => {
    resetDemoState()
    setResetNotice('Demo state reset: clean seed state (INC-001..INC-004) restored.')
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
        <div className="mainnav">
          <GooeyNav
            items={NAV_ITEMS}
            activeIndex={activeNavIndex}
            theme={theme}
            size="sm"
            frame={true}
            particleCount={15}
            spread={56}
            animationTime={600}
            timeVariance={300}
            gooeyness={0.5}
            wobble={0.5}
            hoverEffect={true}
            aria-label="Main navigation"
            onChange={(_index, item) => {
              if (item.href) navigate(item.href)
            }}
          />
        </div>
        <div className="topbar-right">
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
      <footer className="footer">
        ORBIT Phase 1 — evidence-grounded diagnosis → human approval → controlled recovery → verification.
      </footer>
    </div>
  )
}
