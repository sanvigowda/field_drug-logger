// The new-test screen: one step at a time. The unfinished test is saved on
// the phone after every change, so nothing is lost if the browser reloads
// (some phones close it while the camera app is open).

import { useCallback, useEffect, useState } from 'react'

import BackLink from '../components/BackLink.jsx'
import { dbDelete, dbGet, dbPut } from '../db.js'
import { useAuth } from '../hooks.js'
import { useGeolocation } from './hooks.js'
import { betterFix, STEP_TITLES, stepsFor } from './logic.js'
import { DetailsStep, KitStep, ManualStep } from './FormSteps.jsx'
import ReviewStep from './ReviewStep.jsx'
import StripBoxStep from './StripBoxStep.jsx'
import TestStep from './TestStep.jsx'

const newDraft = () => ({
  testId: crypto.randomUUID(), // lets the server recognise a repeat (outbox)
  step: 'kit',
  startedAt: new Date().toISOString(),
  profile: null,
  caseRef: '', sampleId: '', sampleMatrix: '', kitBatchNo: '', kitExpiryDate: '',
  tReagentAdded: null,
  photo: null, photoType: null, captureTimestamp: null,
  roiHint: null,
  manualResult: null, manualClass: '',
  gps: null, gpsProblem: null,
})

export default function NewTest() {
  const { user } = useAuth()
  const key = `draft-${user.id}`
  const [draft, setDraft] = useState(null)
  const [storageError, setStorageError] = useState(null)
  const [sending, setSending] = useState(false) // the outbox has it: stop saving the draft

  // Load an unfinished test, or start a new one.
  useEffect(() => {
    let cancelled = false
    const load = async () => {
      const saved = await dbGet('drafts', key)
      // Closed while it was being sent: the outbox has it now.
      if (!saved || (saved.testId && await dbGet('outbox', saved.testId))) return newDraft()
      return { ...saved, testId: saved.testId ?? crypto.randomUUID() }
    }
    load()
      .then((d) => !cancelled && setDraft(d))
      .catch(() => {
        if (cancelled) return
        setStorageError('This browser can\'t save the test on the phone (private mode?). Keep this screen open until you submit.')
        setDraft(newDraft())
      })
    return () => {
      cancelled = true
    }
  }, [key])

  // Save after every change.
  useEffect(() => {
    if (draft && !sending) dbPut('drafts', draft, key).catch(() => {})
  }, [draft, key, sending])

  const update = useCallback((patch) => {
    setDraft((d) => ({ ...d, ...(typeof patch === 'function' ? patch(d) : patch) }))
  }, [])

  useGeolocation(
    Boolean(draft) && !sending,
    (fix) => update((d) => ({ gps: betterFix(d.gps, fix), gpsProblem: null })),
    (problem) => update((d) => (d.gps ? {} : { gpsProblem: problem })),
  )

  if (!draft) {
    return <main className="page"><p className="muted">Loading…</p></main>
  }

  const steps = stepsFor(draft.profile?.mode)
  const index = Math.max(0, steps.indexOf(draft.step))
  const go = (step) => {
    update({ step })
    window.scrollTo(0, 0)
  }
  const next = () => go(steps[Math.min(index + 1, steps.length - 1)])
  const back = () => go(steps[Math.max(index - 1, 0)])

  const discard = async () => {
    if (!window.confirm('Discard this test? Everything entered, and the photo, will be deleted from this phone.')) return
    await dbDelete('drafts', key).catch(() => {})
    setDraft(newDraft())
  }

  const props = { draft, update, next, back }
  return (
    <main className="page">
      <div className="row-between">
        <BackLink />
        {(draft.profile || draft.caseRef) && !sending && (
          <button type="button" className="link-button danger" onClick={discard}>Discard test</button>
        )}
      </div>
      <h1>New test</h1>
      <ol className="steps" aria-label="Steps">
        {steps.map((s, i) => (
          <li key={s} className={i === index ? 'current' : i < index ? 'done' : ''}
            aria-current={i === index ? 'step' : undefined}>
            {STEP_TITLES[s]}
          </li>
        ))}
      </ol>
      {storageError && <p className="error" role="alert">{storageError}</p>}

      {draft.step === 'kit' && <KitStep {...props} />}
      {draft.step === 'details' && <DetailsStep {...props} />}
      {draft.step === 'test' && <TestStep {...props} />}
      {draft.step === 'box' && <StripBoxStep {...props} />}
      {draft.step === 'manual' && <ManualStep {...props} />}
      {draft.step === 'review' && <ReviewStep {...props} storageKey={key} goTo={go} sending={sending} setSending={setSending} />}
    </main>
  )
}
