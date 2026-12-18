// One test's result. Shows the newest entry of the test (after any late
// analysis or correction); a PENDING result is re-checked every 15 s.
// Below it: everything that happened to the test, and the way to correct it.

import { useEffect, useState } from 'react'
import { Link, useLocation, useParams } from 'react-router'

import { api } from '../api.js'
import BackLink from '../components/BackLink.jsx'
import Timeline from '../history/Timeline.jsx'
import { formatDateTime, formatSeconds } from '../format.js'
import { useBlobUrl } from '../newtest/hooks.js'
import { Tags } from '../newtest/FormSteps.jsx'
import { profileTags, REASONS, RESULT_STYLE } from '../labels.js'

const POLL_MS = 15000

export default function RecordView() {
  const { id } = useParams()
  const location = useLocation()
  const [history, setHistory] = useState(null)
  const [profile, setProfile] = useState(null)
  const [photo, setPhoto] = useState(null)
  const [error, setError] = useState(null)
  const photoUrl = useBlobUrl(photo)

  const entries = history?.entries ?? []
  const latest = entries[entries.length - 1]
  const original = entries[0]
  const pending = latest?.result === 'PENDING'
  // The queue gave up (e.g. the photo was refused): the result won't come by itself.
  const gaveUp = pending && history.pendingAnalysis?.completedAt ? history.pendingAnalysis : null
  const waiting = pending && !gaveUp

  useEffect(() => {
    let cancelled = false
    const load = () => api(`/api/records/${id}/history`)
      .then((h) => !cancelled && setHistory(h))
      .catch((e) => !cancelled && setError(e.message))
    load()
    return () => {
      cancelled = true
    }
  }, [id])

  // Wait for the late analysis while the result is PENDING.
  useEffect(() => {
    if (!waiting) return undefined
    const t = setInterval(() => {
      api(`/api/records/${id}/history`).then(setHistory).catch(() => {})
    }, POLL_MS)
    return () => clearInterval(t)
  }, [id, waiting])

  const profileKey = latest ? `${latest.profileId}/${latest.profileVersion}` : null
  useEffect(() => {
    if (!profileKey) return
    api(`/api/profiles/${profileKey.replace('/', '/versions/')}`).then(setProfile).catch(() => {})
  }, [profileKey])

  useEffect(() => {
    let cancelled = false
    api(`/api/records/${id}/image`, { raw: true })
      .then((res) => res.blob())
      .then((b) => !cancelled && setPhoto(b))
      .catch(() => {})
    return () => {
      cancelled = true
    }
  }, [id])

  const from = location.state?.from
  const back = from ? <BackLink to={from} label="History" /> : <BackLink />

  if (error) {
    return <main className="page">{back}<h1>Test</h1><p className="error">{error}</p></main>
  }
  if (!latest) {
    return <main className="page">{back}<p className="muted">Loading…</p></main>
  }

  const tags = profileTags(profile)
  const isDemo = tags.some((t) => t.text === 'DEMO')
  const isUnverified = tags.some((t) => t.text === 'UNVERIFIED')
  const cv = latest.cvOutput ?? {}
  const elapsed = original.tReagentAdded && original.captureTimestamp
    ? (Date.parse(original.captureTimestamp) - Date.parse(original.tReagentAdded)) / 1000 : null

  return (
    <main className="page stack">
      {back}
      {location.state?.justCorrected && (
        <p className="success" role="status">Correction saved and signed as record #{latest.seq}.</p>
      )}
      {location.state?.justSubmitted && (
        <p className="success" role="status">Saved and signed as record #{original.seq}.</p>
      )}

      <div className={`result ${RESULT_STYLE[latest.result] ?? ''}`}>
        <span className="result-label">{waiting ? 'Waiting for analysis' : 'Result'}</span>
        <span className="result-value">{latest.result}</span>
        {latest.resultClass && <span className="result-class">{latest.resultClass}</span>}
        {latest.confidence != null && <span className="result-class">confidence {Math.round(latest.confidence * 100)}%</span>}
        {latest.resultSource === 'MANUAL' && <span className="result-class">entered by hand</span>}
      </div>

      {isDemo && <p className="banner-inline tag-demo">DEMO: a printed demo sample, not a drug test.</p>}
      {isUnverified && (
        <p className="banner-inline tag-unverified">
          UNVERIFIED kit profile: its reference colours haven&apos;t been checked against real kits yet.
        </p>
      )}
      {latest.reasonCode && !gaveUp && <p className="notice">{REASONS[latest.reasonCode] ?? latest.reasonCode}</p>}
      {gaveUp && (
        <p className="notice">
          Automatic analysis stopped: {gaveUp.completionNote ?? 'no details'}. A supervisor can enter the result as a correction.
        </p>
      )}
      {waiting && history.pendingAnalysis && (
        <p className="muted">
          Tried {history.pendingAnalysis.attempts} time(s). This page checks again every 15 seconds.
        </p>
      )}
      {latest.entryType === 'ANALYSIS' && (
        <p className="muted">Analysed later, at {formatDateTime(latest.serverTimestamp)}, because the analysis service was down when the test was sent.</p>
      )}

      <p className="presumptive">
        Presumptive field test only. Confirm in a forensic laboratory before relying on it.
      </p>

      {cv.panels && (
        <table className="card panels">
          <thead><tr><th>Panel</th><th>{latest.resultSource === 'MANUAL' ? 'Camera reading (before correction)' : 'Result'}</th></tr></thead>
          <tbody>
            {cv.panels.map((pnl) => <tr key={pnl.drug}><td>{pnl.drug}</td><td>{pnl.result}</td></tr>)}
          </tbody>
        </table>
      )}

      {photoUrl && <img src={photoUrl} alt="The test photo" className="photo" />}

      <dl className="card details">
        <dt>Kit</dt><dd>{profile ? <>{profile.name} <Tags profile={profile} /></> : latest.profileId} (v{latest.profileVersion})</dd>
        <dt>Tested by</dt><dd>{original.operatorName}</dd>
        <dt>Case</dt><dd>{latest.caseRef}</dd>
        <dt>Sample</dt><dd>{latest.sampleId} ({latest.sampleMatrix})</dd>
        <dt>Kit batch</dt><dd>{latest.kitBatchNo}, expires {latest.kitExpiryDate}</dd>
        {elapsed != null && <><dt>Timing</dt><dd>photo {formatSeconds(elapsed)} after reagent</dd></>}
        <dt>Photo taken</dt><dd>{formatDateTime(original.captureTimestamp)} (phone clock)</dd>
        <dt>Received</dt><dd>{formatDateTime(original.serverTimestamp)} (server)</dd>
        <dt>Location</dt>
        <dd>{original.gpsLat != null ? `${original.gpsLat.toFixed(5)}, ${original.gpsLng.toFixed(5)}` : 'no location'}
          {original.gpsAccuracyM != null && ` (±${Math.round(original.gpsAccuracyM)} m)`}
        </dd>
        {cv.calibration_residual_dE != null && <><dt>Calibration</dt><dd>ΔE {cv.calibration_residual_dE} (card colours after correction)</dd></>}
        {cv.corrected_hex && <><dt>Sample colour</dt><dd><span className="swatch" style={{ background: cv.corrected_hex }} /> {cv.corrected_hex}</dd></>}
        <dt>Record</dt><dd>#{latest.seq}{entries.length > 1 && ` (${entries.length} entries)`}</dd>
        <dt>Photo SHA-256</dt><dd className="mono">{original.sha256OriginalImage}</dd>
      </dl>

      <Timeline entries={entries} />

      <div className="actions">
        <Link to={`/records/${id}/correct`} state={{ from }} className="button">Correct this test</Link>
        <Link to="/tests/new" className="button button-primary">New test</Link>
      </div>
    </main>
  )
}
