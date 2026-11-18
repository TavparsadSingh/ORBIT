import { useState } from 'react'
import type { ReactNode } from 'react'
import { AuthContext } from './context'
import type { AuthValue } from './context'
import { api } from '../services/api'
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

  const login: AuthValue['login'] = async (username, password) => {
    const response = await api.login({ username, password })
    if (!response.session.authenticated || !response.user) {
      throw new ApiCallError('FORBIDDEN', 'Authentication was not established.')
    }
    setUser(response.user)
  }

  const logout: AuthValue['logout'] = () => {
    setUser(null)
    clearSessionUser()
  }

  const value: AuthValue = { user, login, logout }
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}
