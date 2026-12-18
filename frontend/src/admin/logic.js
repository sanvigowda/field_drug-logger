// Rules behind the supervisor and admin screens, as plain functions.

export const ROLES = ['OPERATOR', 'SUPERVISOR', 'ADMIN']
export const MODES = ['COLOUR', 'STRIP', 'INSTRUMENT']
const MIN_PASSWORD = 12
const MAX_PASSWORD_BYTES = 72

// ---------------------------------------------------------------- verify

export const CHECK_LABELS = {
  seq: 'Entry missing',
  link: 'Chain broken',
  hash: 'Contents changed',
  signature: 'Signature not valid',
  photo: 'Photo missing or changed',
}

/**
 * The chain can't show that its newest entries were removed: what is left is
 * still a correct chain. Comparing with the last check on this phone can.
 * Returns a warning, or null.
 */
export function compareWithLast(report, last) {
  if (!last) return null
  const head = report.headSeq ?? 0
  if (head < last.headSeq) {
    return `The last check on this phone found ${last.headSeq} entries, now there are ${head}. Entries have been removed from the end.`
  }
  if (head === last.headSeq && report.headHash !== last.headHash) {
    return `Entry ${head} is not the same one as at the last check on this phone.`
  }
  return null
}

// ----------------------------------------------------------------- users

/** Problems by field, for a new account (`isNew`) or a change to one. */
export function checkUser(u, isNew) {
  const e = {}
  if (isNew && !/^[a-z0-9._-]{3,40}$/.test(u.username.trim().toLowerCase())) {
    e.username = '3–40 characters: letters, numbers, dot, dash, underscore.'
  }
  if (!u.fullName.trim()) e.fullName = 'Enter the full name.'
  if (isNew || u.password) {
    if (u.password.length < MIN_PASSWORD) e.password = `At least ${MIN_PASSWORD} characters.`
    else if (new TextEncoder().encode(u.password).length > MAX_PASSWORD_BYTES) e.password = 'Too long.'
  }
  return e
}

/** Only what was changed, for PATCH /api/users/{id}. */
export function userChanges(before, form) {
  const c = {}
  if (form.fullName.trim() !== before.fullName) c.fullName = form.fullName.trim()
  if (form.badgeNo.trim() !== (before.badgeNo ?? '')) c.badgeNo = form.badgeNo.trim()
  if (form.role !== before.role) c.role = form.role
  if (form.password) c.password = form.password
  return c
}

// ------------------------------------------------------------------ kits

/** All versions → one row per kit: { profileId, current, latest, versions (newest first) }. */
export function groupKits(profiles) {
  const byId = new Map()
  for (const p of profiles) {
    if (!byId.has(p.profileId)) byId.set(p.profileId, [])
    byId.get(p.profileId).push(p)
  }
  return [...byId].map(([profileId, list]) => {
    const versions = [...list].sort((a, b) => b.version - a.version)
    return { profileId, versions, latest: versions[0], current: versions.find((v) => v.enabled) ?? null }
  }).sort((a, b) => (Boolean(b.current) - Boolean(a.current)) || a.latest.name.localeCompare(b.latest.name))
}

/** The definition typed as JSON: { value } or { error }. */
export function parseDefinition(text) {
  try {
    const value = JSON.parse(text)
    if (!value || typeof value !== 'object' || Array.isArray(value)) return { error: 'It must be a JSON object: { … }' }
    return { value }
  } catch (e) {
    return { error: `Not valid JSON: ${e.message}` }
  }
}

/** Reference colours in a definition that can be shown as swatches. */
export function swatches(def) {
  const list = Array.isArray(def?.outcomes) ? def.outcomes : []
  return list.filter((o) => /^#[0-9a-f]{6}$/i.test(o?.ref_hex ?? ''))
}

/** A starting point for a new kit. The server checks every value. */
export const TEMPLATES = {
  COLOUR: {
    placeholder: true,
    reagent: '',
    read_window_s: { min: 5, max: 60 },
    outcomes: [
      { result: 'POSITIVE', class: 'CLASS', label: 'purple / violet', ref_hex: '#6A1B9A' },
      { result: 'NEGATIVE', label: 'no change', ref_hex: '#F2EFE6' },
    ],
    thresholds: { max_dE: 12, min_gap_dE: 5, max_calibration_residual_dE: 5 },
    source: '',
  },
  STRIP: {
    placeholder: true,
    read_window_s: { min: 300, max: 600 },
    panels: ['THC', 'MOR'],
    rules: {
      no_control_line: 'INVALID',
      control_and_test: 'NEGATIVE',
      control_only: 'POSITIVE',
      faint_test_ratio: { min: 0.05, max: 0.1, result: 'INCONCLUSIVE' },
    },
    source: '',
  },
  INSTRUMENT: { placeholder: true, fields: ['panel', 'result'], source: '' },
}
