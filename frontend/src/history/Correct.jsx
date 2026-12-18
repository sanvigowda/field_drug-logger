// Correct a test: change the details, check before → after, then save. The
// backend adds a new signed entry; the original stays as it was.

import { useEffect, useState } from 'react'
import { useLocation, useNavigate, useParams } from 'react-router'

import { api } from '../api.js'
import BackLink from '../components/BackLink.jsx'
import { useAuth } from '../hooks.js'
import { Field } from '../newtest/FormSteps.jsx'
import { MANUAL_RESULTS, SAMPLE_MATRICES } from '../newtest/logic.js'
import { buildCorrection, changesBetween, checkCorrection, correctionForm } from './logic.js'
import { Changes } from './Timeline.jsx'

function saveError(e) {
  if (e.status === 409) {
    return 'This test was corrected or analysed in the meantime, so nothing was saved. Go back to the test and look at the newest version first.'
  }
  if (e.offline) {
    return 'The connection was lost, so we can\'t tell if this was saved. Check the test before trying again.'
  }
  return e.message
}

export default function Correct() {
  const { id } = useParams()
  const { hasRole } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const [entry, setEntry] = useState(null)
  const [form, setForm] = useState(null)
  const [tried, setTried] = useState(false)
  const [checking, setChecking] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState(null)

  useEffect(() => {
    let cancelled = false
    api(`/api/records/${id}/history`)
      .then((h) => {
        if (cancelled) return
        const newest = h.entries[h.entries.length - 1]
        setEntry(newest)
        setForm(correctionForm(newest))
      })
      .catch((e) => !cancelled && setError(e.message))
    return () => {
      cancelled = true
    }
  }, [id])

  const back = <BackLink to={`/records/${id}`} label="Test" state={location.state} />
  if (!form) {
    return (
      <main className="page stack">
        {back}
        {error ? <p className="error" role="alert">{error}</p> : <p className="muted">Loading…</p>}
      </main>
    )
  }

  const errors = tried ? checkCorrection(entry, form) : {}
  const set = (field) => (e) => setForm({ ...form, [field]: e.target.value })
  const changes = changesBetween(entry, form)

  function review(e) {
    e.preventDefault()
    setTried(true)
    if (Object.keys(checkCorrection(entry, form)).length) return
    setError(null)
    setChecking(true)
    window.scrollTo(0, 0)
  }

  async function save() {
    setBusy(true)
    setError(null)
    try {
      await api(`/api/records/${entry.recordId}/corrections`, { json: buildCorrection(entry, form) })
      navigate(`/records/${id}`, { replace: true, state: { from: location.state?.from, justCorrected: true } })
    } catch (e) {
      setError(saveError(e))
      setBusy(false)
    }
  }

  if (checking) {
    return (
      <main className="page stack">
        {back}
        <h1>Check the correction</h1>
        <div className="card">
          <Changes changes={changes} />
          <p>Reason: {form.reason.trim()}</p>
        </div>
        {changes.some((c) => c.field.startsWith('result')) && (
          <p className="notice">The result will be marked as entered by hand.</p>
        )}
        <p className="muted">
          This is saved as a new signed record and can&apos;t be deleted. The original stays visible.
        </p>
        {error && <p className="error" role="alert">{error}</p>}
        <div className="actions">
          <button type="button" className="button" onClick={() => setChecking(false)} disabled={busy}>Change</button>
          <button type="button" className="button button-primary" onClick={save} disabled={busy}>
            {busy ? 'Saving…' : 'Save correction'}
          </button>
        </div>
      </main>
    )
  }

  return (
    <main className="page">
      {back}
      <h1>Correct this test</h1>
      <form className="stack" onSubmit={review} noValidate>
        <div className="card stack">
          <Field label="Case reference" error={errors.caseRef}>
            <input value={form.caseRef} onChange={set('caseRef')} autoCapitalize="characters" />
          </Field>
          <Field label="Sample ID" error={errors.sampleId}>
            <input value={form.sampleId} onChange={set('sampleId')} autoCapitalize="characters" />
          </Field>
          <Field label="Sample type" error={errors.sampleMatrix}>
            <input value={form.sampleMatrix} onChange={set('sampleMatrix')} list="matrices" />
          </Field>
          <datalist id="matrices">{SAMPLE_MATRICES.map((m) => <option key={m} value={m} />)}</datalist>
          <Field label="Kit batch" error={errors.kitBatchNo}>
            <input value={form.kitBatchNo} onChange={set('kitBatchNo')} autoCapitalize="characters" />
          </Field>
          <Field label="Kit expiry date" error={errors.kitExpiryDate}>
            <input type="date" value={form.kitExpiryDate} onChange={set('kitExpiryDate')} />
          </Field>
        </div>
        {hasRole('SUPERVISOR', 'ADMIN') ? (
          <div className="card stack">
            <Field label="Result">
              <select value={form.result} onChange={set('result')}>
                {entry.result === 'PENDING' && <option value="PENDING">PENDING (no change)</option>}
                {MANUAL_RESULTS.map((r) => <option key={r} value={r}>{r}</option>)}
              </select>
            </Field>
            <Field label="Result details (optional)" error={errors.resultClass}>
              <input value={form.resultClass} onChange={set('resultClass')} />
            </Field>
          </div>
        ) : <p className="muted">Only a supervisor or admin can change the result.</p>}
        <div className="card">
          <Field label="Reason for the correction" error={errors.reason}>
            <textarea rows="3" value={form.reason} onChange={set('reason')} />
          </Field>
        </div>
        {errors.form && <p className="error" role="alert">{errors.form}</p>}
        <button type="submit" className="button button-primary">Check the correction</button>
      </form>
    </main>
  )
}
