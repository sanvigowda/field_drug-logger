import { useState } from 'react'
import { Navigate, useLocation, useNavigate } from 'react-router'

import Icon from '../components/Icon.jsx'
import { useAuth, useOnline } from '../hooks.js'
import { useOutbox } from '../outbox/hooks.js'

/** The background: hills at dusk, drawn here so it needs no image file. */
function Scene() {
  return (
    <svg className="scene" viewBox="0 0 400 800" preserveAspectRatio="xMidYMax slice" aria-hidden="true">
      <defs>
        <linearGradient id="sky" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0" className="sky-top" />
          <stop offset="0.7" className="sky-low" />
        </linearGradient>
      </defs>
      <rect width="400" height="800" fill="url(#sky)" />
      <circle cx="338" cy="62" r="24" className="moon" />
      <path className="hill-1" d="M0 430 70 340l52 58 78-118 66 92 48-52 86 110v370H0z" />
      <path className="hill-2" d="M0 520l58-62 70 74 92-108 74 88 46-40 60 62v266H0z" />
      <path className="hill-3" d="M0 620c60-44 112-52 170-18 68 40 142 22 230-34v232H0z" />
      <path className="hill-4" d="M0 716c88-40 170-30 238-6 60 20 110 14 162-14v104H0z" />
    </svg>
  )
}

export default function Login() {
  const { user, login } = useAuth()
  const online = useOnline()
  const navigate = useNavigate()
  const location = useLocation()
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)

  const waitingFor = [...new Set(useOutbox().map((i) => i.userName))]

  const goTo = location.state?.from ?? '/'
  if (user) return <Navigate to={goTo} replace />

  async function onSubmit(e) {
    e.preventDefault()
    setError(null)
    setBusy(true)
    try {
      await login(username.trim(), password)
      navigate(goTo, { replace: true })
    } catch (err) {
      setError(err.offline
        ? 'No connection. Logging in needs the network; once logged in, tests work offline.'
        : err.message)
      setPassword('')
    } finally {
      setBusy(false)
    }
  }

  return (
    <main className="login">
      <Scene />
      <div className="login-inner">
        <h1 className="login-title">Field Drug Logger</h1>
        <p className="login-lead">Photo, colour card, signed record.</p>
        <form className="glass stack" onSubmit={onSubmit}>
          {!online && <p className="notice">Offline: logging in needs a connection.</p>}
          <label className="field">
            <span>Username</span>
            <span className="pill-input">
              <Icon name="user" />
              <input
                name="username" autoComplete="username" autoCapitalize="none" spellCheck="false"
                value={username} onChange={(e) => setUsername(e.target.value)} required
              />
            </span>
          </label>
          <label className="field">
            <span>Password</span>
            <span className="pill-input">
              <Icon name="lock" />
              <input
                name="password" type="password" autoComplete="current-password"
                value={password} onChange={(e) => setPassword(e.target.value)} required
              />
            </span>
          </label>
          {error && <p className="error" role="alert">{error}</p>}
          <button type="submit" className="login-button" disabled={busy}>
            {busy ? 'Logging in…' : 'Log in'} <Icon name="arrow" />
          </button>
        </form>
        {waitingFor.length > 0 && (
          <p className="notice">
            This phone has tests that aren&apos;t uploaded yet. They go up when the person who did them logs in: {waitingFor.join(', ')}.
          </p>
        )}
      </div>
    </main>
  )
}
