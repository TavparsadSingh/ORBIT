import { useState } from 'react'
import type { ReactNode } from 'react'
import { AuthContext } from './context'
import type { AuthValue } from './context'
import { api } from '../services/api'
import { env } from '../config/env'
import { ApiCallError } from '../services/api/types'
import type { User } from '../services/api/types'
import { clearSessionUser, USER_STORAGE_KEY } from '../services/mock/mockApi'

function getInitialUser(): User | null {
  try {
    if (typeof window !== 'undefined' && window.sessionStorage) {
      const stored = window.sessionStorage.getItem(USER_STORAGE_KEY)
      if (stored) return JSON.parse(stored) as User
    }
  } catch {
    // Storage access fallback
  }
  return null
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<User | null>(getInitialUser)
  const [mustChangeCredentials, setMustChangeCredentials] = useState<boolean>(false)
  const [lastPassword, setLastPassword] = useState<string>('')

  const login: AuthValue['login'] = async (username, password) => {
    const response = await api.login({ username, password })
    if (!response.session.authenticated || !response.user) {
      throw new ApiCallError('FORBIDDEN', 'Authentication was not established.')
    }
    setLastPassword(password)
    setUser(response.user)
    setMustChangeCredentials(Boolean(response.session.mustChangeCredentials))
  }

  const changeCredentials: AuthValue['changeCredentials'] = async (newUsername, newPassword) => {
    if (env.useMock) {
      if (user) setUser({ ...user, username: newUsername })
      setMustChangeCredentials(false)
      return
    }

    const res = await fetch(`${env.apiBaseUrl}/auth/change-credentials`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      credentials: 'include',
      body: JSON.stringify({ currentPassword: lastPassword, newUsername, newPassword }),
    })

    if (!res.ok) {
      const parsed = (await res.json().catch(() => ({}))) as { error?: { code?: string; message?: string } }
      throw new ApiCallError(parsed.error?.code || 'ERROR', parsed.error?.message || 'Failed to update credentials')
    }

    const data = (await res.json()) as { user: User }
    setUser(data.user)
    setMustChangeCredentials(false)
  }

  const logout: AuthValue['logout'] = () => {
    setUser(null)
    setMustChangeCredentials(false)
    clearSessionUser()
    if (!env.useMock) {
      fetch(`${env.apiBaseUrl}/auth/logout`, { method: 'POST', credentials: 'include' }).catch(() => {})
    }
  }

  const value: AuthValue = { user, mustChangeCredentials, login, changeCredentials, logout }
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}
