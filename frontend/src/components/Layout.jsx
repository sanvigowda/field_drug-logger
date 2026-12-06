import { Link, Outlet } from 'react-router'

import { useAuth, useOnline, useTick } from '../hooks.js'
import { formatTime, ROLE_LABELS } from '../format.js'
import { msLeft } from '../session.js'

const WARN_BEFORE_MS = 30 * 60 * 1000

/** The frame around every screen after login. */
export default function Layout() {
  const { session, user, logout } = useAuth()
  const online = useOnline()
  useTick(60 * 1000)
  const endingSoon = session && msLeft(session) < WARN_BEFORE_MS

  return (
    <div className="app">
      <header className="topbar">
        <Link to="/" className="brand">Field Drug Logger</Link>
        <span className={online ? 'pill pill-ok' : 'pill pill-warn'}>
          {online ? 'Online' : 'Offline'}
        </span>
      </header>
      {user && (
        <div className="userbar">
          <span>
            <strong>{user.fullName}</strong>{' '}
            <span className="muted">· {ROLE_LABELS[user.role] ?? user.role}</span>
          </span>
          <button type="button" className="link-button" onClick={logout}>Log out</button>
        </div>
      )}
      {endingSoon && (
        <div className="banner banner-warn" role="status">
          Your login ends at {formatTime(session.expiresAt)}. Upload any saved
          tests and log in again before then.
        </div>
      )}
      <Outlet />
    </div>
  )
}
