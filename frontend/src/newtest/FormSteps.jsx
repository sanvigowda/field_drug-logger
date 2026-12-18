// The form steps: choose the kit, type the details, enter an instrument's result.

import { useEffect, useState } from 'react'

import { api } from '../api.js'
import { MODE_LABELS, profileTags } from '../labels.js'
import { checkDetails, MANUAL_RESULTS, SAMPLE_MATRICES } from './logic.js'

const PROFILES_CACHE = 'fdl.profiles'
const kitMemoryKey = (profileId) => `fdl.kit.${profileId}`

function readJson(key) {
  try {
    return JSON.parse(localStorage.getItem(key))
  } catch {
    return null
  }
}

/** "5 s – 1 min" from a read window in seconds. */
function formatWindow(w) {
  if (!w) return null
  const f = (s) => (s < 60 ? `${s} s` : `${Math.round((s / 60) * 10) / 10} min`)
  return `${f(w.min)} – ${f(w.max)}`
}

export function Tags({ profile }) {
  return profileTags(profile).map((t) => (
    <span key={t.text} className={t.className} title={t.title}>{t.text}</span>
  ))
}

// ---------------------------------------------------------------- kit

export function KitStep({ draft, update }) {
  const [profiles, setProfiles] = useState(() => readJson(PROFILES_CACHE))
  const [error, setError] = useState(null)

  useEffect(() => {
    api('/api/profiles')
      .then((list) => {
        // Demo profiles first: they are what can be used without real kits.
        const sorted = [...list].sort((a, b) => (Boolean(b.definition?.demo) - Boolean(a.definition?.demo))
          || a.name.localeCompare(b.name))
        localStorage.setItem(PROFILES_CACHE, JSON.stringify(sorted))
        setProfiles(sorted)
        setError(null)
      })
      .catch((e) => setError(e.offline ? 'Offline: showing the kits saved on this phone.' : e.message))
  }, [])

  function choose(p) {
    const same = draft.profile?.profileId === p.profileId && draft.profile?.version === p.version
    if (!same && draft.photo
        && !window.confirm('Changing the kit clears the timer and the photo already taken. Continue?')) {
      return
    }
    const remembered = readJson(kitMemoryKey(p.profileId))
    update((d) => ({
      step: 'details',
      profile: {
        profileId: p.profileId, version: p.version, name: p.name, target: p.target, mode: p.mode,
        definition: p.definition, placeholder: p.placeholder, verified: p.verified,
      },
      ...(same ? {} : {
        tReagentAdded: null, photo: null, photoType: null, captureTimestamp: null,
        roiHint: null, manualResult: null, manualClass: '',
        kitBatchNo: remembered?.kitBatchNo ?? d.kitBatchNo,
        kitExpiryDate: remembered?.kitExpiryDate ?? d.kitExpiryDate,
      }),
    }))
  }

  return (
    <section className="stack">
      <h2>Which kit are you using?</h2>
      {error && <p className="notice">{error}</p>}
      {!profiles && !error && <p className="muted">Loading kits…</p>}
      {profiles?.length === 0 && <p className="muted">No kits are enabled. Ask an admin.</p>}
      <div className="choices">
        {profiles?.map((p) => (
          <button key={`${p.profileId}-${p.version}`} type="button"
            className={draft.profile?.profileId === p.profileId ? 'choice selected' : 'choice'}
            onClick={() => choose(p)}>
            <span className="choice-title">{p.name} <Tags profile={p} /></span>
            <span className="choice-text">{p.target}</span>
            <span className="choice-meta">
              {MODE_LABELS[p.mode] ?? p.mode}
              {p.definition?.read_window_s && ` · read at ${formatWindow(p.definition.read_window_s)}`}
              {` · ${p.profileId} v${p.version}`}
            </span>
          </button>
        ))}
      </div>
    </section>
  )
}

// ---------------------------------------------------------------- details

export function Field({ label, error, children, hint }) {
  return (
    <label className="field">
      <span>{label}</span>
      {children}
      {hint && <small className="muted">{hint}</small>}
      {error && <small className="field-error">{error}</small>}
    </label>
  )
}

export function DetailsStep({ draft, update, next, back }) {
  const [tried, setTried] = useState(false)
  const errors = tried ? checkDetails(draft) : {}
  const set = (field) => (e) => update({ [field]: e.target.value })

  function onSubmit(e) {
    e.preventDefault()
    setTried(true)
    if (Object.keys(checkDetails(draft)).length) return
    localStorage.setItem(kitMemoryKey(draft.profile.profileId),
      JSON.stringify({ kitBatchNo: draft.kitBatchNo.trim(), kitExpiryDate: draft.kitExpiryDate }))
    next()
  }

  return (
    <form className="stack" onSubmit={onSubmit} noValidate>
      <h2>{draft.profile.name} <Tags profile={draft.profile} /></h2>
      <div className="card stack">
        <Field label="Case reference (FIR / GD no.)" error={errors.caseRef}>
          <input value={draft.caseRef} onChange={set('caseRef')} autoCapitalize="characters" />
        </Field>
        <Field label="Sample ID (seal / exhibit no.)" error={errors.sampleId}>
          <input value={draft.sampleId} onChange={set('sampleId')} autoCapitalize="characters" />
        </Field>
        <Field label="Sample type" error={errors.sampleMatrix}>
          <input value={draft.sampleMatrix} onChange={set('sampleMatrix')} list="matrices" />
          <datalist id="matrices">
            {SAMPLE_MATRICES.map((m) => <option key={m} value={m} />)}
          </datalist>
        </Field>
      </div>
      <div className="card stack">
        <Field label="Kit batch / lot number" error={errors.kitBatchNo}
          hint="Batch and expiry are remembered for this kit on this phone.">
          <input value={draft.kitBatchNo} onChange={set('kitBatchNo')} autoCapitalize="characters" />
        </Field>
        <Field label="Kit expiry date" error={errors.kitExpiryDate}>
          <input type="date" value={draft.kitExpiryDate} onChange={set('kitExpiryDate')} />
        </Field>
      </div>
      <div className="actions">
        <button type="button" className="button" onClick={back}>Back</button>
        <button type="submit" className="button button-primary">Next</button>
      </div>
    </form>
  )
}

// ---------------------------------------------------------------- instrument result

export function ManualStep({ draft, update, next, back }) {
  const fields = draft.profile.definition?.fields ?? []
  return (
    <section className="stack">
      <h2>What does the instrument show?</h2>
      <p className="muted">Enter the result exactly as shown on the instrument&apos;s screen (it is in your photo).</p>
      <div className="card stack" role="radiogroup" aria-label="Result">
        {MANUAL_RESULTS.map((r) => (
          <label key={r} className={draft.manualResult === r ? 'radio selected' : 'radio'}>
            <input type="radio" name="manualResult" value={r} checked={draft.manualResult === r}
              onChange={() => update({ manualResult: r })} />
            {r}
          </label>
        ))}
      </div>
      <label className="field">
        <span>Details (optional)</span>
        <input value={draft.manualClass} onChange={(e) => update({ manualClass: e.target.value })}
          placeholder={fields.filter((f) => f !== 'result').join(', ') || 'e.g. panel or substance'} />
      </label>
      <div className="actions">
        <button type="button" className="button" onClick={back}>Back</button>
        <button type="button" className="button button-primary" onClick={next}
          disabled={!draft.manualResult}>Next</button>
      </div>
    </section>
  )
}
