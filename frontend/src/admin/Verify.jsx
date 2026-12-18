// Checks the whole chain of records on the server and lists what is wrong.

import { useState } from 'react'
import { Link } from 'react-router'

import { api } from '../api.js'
import BackLink from '../components/BackLink.jsx'
import { formatDateTime } from '../format.js'
import { CHECK_LABELS, compareWithLast } from './logic.js'

const LAST = 'fdl.lastVerify'

function loadLast() {
  try {
    return JSON.parse(localStorage.getItem(LAST))
  } catch {
    return null
  }
}

export default function Verify() {
  const [last, setLast] = useState(loadLast)
  const [report, setReport] = useState(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState(null)

  function remember(r) {
    const now = { headSeq: r.headSeq, headHash: r.headHash, at: r.checkedAt }
    localStorage.setItem(LAST, JSON.stringify(now))
    setLast(now)
  }

  async function run() {
    setBusy(true)
    setError(null)
    setReport(null)
    try {
      const r = await api('/api/records/verify?fromSeq=1')
      const done = { ...r, warning: compareWithLast(r, last), checkedAt: new Date().toISOString() }
      setReport(done)
      if (r.ok && !done.warning && r.headSeq) remember(done)
    } catch (e) {
      setError(e.message)
    } finally {
      setBusy(false)
    }
  }

  function accept() {
    remember(report)
    setReport({ ...report, warning: null })
  }

  const good = report?.ok && !report.warning

  return (
    <main className="page stack">
      <BackLink />
      <h1>Verify records</h1>
      <p className="muted">
        Recalculates every record&apos;s hash, checks its signature and its link to the record before
        it, and compares every stored photo with its fingerprint.
      </p>
      <button type="button" className="button button-primary button-big" onClick={run} disabled={busy}>
        {busy ? 'Checking…' : report ? 'Check again' : 'Check all records'}
      </button>
      {error && <p className="error" role="alert">{error}</p>}
      {!report && last && (
        <p className="muted">Last good check on this phone: {formatDateTime(last.at)}, {last.headSeq} entries.</p>
      )}

      {report && (
        <div className={`result ${good ? 'result-negative' : 'result-positive'}`} role="status">
          <span className="result-value">{good ? 'All OK' : 'Problem found'}</span>
          <span className="result-class">
            {report.entriesChecked} {report.entriesChecked === 1 ? 'entry' : 'entries'} checked
          </span>
        </div>
      )}

      {report?.warning && (
        <div className="notice stack">
          <span>{report.warning} If this phone was used with a different server before, this is expected.</span>
          {report.ok && (
            <button type="button" className="button" onClick={accept}>I know why: compare with this from now on</button>
          )}
        </div>
      )}

      {report?.problems.length > 0 && (
        <section>
          <h2>What is wrong</h2>
          <ul className="test-list">
            {report.problems.map((p) => (
              <li key={`${p.seq}-${p.check}`} className="card outbox-item">
                <span><strong>{CHECK_LABELS[p.check] ?? p.check}</strong> <span className="muted">· record #{p.seq}</span></span>
                <span>{p.detail}</span>
                {p.recordId && <Link to={`/records/${p.recordId}`} className="back">Open this test</Link>}
              </li>
            ))}
          </ul>
          {report.problems.length >= 100 && <p className="muted">Only the first 100 are listed.</p>}
        </section>
      )}

      {report?.headSeq && (
        <section>
          <h2>Newest entry</h2>
          <dl className="card details">
            <dt>Number</dt><dd>#{report.headSeq}</dd>
            <dt>Hash</dt><dd className="mono">{report.headHash}</dd>
            <dt>Checked</dt><dd>{formatDateTime(report.checkedAt)}</dd>
          </dl>
          <p className="muted">
            Now and then, note the number and hash somewhere outside this system. If the newest
            entries are ever removed, only such a note can prove it.
          </p>
        </section>
      )}
    </main>
  )
}
