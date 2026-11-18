import { NavLink, Outlet, useNavigate } from 'react-router-dom'
import { useAuth } from '../auth/useAuth'
import { env } from '../config/env'
import { Button } from './Button'

export function AppShell() {
  const { user, logout } = useAuth()
  const navigate = useNavigate()

  const handleLogout = () => {
    logout()
    navigate('/login', { replace: true })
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
        </nav>
        <div className="topbar-right">
          {env.useMock && (
            <span className="pill pill-mock" title="The UI is running against the in-browser mock API (documented contract)">
              mock api
            </span>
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
        <Outlet />
      </main>
      <footer className="footer">
        ORBIT Phase 1 — evidence-grounded diagnosis → human approval → controlled recovery → verification.
      </footer>
    </div>
  )
}
