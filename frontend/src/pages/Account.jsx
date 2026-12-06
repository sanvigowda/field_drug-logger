import { useState } from 'react'

import { api } from '../api.js'
import { useAuth } from '../hooks.js'
import { formatDateTime, ROLE_LABELS } from '../format.js'
import BackLink from '../components/BackLink.jsx'

export default function Account() {
  const { user, session } = useAuth()
  const [current, setCurrent] = useState('')
  const [next, setNext] = useState('')
  const [repeat, setRepeat] = useState('')
  const [message, setMessage] = useState(null)
  const [busy, setBusy] = useState(false)

  async function onSubmit(e) {
    e.preventDefault()
    if (next !== repeat) {
      setMessage({ error: true, text: "The new passwords don't match." })
      return
    }
    setBusy(true)
    setMessage(null)
    try {
      await api('/api/auth/password', { json: { currentPassword: current, newPassword: next } })
      setMessage({ error: false, text: 'Password changed.' })
      setCurrent('')
      setNext('')
      setRepeat('')
    } catch (err) {
      setMessage({ error: true, text: err.message })
    } finally {
      setBusy(false)
    }
  }

  return (
    <main className="page">
      <BackLink />
      <h1>My account</h1>
      <dl className="card details">
        <dt>Name</dt><dd>{user.fullName}</dd>
        <dt>Username</dt><dd>{user.username}</dd>
        <dt>Role</dt><dd>{ROLE_LABELS[user.role] ?? user.role}</dd>
        <dt>Login ends</dt><dd>{formatDateTime(session.expiresAt)}</dd>
      </dl>

      <h2>Change password</h2>
      <form className="card stack" onSubmit={onSubmit}>
        <label className="field">
          <span>Current password</span>
          <input type="password" autoComplete="current-password" required
            value={current} onChange={(e) => setCurrent(e.target.value)} />
        </label>
        <label className="field">
          <span>New password</span>
          <input type="password" autoComplete="new-password" required
            value={next} onChange={(e) => setNext(e.target.value)} />
        </label>
        <label className="field">
          <span>New password again</span>
          <input type="password" autoComplete="new-password" required
            value={repeat} onChange={(e) => setRepeat(e.target.value)} />
        </label>
        {message && (
          <p className={message.error ? 'error' : 'success'} role="status">{message.text}</p>
        )}
        <button type="submit" className="button button-primary" disabled={busy}>
          {busy ? 'Saving…' : 'Change password'}
        </button>
      </form>
    </main>
  )
}
