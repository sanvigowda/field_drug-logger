// Test kits: which are in use, their versions, and publishing a new version.
// A published version never changes, because old results were made with it.

import { useCallback, useEffect, useState } from 'react'
import { Link, useLocation, useNavigate, useParams, useSearchParams } from 'react-router'

import { api } from '../api.js'
import BackLink from '../components/BackLink.jsx'
import { formatDateTime } from '../format.js'
import { MODE_LABELS } from '../labels.js'
import { Field, Tags } from '../newtest/FormSteps.jsx'
import { refreshKits } from '../newtest/kits.js'
import { groupKits, MODES, parseDefinition, swatches, TEMPLATES } from './logic.js'

const LIST = '/admin/profiles'
const pretty = (def) => JSON.stringify(def, null, 2)

/** Loads `path`; returns [data, error, reload]. */
function useLoad(path) {
  const [state, setState] = useState({ data: null, error: null })
  const load = useCallback(() => api(path)
    .then((data) => setState({ data, error: null }))
    .catch((e) => setState({ data: null, error: e.message })), [path])
  useEffect(() => {
    load()
  }, [load])
  return [state.data, state.error, load]
}

function Colours({ definition }) {
  const list = swatches(definition)
  if (list.length === 0) return null
  return (
    <ul className="colours">
      {list.map((o) => (
        <li key={`${o.result}-${o.class}-${o.ref_hex}`}>
          <span className="swatch" style={{ background: o.ref_hex }} /> {o.result}{o.class && ` ${o.class}`}: {o.label}
        </li>
      ))}
    </ul>
  )
}

// ------------------------------------------------------------------ list

export function Kits() {
  const [profiles, error] = useLoad('/api/profiles?all=true')
  return (
    <main className="page stack">
      <BackLink />
      <h1>Test kits</h1>
      <Link to={`${LIST}/new`} className="button button-primary button-link">Add a kit</Link>
      {error && <p className="error" role="alert">{error}</p>}
      {!profiles && !error && <p className="muted">Loading…</p>}
      <ul className="test-list">
        {profiles && groupKits(profiles).map(({ profileId, current, latest, versions }) => (
          <li key={profileId}>
            <Link to={`${LIST}/${profileId}`} className={current ? 'choice' : 'choice off'}>
              <span className="row-between">
                <strong>{(current ?? latest).name}</strong>
                <span className={current ? 'pill pill-ok' : 'pill pill-warn'}>{current ? `v${current.version} in use` : 'Off'}</span>
              </span>
              <span className="choice-text">{(current ?? latest).target} <Tags profile={current ?? latest} /></span>
              <span className="choice-meta">
                {profileId} · {MODE_LABELS[latest.mode]} · {versions.length === 1 ? '1 version' : `${versions.length} versions`}
              </span>
            </Link>
          </li>
        ))}
      </ul>
    </main>
  )
}

// --------------------------------------------------------------- one kit

export function KitVersions() {
  const { id } = useParams()
  const { state } = useLocation()
  const [versions, loadError, reload] = useLoad(`/api/profiles/${id}/versions`)
  const [message, setMessage] = useState(
    state?.published ? `Version ${state.published} published. It stays off until you choose "Use this version".` : null)
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)
  const list = versions && [...versions].sort((a, b) => b.version - a.version)

  async function change(v, flags, text) {
    setBusy(true)
    setError(null)
    setMessage(null)
    try {
      await api(`/api/profiles/${id}/versions/${v.version}`, { method: 'PATCH', json: flags })
      await reload()
      refreshKits().catch(() => {})
      setMessage(text)
    } catch (e) {
      setError(e.message)
    } finally {
      setBusy(false)
    }
  }

  function switchOnOff(v) {
    const current = list.find((x) => x.enabled)
    let question = null
    if (v.enabled) question = `Switch off ${v.name}? Operators can't choose this kit any more.`
    else if (current) question = `Use version ${v.version} instead of version ${current.version}? New tests are judged with it. Old results don't change.`
    if (question && !window.confirm(question)) return
    change(v, { enabled: !v.enabled }, `Version ${v.version} is ${v.enabled ? 'off' : 'in use'}.`)
  }

  function verify(v) {
    if (!v.verified && !window.confirm(`Mark version ${v.version} as verified? Only do this if its reference values were checked against real kits. Its results will no longer say UNVERIFIED.`)) return
    change(v, { verified: !v.verified }, `Version ${v.version} is ${v.verified ? 'no longer verified' : 'verified'}.`)
  }

  return (
    <main className="page stack">
      <BackLink to={LIST} label="Test kits" />
      <h1>{list?.[0].name ?? id}</h1>
      {loadError && <p className="error" role="alert">{loadError}</p>}
      {list && <p className="muted">{id} · {MODE_LABELS[list[0].mode]} · {list[0].target}</p>}
      {message && <p className="success" role="status">{message}</p>}
      {error && <p className="error" role="alert">{error}</p>}
      {list && (
        <Link to={`${LIST}/${id}/new?from=${list[0].version}`} className="button button-link">New version</Link>
      )}
      {list?.map((v) => (
        <section key={v.version} className="card stack">
          <div className="row-between">
            <strong>Version {v.version} <Tags profile={v} /></strong>
            <span className={v.enabled ? 'pill pill-ok' : 'pill pill-warn'}>{v.enabled ? 'In use' : 'Off'}</span>
          </div>
          <Colours definition={v.definition} />
          <span className="choice-meta">Published {formatDateTime(v.createdAt)}{v.verified && ' · verified'}</span>
          <details>
            <summary>Definition</summary>
            <pre className="definition">{pretty(v.definition)}</pre>
            <p className="mono">SHA-256 {v.profileHash}</p>
          </details>
          <div className="actions">
            <button type="button" className="button" onClick={() => verify(v)} disabled={busy}>
              {v.verified ? 'Remove verified' : 'Mark verified'}
            </button>
            <button type="button" className={v.enabled ? 'button' : 'button button-primary'} onClick={() => switchOnOff(v)} disabled={busy}>
              {v.enabled ? 'Switch off' : 'Use this version'}
            </button>
          </div>
        </section>
      ))}
    </main>
  )
}

// ------------------------------------------------------------- publishing

function KitForm({ base }) {
  const navigate = useNavigate()
  const [form, setForm] = useState({
    profileId: base?.profileId ?? '',
    name: base?.name ?? '',
    target: base?.target ?? '',
    mode: base?.mode ?? 'COLOUR',
    phase: String(base?.phase ?? 1),
    definition: pretty(base?.definition ?? TEMPLATES.COLOUR),
  })
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)
  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value })
  const parsed = parseDefinition(form.definition)

  function setMode(e) {
    const mode = e.target.value
    // Swap the template only while it hasn't been edited.
    const untouched = form.definition === pretty(TEMPLATES[form.mode])
    setForm({ ...form, mode, definition: untouched ? pretty(TEMPLATES[mode]) : form.definition })
  }

  async function publish(id) {
    if (!base) {
      // Publishing under an existing ID would add a version to that kit.
      const taken = await api(`/api/profiles/${id}/versions`).then(() => true, (e) => {
        if (e.status === 404) return false
        throw e
      })
      if (taken) throw new Error(`${id} already exists. Open it and publish a new version there.`)
    }
    return api(`/api/profiles/${id}/versions`, {
      json: {
        name: form.name.trim(), target: form.target.trim(), mode: form.mode,
        phase: Number(form.phase), definition: parsed.value,
      },
    })
  }

  async function submit(e) {
    e.preventDefault()
    const id = form.profileId.trim().toUpperCase()
    let problem = parsed.error
    if (!form.name.trim() || !form.target.trim()) problem = 'Enter the name and what it detects.'
    if (!/^[A-Z0-9-]{2,40}$/.test(id)) problem = 'Kit ID: 2–40 characters, A–Z, 0–9 and dashes.'
    setError(problem ?? null)
    if (problem) return
    setBusy(true)
    try {
      const saved = await publish(id)
      navigate(`${LIST}/${id}`, { replace: true, state: { published: saved.version } })
    } catch (err) {
      setError(err.message)
      setBusy(false)
    }
  }

  return (
    <form className="stack" onSubmit={submit} noValidate>
      {!base && (
        <>
          <Field label="Kit ID">
            <input value={form.profileId} onChange={set('profileId')} placeholder="e.g. MARQUIS" autoCapitalize="characters" spellCheck="false" />
          </Field>
          <Field label="How it is read">
            <select value={form.mode} onChange={setMode}>
              {MODES.map((m) => <option key={m} value={m}>{MODE_LABELS[m]}</option>)}
            </select>
          </Field>
        </>
      )}
      <Field label="Name">
        <input value={form.name} onChange={set('name')} maxLength={200} />
      </Field>
      <Field label="What it detects">
        <input value={form.target} onChange={set('target')} maxLength={200} />
      </Field>
      <Field label="Phase">
        <select value={form.phase} onChange={set('phase')}>
          <option value="1">1</option>
          <option value="2">2</option>
          <option value="3">3 (deferred)</option>
        </select>
      </Field>
      <Field label="Definition (JSON)">
        <textarea className="definition" rows={22} spellCheck="false" value={form.definition} onChange={set('definition')} />
      </Field>
      {parsed.error ? <p className="field-error">{parsed.error}</p> : <Colours definition={parsed.value} />}
      <p className="muted">
        Take the read window and colours from the kit&apos;s leaflet. Keep &quot;placeholder&quot;: true
        until the colours were measured with real kits. A published version can&apos;t be edited, only replaced.
      </p>
      {error && <p className="error" role="alert">{error}</p>}
      <button type="submit" className="button button-primary" disabled={busy}>
        {busy ? 'Publishing…' : 'Publish (stays off)'}
      </button>
    </form>
  )
}

export function NewKit() {
  return (
    <main className="page stack">
      <BackLink to={LIST} label="Test kits" />
      <h1>Add a kit</h1>
      <KitForm />
    </main>
  )
}

export function NewKitVersion() {
  const { id } = useParams()
  const [params] = useSearchParams()
  const [base, error] = useLoad(`/api/profiles/${id}/versions/${Number(params.get('from')) || 1}`)
  return (
    <main className="page stack">
      <BackLink to={`${LIST}/${id}`} label={id} />
      <h1>New version</h1>
      {error && <p className="error" role="alert">{error}</p>}
      {!base && !error && <p className="muted">Loading…</p>}
      {base && <KitForm base={base} />}
    </main>
  )
}
