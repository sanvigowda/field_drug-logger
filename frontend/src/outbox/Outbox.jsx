// Tests still on this phone: waiting for a connection, or refused by the server.

import { useState } from 'react'
import { Link, useLocation, useNavigate } from 'react-router'

import BackLink from '../components/BackLink.jsx'
import { formatDateTime } from '../format.js'
import { useAuth, useOnline } from '../hooks.js'
import { useOutbox } from './hooks.js'
import { deleteRefused, recentlySent, reopenRefused, sendWaiting } from './outbox.js'

export default function Outbox() {
  const { user } = useAuth()
  const online = useOnline()
  const navigate = useNavigate()
  const location = useLocation()
  const mine = useOutbox().filter((i) => i.userId === user.id)
  const sent = recentlySent.filter((s) => s.userId === user.id)
  const waiting = mine.filter((i) => i.state === 'waiting')
  const refused = mine.filter((i) => i.state === 'refused')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState(null)

  async function sendNow() {
    setBusy(true)
    await sendWaiting(user.id, { now: true })
    setBusy(false)
  }

  async function open(item) {
    try {
      const problem = await reopenRefused(item)
      if (problem) setError(problem)
      else navigate('/tests/new')
    } catch {
      setError('Couldn\'t open the test. Try again.')
    }
  }

  async function remove(item) {
    if (!window.confirm(`Delete the test for ${item.draft.caseRef}? It was never saved on the server, so it will be gone for good.`)) return
    await deleteRefused(item).catch(() => setError('Couldn\'t delete the test. Try again.'))
  }

  const about = (item) => (
    <>
      <strong>{item.draft.caseRef}</strong>
      <span className="choice-text">{item.draft.profile.name}</span>
      <span className="choice-meta">{item.draft.sampleId} · {formatDateTime(item.draft.captureTimestamp)}</span>
    </>
  )

  return (
    <main className="page stack">
      <BackLink />
      <h1>Saved on this phone</h1>
      {location.state?.justSaved && waiting.length > 0 && (
        <p className="success" role="status">
          Test saved on this phone. It uploads by itself when there is a connection.
        </p>
      )}
      {error && <p className="error" role="alert">{error}</p>}

      {refused.length > 0 && (
        <section className="stack">
          <h2>Needs your attention</h2>
          {refused.map((i) => (
            <div key={i.id} className="card outbox-item">
              {about(i)}
              <p className="error">The server didn&apos;t accept this test: {i.lastError}</p>
              <div className="actions">
                <button type="button" className="button danger" onClick={() => remove(i)}>Delete</button>
                <button type="button" className="button button-primary" onClick={() => open(i)}>Open and fix</button>
              </div>
            </div>
          ))}
        </section>
      )}

      {waiting.length > 0 && (
        <section className="stack">
          <h2>Waiting to upload</h2>
          {waiting.map((i) => (
            <div key={i.id} className="card outbox-item">
              {about(i)}
              {i.lastError && <small className="muted">Last try: {i.lastError}</small>}
            </div>
          ))}
          <button type="button" className="button button-primary" onClick={sendNow} disabled={busy || !online}>
            {busy ? 'Uploading…' : online ? 'Upload now' : 'Offline: uploads when the signal is back'}
          </button>
          <p className="muted">Keep the app installed and don&apos;t clear the browser&apos;s data until these are uploaded.</p>
        </section>
      )}

      {mine.length === 0 && <p className="muted">Nothing is waiting. Every test is on the server.</p>}

      {sent.length > 0 && (
        <section className="stack">
          <h2>Uploaded just now</h2>
          <ul className="test-list">
            {sent.map((s) => (
              <li key={s.recordId}>
                <Link to={`/records/${s.recordId}`} className="choice">
                  <strong>{s.caseRef}</strong>
                  <span className="choice-text">See the result</span>
                </Link>
              </li>
            ))}
          </ul>
        </section>
      )}
    </main>
  )
}
