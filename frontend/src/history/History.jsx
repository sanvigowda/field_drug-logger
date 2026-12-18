// History: each test once, as its newest entry. The filters live in the
// address bar, so coming back from a test keeps the same search.

import { useEffect, useRef, useState } from 'react'
import { Link, useLocation, useSearchParams } from 'react-router'

import { api } from '../api.js'
import BackLink from '../components/BackLink.jsx'
import { formatDateTime } from '../format.js'
import { useAuth } from '../hooks.js'
import { RESULT_STYLE } from '../labels.js'
import { Field, Tags } from '../newtest/FormSteps.jsx'
import { appendPage, RESULTS, searchQuery } from './logic.js'

const FILTERS = ['caseRef', 'result', 'profileId', 'from', 'to']

export default function History() {
  const [params] = useSearchParams()
  // A new search starts the list (and the form) afresh.
  return <HistoryList key={params.toString()} />
}

function HistoryList() {
  const { hasRole } = useAuth()
  const location = useLocation()
  const [params, setParams] = useSearchParams()
  const [filters] = useState(() => Object.fromEntries(FILTERS.map((k) => [k, params.get(k) ?? ''])))
  const [form, setForm] = useState(filters)
  const [kits, setKits] = useState([])
  const [items, setItems] = useState(null)
  const [page, setPage] = useState(0)
  const [hasMore, setHasMore] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState(null)
  const alive = useRef(true)

  const filtered = FILTERS.some((k) => filters[k])
  const seesAll = hasRole('SUPERVISOR', 'ADMIN')
  const kit = (id) => kits.find((k) => k.profileId === id)
  const set = (field) => (e) => setForm({ ...form, [field]: e.target.value })

  useEffect(() => {
    alive.current = true
    api('/api/profiles').then((k) => alive.current && setKits(k)).catch(() => {})
    api(`/api/records?${searchQuery(filters)}`)
      .then((r) => {
        if (!alive.current) return
        setItems(r.items)
        setHasMore(r.hasMore)
      })
      .catch((e) => alive.current && setError(e.message))
    return () => {
      alive.current = false
    }
  }, [filters])

  async function loadMore() {
    setBusy(true)
    setError(null)
    try {
      const r = await api(`/api/records?${searchQuery(filters, page + 1)}`)
      if (!alive.current) return
      setItems((old) => appendPage(old, r.items))
      setPage(page + 1)
      setHasMore(r.hasMore)
    } catch (e) {
      if (alive.current) setError(e.message)
    } finally {
      if (alive.current) setBusy(false)
    }
  }

  function search(e) {
    e.preventDefault()
    setParams(Object.fromEntries(FILTERS.filter((k) => form[k].trim()).map((k) => [k, form[k].trim()])))
  }

  // A kit that has been switched off isn't in the list, but can still be the filter.
  const kitOptions = kits.map((k) => [k.profileId, k.name])
  if (form.profileId && !kit(form.profileId)) kitOptions.push([form.profileId, form.profileId])

  return (
    <main className="page stack">
      <BackLink />
      <h1>History</h1>
      <form className="card stack" onSubmit={search}>
        <Field label="Case reference">
          <input type="search" value={form.caseRef} onChange={set('caseRef')} placeholder="Any part of it" />
        </Field>
        <details open={Boolean(filters.result || filters.profileId || filters.from || filters.to)}>
          <summary>More filters</summary>
          <div className="stack">
            <Field label="Result">
              <select value={form.result} onChange={set('result')}>
                <option value="">Any</option>
                {RESULTS.map((r) => <option key={r} value={r}>{r}</option>)}
              </select>
            </Field>
            <Field label="Kit">
              <select value={form.profileId} onChange={set('profileId')}>
                <option value="">Any</option>
                {kitOptions.map(([id, name]) => <option key={id} value={id}>{name}</option>)}
              </select>
            </Field>
            <Field label="From">
              <input type="date" value={form.from} max={form.to || undefined} onChange={set('from')} />
            </Field>
            <Field label="To">
              <input type="date" value={form.to} min={form.from || undefined} onChange={set('to')} />
            </Field>
          </div>
        </details>
        <div className="actions">
          {filtered && <button type="button" className="button" onClick={() => setParams({})}>Clear</button>}
          <button type="submit" className="button button-primary">Search</button>
        </div>
      </form>

      {error && <p className="error" role="alert">{error}</p>}
      {!items && !error && <p className="muted">Loading…</p>}
      {items?.length === 0 && (
        <p className="muted">{filtered ? 'No tests match this search.' : 'No tests yet.'}</p>
      )}

      <ul className="test-list">
        {items?.map((t) => (
          <li key={t.rootRecordId}>
            <Link to={`/records/${t.rootRecordId}`} className="choice"
              state={{ from: location.pathname + location.search }}>
              <span className="row-between">
                <strong>{t.caseRef}</strong>
                <span className={`result-chip ${RESULT_STYLE[t.result] ?? ''}`}>{t.result}</span>
              </span>
              <span className="choice-text">
                {kit(t.profileId)?.name ?? t.profileId} <Tags profile={kit(t.profileId)} />
              </span>
              <span className="choice-meta">
                {t.sampleId} · {formatDateTime(t.captureTimestamp ?? t.serverTimestamp)}
                {seesAll && ` · ${t.testedByName}`}
                {t.entryType === 'CORRECTION' && <> <span className="tag tag-corrected">CORRECTED</span></>}
              </span>
            </Link>
          </li>
        ))}
      </ul>
      {hasMore && (
        <button type="button" className="button" onClick={loadMore} disabled={busy}>
          {busy ? 'Loading…' : 'Load more'}
        </button>
      )}
    </main>
  )
}
