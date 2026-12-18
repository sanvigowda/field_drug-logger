import { useState } from 'react'
import { Navigate, useLocation, useNavigate } from 'react-router'

import { useAuth } from '../hooks.js'
import { useOutbox } from '../outbox/hooks.js'

export default function Login() {
  const { user, login } = useAuth()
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
    <main className="page page-narrow">
      <h1 className="login-title">Field Drug Logger</h1>
      <p className="muted">Presumptive drug tests: photo, colour card, signed record.</p>
      <form className="card stack" onSubmit={onSubmit}>
        <label className="field">
          <span>Username</span>
          <input
            name="username" autoComplete="username" autoCapitalize="none" spellCheck="false"
            value={username} onChange={(e) => setUsername(e.target.value)} required autoFocus
          />
        </label>
        <label className="field">
          <span>Password</span>
          <input
            name="password" type="password" autoComplete="current-password"
            value={password} onChange={(e) => setPassword(e.target.value)} required
          />
        </label>
        {error && <p className="error" role="alert">{error}</p>}
        <button type="submit" className="button button-primary" disabled={busy}>
          {busy ? 'Logging in…' : 'Log in'}
        </button>
      </form>
      {waitingFor.length > 0 && (
        <p className="notice login-notice">
          This phone has tests that aren&apos;t uploaded yet. They go up when the person who did them logs in: {waitingFor.join(', ')}.
        </p>
      )}
    </main>
  )
}
