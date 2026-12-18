// Check everything, then send it (through the outbox, so a lost connection
// loses nothing). The server stamps its own time, takes the
// operator from the login, hashes the photo, analyses it and signs the record.

import { useState } from 'react'
import { useNavigate } from 'react-router'

import { dbDelete } from '../db.js'
import { formatDateTime, formatSeconds } from '../format.js'
import { useAuth } from '../hooks.js'
import { MODE_LABELS } from '../labels.js'
import { submitTest } from '../outbox/outbox.js'
import { Tags } from './FormSteps.jsx'
import { useBlobUrl } from './hooks.js'
import { missingForSubmit, timerState } from './logic.js'

const GPS_PROBLEMS = {
  denied: 'Location permission refused',
  unavailable: 'No GPS fix',
  unsupported: 'This phone has no location service',
}

export default function ReviewStep({ draft, back, goTo, storageKey, sending, setSending }) {
  const { user } = useAuth()
  const navigate = useNavigate()
  const photoUrl = useBlobUrl(draft.photo)
  const [error, setError] = useState(null)
  const p = draft.profile
  const missing = missingForSubmit(draft)
  const timing = draft.tReagentAdded
    ? timerState(p.definition?.read_window_s, Date.parse(draft.tReagentAdded), Date.parse(draft.captureTimestamp))
    : null

  async function submit() {
    setSending(true)
    setError(null)
    const r = await submitTest(draft, user)
    if (r.error) {
      setError(r.error)
      setSending(false)
      return
    }
    await dbDelete('drafts', storageKey).catch(() => {})
    if (r.sent) navigate(`/records/${r.sent.recordId}`, { replace: true, state: { justSubmitted: true } })
    else navigate('/outbox', { replace: true, state: { justSaved: true } })
  }

  const row = (label, value, step) => (
    <>
      <dt>{label}</dt>
      <dd>
        {value}
        {step && !sending && <button type="button" className="link-button edit" onClick={() => goTo(step)}>Edit</button>}
      </dd>
    </>
  )

  return (
    <section className="stack">
      <h2>Check and submit</h2>
      {photoUrl && <img src={photoUrl} alt="Your photo" className="photo" />}
      <dl className="card details">
        {row('Kit', <>{p.name} <Tags profile={p} /><br /><small className="muted">{MODE_LABELS[p.mode]} · {p.profileId} v{p.version}</small></>, 'kit')}
        {row('Case', draft.caseRef, 'details')}
        {row('Sample', `${draft.sampleId} (${draft.sampleMatrix})`, 'details')}
        {row('Kit batch', `${draft.kitBatchNo}, expires ${draft.kitExpiryDate}`, 'details')}
        {timing && row('Timing', `photo ${formatSeconds(timing.elapsed)} after reagent${timing.phase === 'read' ? '' : ' (outside the read window)'}`)}
        {row('Photo taken', formatDateTime(draft.captureTimestamp), 'test')}
        {p.mode === 'STRIP' && row('Strip box', draft.roiHint ? 'marked' : 'missing', 'box')}
        {p.mode === 'INSTRUMENT' && row('Result', `${draft.manualResult ?? '—'}${draft.manualClass ? ` (${draft.manualClass})` : ''}`, 'manual')}
        {row('Location', draft.gps
          ? `${draft.gps.lat.toFixed(5)}, ${draft.gps.lng.toFixed(5)} (±${Math.round(draft.gps.accuracy)} m)`
          : <span className="warn-text">{GPS_PROBLEMS[draft.gpsProblem] ?? 'Finding location…'}: saved as &ldquo;no location&rdquo;</span>)}
      </dl>

      {missing.length > 0 && <p className="error">Still needed: {missing.join(', ')}.</p>}
      {error && <p className="error" role="alert">{error}</p>}
      <p className="muted">
        After you submit, the record is signed and can&apos;t be changed. Mistakes are fixed
        with a correction, which keeps the original.
      </p>
      {sending && (
        <p className="muted" role="status">
          The test is saved on this phone. If this takes long, you can leave this screen: it is sent anyway.
        </p>
      )}
      <div className="actions">
        <button type="button" className="button" onClick={back} disabled={sending}>Back</button>
        <button type="button" className="button button-primary" onClick={submit}
          disabled={sending || missing.length > 0}>
          {sending ? 'Sending…' : 'Submit'}
        </button>
      </div>
    </section>
  )
}
