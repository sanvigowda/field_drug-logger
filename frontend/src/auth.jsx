// Who is logged in, shared with every screen.

import { useCallback, useEffect, useMemo, useState } from 'react'
import { Navigate, useLocation } from 'react-router'

import { api, LOGGED_OUT_EVENT } from './api.js'
import { AuthContext, useAuth } from './hooks.js'
import { clearSession, loadSession, msLeft, saveSession } from './session.js'

export function AuthProvider({ children }) {
  const [session, setSession] = useState(() => loadSession())

  // Logged out by hand: the next person on this phone starts at home, not on
  // the screen this one left. After an expired login you return to your screen.
  const [leftByHand, setLeftByHand] = useState(false)

  const logout = useCallback(({ byHand = false } = {}) => {
    clearSession()
    setLeftByHand(byHand)
    setSession(null)
  }, [])

  const login = useCallback(async (username, password) => {
    const res = await api('/api/auth/login', { json: { username, password }, auth: false })
    const s = { token: res.token, expiresAt: res.expiresAt, user: res.user }
    saveSession(s)
    setSession(s)
    setLeftByHand(false)
    return s.user
  }, [])

  // The server said the token is no longer valid (expired, user disabled).
  useEffect(() => {
    const onLoggedOut = () => setSession(null)
    window.addEventListener(LOGGED_OUT_EVENT, onLoggedOut)
    return () => window.removeEventListener(LOGGED_OUT_EVENT, onLoggedOut)
  }, [])

  // Log out the moment the 8-hour login ends.
  useEffect(() => {
    if (!session) return undefined
    const t = setTimeout(() => logout(), Math.min(msLeft(session), 2 ** 31 - 1))
    return () => clearTimeout(t)
  }, [session, logout])

  // On start-up, refresh name and role from the server. With no connection
  // the saved copy is used (offline mode); a 401 logs out via the event.
  const token = session?.token
  useEffect(() => {
    if (!token) return
    api('/api/auth/me')
      .then((user) => {
        const current = loadSession()
        if (current && current.token === token) {
          const updated = { ...current, user }
          saveSession(updated)
          setSession(updated)
        }
      })
      .catch(() => {})
  }, [token])

  const value = useMemo(() => ({
    session,
    user: session?.user ?? null,
    login,
    logout,
    leftByHand,
    hasRole: (...roles) => Boolean(session && roles.includes(session.user.role)),
  }), [session, login, logout, leftByHand])

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

/** Shows children only to a logged-in user with one of the roles. */
export function RequireAuth({ roles, children }) {
  const { user, leftByHand } = useAuth()
  const location = useLocation()
  if (!user) {
    const from = leftByHand ? '/' : location.pathname + location.search
    return <Navigate to="/login" replace state={{ from }} />
  }
  if (roles && !roles.includes(user.role)) {
    return (
      <main className="page">
        <h1>Not allowed</h1>
        <p className="muted">This screen is for {roles.join(' / ').toLowerCase()}s only.</p>
      </main>
    )
  }
  return children
}
