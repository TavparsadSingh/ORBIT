import { createContext } from 'react'
import type { User } from '../services/api/types'

/**
 * In-memory authentication state (UI: auth state is not persisted; a reload
 * returns to the login screen — mock/session semantics only).
 */
export interface AuthValue {
  user: User | null
  mustChangeCredentials: boolean
  login: (username: string, password: string) => Promise<void>
  changeCredentials: (newUsername: string, newPassword: string) => Promise<void>
  logout: () => void
}

export const AuthContext = createContext<AuthValue | null>(null)
