import { Link, Outlet, useLocation } from 'react-router'

import { useAuth, useOnline, useTick } from '../hooks.js'
import { formatTime, ROLE_LABELS } from '../format.js'
import { useOutbox, useOutboxSender } from '../outbox/hooks.js'
import { msLeft } from '../session.js'

const WARN_BEFORE_MS = 30 * 60 * 1000
const tests = (n) => (n === 1 ? '1 test' : `${n} tests`)

/** The frame around every screen. */
export default function Layout() {
  const { session, user, logout } = useAuth()
  const online = useOnline()
  const { pathname } = useLocation()
  useTick(60 * 1000)
  useOutboxSender(user?.id)
  const mine = useOutbox().filter((i) => i.userId === user?.id)
  const waiting = mine.filter((i) => i.state === 'waiting').length
  const refused = mine.length - waiting
  const endingSoon = session && msLeft(session) < WARN_BEFORE_MS

  function onLogout() {
    const question = `${tests(mine.length)} on this phone not uploaded yet. They stay here and upload after you log in again${
      online ? '' : ', but logging in needs a connection'}. Log out?`
    if (mine.length === 0 || window.confirm(question)) logout({ byHand: true })
  }

  if (pathname === '/login') return <Outlet /> // it has its own full-screen look

  return (
    <div className="app">
      <header className="topbar">
        <Link to="/" className="brand">Field Drug Logger</Link>
        <span className={online ? 'pill pill-ok' : 'pill pill-warn'}>
          {online ? 'Online' : 'Offline'}
        </span>
      </header>
      <div className="app-head">
        {user && (
          <div className="userbar">
            <span>
              <strong>{user.fullName}</strong>{' '}
              <span>· {ROLE_LABELS[user.role] ?? user.role}</span>
            </span>
            <button type="button" className="link-button" onClick={onLogout}>Log out</button>
          </div>
        )}
        {user && refused > 0 && (
          <Link to="/outbox" className="banner banner-bad">{tests(refused)} not accepted by the server: open to fix</Link>
        )}
        {user && waiting > 0 && (
          <Link to="/outbox" className="banner banner-warn">{tests(waiting)} saved on this phone, waiting to upload</Link>
        )}
        {endingSoon && (
          <div className="banner banner-warn" role="status">
            Your login ends at {formatTime(session.expiresAt)}. Log in again before
            then if you will be without signal.
          </div>
        )}
      </div>
      <Outlet />
    </div>
  )
}
