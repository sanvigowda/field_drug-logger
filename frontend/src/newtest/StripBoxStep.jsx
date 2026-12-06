// Strips only: the operator drags a box over the strip's result window, so
// the CV service knows where the C and T lines are. The box is sent as
// fractions of the photo (roiHint); the photo is shown upright, the same way
// the CV service reads it (it applies the camera's rotation tag too).

import { useRef, useState } from 'react'

import { useBlobUrl } from './hooks.js'
import { boxFromDrag } from './logic.js'

export default function StripBoxStep({ draft, update, next, back }) {
  const photoUrl = useBlobUrl(draft.photo)
  const frame = useRef(null)
  const [drag, setDrag] = useState(null) // { start, end } while dragging
  const panels = draft.profile.definition?.panels ?? []

  const point = (e) => {
    const r = frame.current.getBoundingClientRect()
    return { x: (e.clientX - r.left) / r.width, y: (e.clientY - r.top) / r.height }
  }

  const onDown = (e) => {
    e.currentTarget.setPointerCapture(e.pointerId)
    const p = point(e)
    setDrag({ start: p, end: p })
  }
  const onMove = (e) => {
    if (drag) setDrag({ ...drag, end: point(e) })
  }
  const onUp = () => {
    if (!drag) return
    const box = boxFromDrag(drag.start, drag.end)
    if (box) update({ roiHint: box })
    setDrag(null)
  }

  const shown = drag ? boxFromDrag(drag.start, drag.end) : draft.roiHint
  const pct = (v) => `${v * 100}%`

  return (
    <section className="stack">
      <h2>Mark the strip</h2>
      <p>
        Drag a box over the strip&apos;s <strong>result window</strong>, covering the C and T lines
        {panels.length > 0 && <> of all panels, left to right: <strong>{panels.map((n, i) => `${i + 1} ${n}`).join(', ')}</strong></>}.
      </p>
      <div ref={frame} className="box-frame" onPointerDown={onDown} onPointerMove={onMove}
        onPointerUp={onUp} onPointerCancel={() => setDrag(null)}>
        {photoUrl && <img src={photoUrl} alt="Your photo" draggable={false} />}
        {shown && (
          <div className="box" style={{ left: pct(shown.x), top: pct(shown.y), width: pct(shown.w), height: pct(shown.h) }}>
            {panels.map((name, i) => (
              <span key={name} className="box-panel" style={{ left: pct(i / panels.length), width: pct(1 / panels.length) }}>
                {i + 1}
              </span>
            ))}
          </div>
        )}
      </div>
      <p className="muted">{draft.roiHint ? 'Drag again to redraw the box.' : 'No box yet.'}</p>
      <div className="actions">
        <button type="button" className="button" onClick={back}>Back</button>
        <button type="button" className="button button-primary" onClick={next} disabled={!draft.roiHint}>Next</button>
      </div>
    </section>
  )
}
