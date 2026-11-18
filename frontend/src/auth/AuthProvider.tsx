import { useState } from 'react'
import type { ReactNode } from 'react'
import { AuthContext } from './context'
import type { AuthValue } from './context'
import { api } from '../services/api'
import { ApiCallError } from '../services/api/types'
import type { User } from '../services/api/types'

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<User | null>(null)

  const login: AuthValue['login'] = async (username, password) => {
    const response = await api.login({ username, password })
    if (!response.session.authenticated || !response.user) {
      throw new ApiCallError('FORBIDDEN', 'Authentication was not established.')
    }
    setUser(response.user)
  }

  const logout: AuthValue['logout'] = () => {
    setUser(null)
  }

  const value: AuthValue = { user, login, logout }
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}
