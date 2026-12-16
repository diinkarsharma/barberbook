import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import { api, setUnauthorizedHandler } from './api/client'
import type { AuthResponse } from './api/types'
import { AuthContext, type AuthContextValue, type Session } from './authContext'

// The token lives in sessionStorage: it survives a page refresh and is gone when the tab closes.
// Trade-off: any script running on this page could read it (XSS). An httpOnly cookie would hide it from scripts,
// but then the browser sends it automatically and CSRF protection would be needed again (see the README).
const STORAGE_KEY = 'barberbook.session'

function loadSession(): Session | null {
  const raw = sessionStorage.getItem(STORAGE_KEY)
  if (!raw) return null
  const session = JSON.parse(raw) as Session
  return new Date(session.expiresAt) > new Date() ? session : null
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<Session | null>(loadSession)

  const save = useCallback((response: AuthResponse) => {
    const next = { token: response.accessToken, expiresAt: response.expiresAt, user: response.user }
    sessionStorage.setItem(STORAGE_KEY, JSON.stringify(next))
    setSession(next)
  }, [])

  const logout = useCallback(() => {
    sessionStorage.removeItem(STORAGE_KEY)
    setSession(null)
    window.location.hash = '#/login'
  }, [])

  useEffect(() => {
    setUnauthorizedHandler(logout)
    return () => setUnauthorizedHandler(null)
  }, [logout])

  const value = useMemo<AuthContextValue>(() => ({
    session,
    login: async (email, password) =>
      save(await api<AuthResponse>('/auth/login', { method: 'POST', body: { email, password } })),
    register: async (name, email, password) =>
      save(await api<AuthResponse>('/auth/register', { method: 'POST', body: { name, email, password } })),
    logout,
  }), [session, save, logout])

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}
