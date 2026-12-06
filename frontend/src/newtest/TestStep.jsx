// The test itself: "Reagent added" starts the timer; the camera opens when
// the kit's read window opens (decision 43). Instruments have no timer: just
// a photo of the instrument's screen.

import { useEffect, useRef, useState } from 'react'

import { formatSeconds } from '../format.js'
import { useBlobUrl, useNow, useWakeLock } from './hooks.js'
import { checkPhotoFile, checkPhotoTime, hasTimer, sniffImageType, timerState } from './logic.js'

function CameraButton({ onPhoto, disabled, label, primary = true }) {
  const cls = `button ${primary ? 'button-primary' : ''} camera-button`
  if (disabled) {
    return <button type="button" className={cls} disabled>{label}</button>
  }
  return (
    <label className={cls}>
      {/* capture: open the phone's camera app, not the gallery (decision 41) */}
      <input type="file" accept="image/*" capture="environment" className="visually-hidden"
        onChange={(e) => {
          const file = e.target.files?.[0]
          e.target.value = '' // so the same file can be chosen again
          if (file) onPhoto(file)
        }} />
      {label}
    </label>
  )
}

const TIPS = (
  <ul className="tips">
    <li>The whole card in the frame, all 4 black corner markers visible.</li>
    <li>Phone held flat above the card, not at an angle.</li>
    <li>Even light: no flash, no shadow or glare across the card.</li>
  </ul>
)

export default function TestStep({ draft, update, next, back }) {
  const profile = draft.profile
  const timed = hasTimer(profile)
  const readWindow = profile.definition?.read_window_s ?? null
  const startMs = draft.tReagentAdded ? Date.parse(draft.tReagentAdded) : null
  const running = timed && startMs != null && !draft.photo
  const now = useNow(running)
  const atMs = draft.photo && draft.captureTimestamp ? Date.parse(draft.captureTimestamp) : now
  const state = timed ? timerState(readWindow, startMs, atMs) : null
  const photoUrl = useBlobUrl(draft.photo)
  const [photoError, setPhotoError] = useState(null)

  useWakeLock(running)

  // Buzz once when the read window opens.
  const lastPhase = useRef(state?.phase)
  useEffect(() => {
    if (running && lastPhase.current === 'wait' && state?.phase === 'read') navigator.vibrate?.(300)
    lastPhase.current = state?.phase
  }, [running, state?.phase])

  async function onPhoto(file) {
    setPhotoError(null)
    const head = new Uint8Array(await file.slice(0, 16).arrayBuffer())
    const type = sniffImageType(head)
    const fileProblem = checkPhotoFile({ size: file.size, sniffedType: type })
    if (fileProblem) {
      setPhotoError(fileProblem)
      return
    }
    const notBefore = timed ? startMs : Date.parse(draft.startedAt)
    const time = checkPhotoTime({ lastModified: file.lastModified, notBeforeMs: notBefore, nowMs: Date.now() })
    if (!time.ok) {
      setPhotoError(time.error)
      return
    }
    update({
      photo: file, photoType: type,
      captureTimestamp: new Date(time.captureMs).toISOString(),
      roiHint: null, // a new photo needs a new strip box
    })
  }

  function restart() {
    if (!window.confirm('Start the timer again? Use this only with a fresh kit: the time already passed is lost.')) return
    update({ tReagentAdded: null, photo: null, photoType: null, captureTimestamp: null, roiHint: null })
  }

  // ---- instrument: photo of its screen
  if (!timed) {
    return (
      <section className="stack">
        <h2>Photograph the instrument&apos;s screen</h2>
        <p className="muted">The photo is kept with the record as evidence of the result you enter next.</p>
        {photoUrl && <img src={photoUrl} alt="Your photo" className="photo" />}
        {photoError && <p className="error" role="alert">{photoError}</p>}
        <CameraButton onPhoto={onPhoto} label={draft.photo ? 'Retake photo' : 'Take photo'} primary={!draft.photo} />
        <div className="actions">
          <button type="button" className="button" onClick={back}>Back</button>
          <button type="button" className="button button-primary" onClick={next} disabled={!draft.photo}>Next</button>
        </div>
      </section>
    )
  }

  // ---- colour test / strip: timer first
  if (startMs == null) {
    return (
      <section className="stack">
        <h2>Run the test</h2>
        <ol className="card instructions">
          <li>Put the reference card on a flat surface in even light.</li>
          <li>Place the sample in the card&apos;s sample zone (the empty box on the right).</li>
          <li>Add the reagent, then <strong>press the button straight away</strong>.</li>
        </ol>
        {readWindow && (
          <p className="muted">
            This kit is read between {formatSeconds(readWindow.min)} and {formatSeconds(readWindow.max)} (min:s) after
            the reagent. The camera opens when that window opens.
          </p>
        )}
        <button type="button" className="button button-primary button-big"
          onClick={() => update({ tReagentAdded: new Date().toISOString() })}>
          Reagent added: start timer
        </button>
        <div className="actions">
          <button type="button" className="button" onClick={back}>Back</button>
        </div>
      </section>
    )
  }

  const inWindow = state.phase === 'read'
  return (
    <section className="stack">
      {!draft.photo && (
        <div className={`timer timer-${state.phase}`} role="timer" aria-live="polite">
          {state.phase === 'wait' && <>
            <span className="timer-label">Wait for the colour to develop</span>
            <span className="timer-digits">{formatSeconds(Math.ceil(state.secondsToOpen))}</span>
            <span className="timer-sub">until the photo can be taken</span>
          </>}
          {state.phase === 'read' && <>
            <span className="timer-label">Take the photo now</span>
            <span className="timer-digits">
              {state.secondsLeft == null ? formatSeconds(state.elapsed) : formatSeconds(Math.floor(state.secondsLeft))}
            </span>
            <span className="timer-sub">{state.secondsLeft == null ? 'since the reagent' : 'left in the read window'}</span>
          </>}
          {state.phase === 'late' && <>
            <span className="timer-label">Read window passed</span>
            <span className="timer-digits">+{formatSeconds(state.secondsOver)}</span>
            <span className="timer-sub">A photo now will be marked INCONCLUSIVE (timing). It is still kept as a record.</span>
          </>}
        </div>
      )}

      {draft.photo && (
        <>
          <img src={photoUrl ?? undefined} alt="Your photo" className="photo" />
          <p className={inWindow ? 'success' : 'error'}>
            Taken {formatSeconds(state.elapsed)} after the reagent:{' '}
            {inWindow ? 'inside the read window.' : 'outside the read window, so the result will be INCONCLUSIVE.'}
          </p>
        </>
      )}

      {photoError && <p className="error" role="alert">{photoError}</p>}

      {!draft.photo && (
        <CameraButton onPhoto={onPhoto} disabled={state.phase === 'wait'}
          label={state.phase === 'wait' ? `Camera opens in ${formatSeconds(Math.ceil(state.secondsToOpen))}` : 'Take photo'} />
      )}
      {!draft.photo && TIPS}

      {draft.photo && (
        <div className="actions">
          <CameraButton onPhoto={onPhoto} label="Retake" primary={false} />
          <button type="button" className="button button-primary" onClick={next}>Next</button>
        </div>
      )}
      <button type="button" className="link-button" onClick={restart}>Start the timer again (new kit)</button>
    </section>
  )
}
