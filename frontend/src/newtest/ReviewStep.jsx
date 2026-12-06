// Check everything, then send it. The server stamps its own time, takes the
// operator from the login, hashes the photo, analyses it and signs the record.

import { useState } from 'react'
import { useNavigate } from 'react-router'

import { api } from '../api.js'
import { dbDelete } from '../db.js'
import { formatDateTime, formatSeconds } from '../format.js'
import { MODE_LABELS } from '../labels.js'
import { Tags } from './FormSteps.jsx'
import { useBlobUrl } from './hooks.js'
import { buildTestData, missingForSubmit, timerState } from './logic.js'

const GPS_PROBLEMS = {
  denied: 'Location permission refused',
  unavailable: 'No GPS fix',
  unsupported: 'This phone has no location service',
}

function clientInfo() {
  return {
    app: 'fdl-web',
    userAgent: navigator.userAgent,
    language: navigator.language,
    timeZone: Intl.DateTimeFormat().resolvedOptions().timeZone,
    screen: `${window.screen.width}x${window.screen.height}`,
  }
}

export default function ReviewStep({ draft, back, goTo, storageKey }) {
  const navigate = useNavigate()
  const photoUrl = useBlobUrl(draft.photo)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState(null)
  const p = draft.profile
  const missing = missingForSubmit(draft)
  const timing = draft.tReagentAdded
    ? timerState(p.definition?.read_window_s, Date.parse(draft.tReagentAdded), Date.parse(draft.captureTimestamp))
    : null

  async function submit() {
    setBusy(true)
    setError(null)
    const form = new FormData()
    const ext = { 'image/png': 'png', 'image/webp': 'webp' }[draft.photoType] ?? 'jpg'
    form.append('photo', draft.photo, `photo.${ext}`)
    form.append('data', new Blob([JSON.stringify(buildTestData(draft, Date.now(), clientInfo()))],
      { type: 'application/json' }))
    try {
      const record = await api('/api/tests', { form })
      await dbDelete('drafts', storageKey).catch(() => {})
      navigate(`/records/${record.recordId}`, { replace: true, state: { justSubmitted: true } })
    } catch (e) {
      setError(e.offline
        ? 'No connection. The test is kept on this phone: press Submit again when you have signal.'
        : e.message)
      setBusy(false)
    }
  }

  const row = (label, value, step) => (
    <>
      <dt>{label}</dt>
      <dd>
        {value}
        {step && <button type="button" className="link-button edit" onClick={() => goTo(step)}>Edit</button>}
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
      <div className="actions">
        <button type="button" className="button" onClick={back} disabled={busy}>Back</button>
        <button type="button" className="button button-primary" onClick={submit}
          disabled={busy || missing.length > 0}>
          {busy ? 'Analysing…' : 'Submit'}
        </button>
      </div>
    </section>
  )
}
