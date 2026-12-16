import { createContext, useContext } from 'react'
import type { UserView } from './api/types'

export interface Session {
  token: string
  expiresAt: string
  user: UserView
}

export interface AuthContextValue {
  session: Session | null
  login: (email: string, password: string) => Promise<void>
  register: (name: string, email: string, password: string) => Promise<void>
  logout: () => void
}

export const AuthContext = createContext<AuthContextValue | null>(null)

export function useAuth(): AuthContextValue {
  const value = useContext(AuthContext)
  if (!value) throw new Error('useAuth must be used inside <AuthProvider>')
  return value
}
