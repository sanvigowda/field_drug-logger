// The rules of history, timeline and corrections, as plain tested functions.

export const PAGE_SIZE = 20
export const RESULTS = ['POSITIVE', 'NEGATIVE', 'INCONCLUSIVE', 'INVALID', 'PENDING']

/** What a correction can change, in display order. */
export const FIELDS = [
  ['caseRef', 'Case reference'],
  ['sampleId', 'Sample ID'],
  ['sampleMatrix', 'Sample type'],
  ['kitBatchNo', 'Kit batch'],
  ['kitExpiryDate', 'Kit expiry'],
  ['result', 'Result'],
  ['resultClass', 'Result details'],
]
const TYPED_FIELDS = ['caseRef', 'sampleId', 'sampleMatrix', 'kitBatchNo', 'kitExpiryDate']

const clean = (v) => String(v ?? '').trim()

/** What differs between two entries of a test: [{ field, label, from, to }]. */
export function changesBetween(before, after) {
  return FIELDS
    .filter(([f]) => clean(before[f]) !== clean(after[f]))
    .map(([field, label]) => ({ field, label, from: clean(before[field]) || '—', to: clean(after[field]) || '—' }))
}

const DAY_MS = 24 * 60 * 60 * 1000
/** Start of an Indian calendar day ("2026-12-06") in milliseconds. */
const istDayStart = (day) => Date.parse(`${day}T00:00:00+05:30`)

/**
 * The query string for GET /api/records. Dates are whole Indian days and
 * both ends are included; the backend's "to" is exclusive.
 */
export function searchQuery(filters, page = 0) {
  const q = new URLSearchParams()
  for (const k of ['caseRef', 'profileId', 'result']) {
    if (clean(filters[k])) q.set(k, clean(filters[k]))
  }
  const from = istDayStart(filters.from)
  const to = istDayStart(filters.to)
  if (!Number.isNaN(from)) q.set('from', new Date(from).toISOString())
  if (!Number.isNaN(to)) q.set('to', new Date(to + DAY_MS).toISOString())
  q.set('page', page)
  q.set('size', PAGE_SIZE)
  return q.toString()
}

/** Adds a page. A test sent in the meantime shifts the pages, so drop repeats. */
export function appendPage(items, more) {
  const seen = new Set(items.map((i) => i.rootRecordId))
  return [...items, ...more.filter((i) => !seen.has(i.rootRecordId))]
}

/** The form's starting values, from the newest entry. */
export function correctionForm(entry) {
  const form = { reason: '' }
  for (const [f] of FIELDS) form[f] = entry[f] ?? ''
  return form
}

/** Problems by field name ({} when the correction can be reviewed). */
export function checkCorrection(entry, form) {
  const errors = {}
  if (!clean(form.reason)) errors.reason = 'Say why you are correcting this.'
  for (const f of TYPED_FIELDS) if (!clean(form[f])) errors[f] = 'This can\'t be empty.'
  if (!changesBetween(entry, form).length) errors.form = 'Nothing has been changed yet.'
  if (form.result === 'PENDING' && clean(form.resultClass) !== clean(entry.resultClass)) {
    errors.resultClass = 'Choose a result first.'
  }
  return errors
}

/**
 * The body of POST /api/records/{id}/corrections: only what changed. Sending
 * a result marks it as entered by hand, so it goes only when it changed.
 */
export function buildCorrection(entry, form) {
  const changed = new Set(changesBetween(entry, form).map((c) => c.field))
  const body = { reason: clean(form.reason) }
  for (const f of TYPED_FIELDS) if (changed.has(f)) body[f] = clean(form[f])
  if (changed.has('result') || changed.has('resultClass')) {
    body.result = form.result
    body.resultClass = clean(form.resultClass) || null
  }
  return body
}

const TITLES = { TEST: 'Test sent', ANALYSIS: 'Analysed later', CORRECTION: 'Corrected' }

/** Entries (oldest first) as timeline rows with what each one changed. */
export function timeline(entries) {
  const byId = new Map(entries.map((e) => [e.recordId, e]))
  return entries.map((entry) => {
    const before = byId.get(entry.amendsRecordId)
    return {
      entry,
      title: TITLES[entry.entryType] ?? entry.entryType,
      // The retry worker adds ANALYSIS entries under the operator's id; nobody did it by hand.
      who: entry.entryType === 'ANALYSIS' ? 'Automatic' : (entry.operatorName ?? 'Unknown user'),
      changes: before ? changesBetween(before, entry) : [],
    }
  })
}
