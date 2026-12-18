// The rules of the new-test steps, as plain functions so they can be unit tested.

export const MAX_PHOTO_BYTES = 15 * 1024 * 1024
export const MANUAL_RESULTS = ['POSITIVE', 'NEGATIVE', 'INCONCLUSIVE', 'INVALID']
export const SAMPLE_MATRICES = [
  'powder', 'crystals', 'tablet', 'capsule', 'liquid', 'plant material', 'resin',
  'residue / swab', 'blotter paper', 'urine', 'oral fluid',
]

/** The steps of a test, by profile mode. */
export function stepsFor(mode) {
  if (mode === 'INSTRUMENT') return ['kit', 'details', 'test', 'manual', 'review']
  if (mode === 'STRIP') return ['kit', 'details', 'test', 'box', 'review']
  return ['kit', 'details', 'test', 'review']
}

export const STEP_TITLES = {
  kit: 'Kit', details: 'Details', test: 'Test', box: 'Strip', manual: 'Result', review: 'Submit',
}

/** COLOUR and STRIP kits have a reagent timer; INSTRUMENT ones don't. */
export function hasTimer(profile) {
  return profile?.mode !== 'INSTRUMENT'
}

/**
 * Where the reagent timer is.
 *   idle: "Reagent added" not pressed yet
 *   wait: too early, the colour is still developing (secondsToOpen)
 *   read: inside the read window (secondsLeft, null if there is no end)
 *   late: past the window (secondsOver); a photo is allowed but will be INCONCLUSIVE (TIMING)
 */
export function timerState(window, startMs, nowMs) {
  if (startMs == null) return { phase: 'idle', elapsed: 0 }
  const elapsed = Math.max(0, (nowMs - startMs) / 1000)
  if (!window) return { phase: 'read', elapsed, secondsLeft: null }
  if (elapsed < window.min) return { phase: 'wait', elapsed, secondsToOpen: window.min - elapsed }
  if (elapsed <= window.max) return { phase: 'read', elapsed, secondsLeft: window.max - elapsed }
  return { phase: 'late', elapsed, secondsOver: elapsed - window.max }
}

/** JPEG, PNG or WebP from the first bytes (what the backend accepts), else null. */
export function sniffImageType(bytes) {
  const b = bytes
  if (b.length >= 3 && b[0] === 0xff && b[1] === 0xd8 && b[2] === 0xff) return 'image/jpeg'
  if (b.length >= 4 && b[0] === 0x89 && b[1] === 0x50 && b[2] === 0x4e && b[3] === 0x47) return 'image/png'
  if (b.length >= 12 && String.fromCharCode(...b.slice(0, 4)) === 'RIFF'
      && String.fromCharCode(...b.slice(8, 12)) === 'WEBP') return 'image/webp'
  return null
}

const EARLY_TOLERANCE_MS = 2000
const FUTURE_TOLERANCE_MS = 5000

/**
 * When was the photo taken, and may it be used? The phone stamps the file
 * with the time the camera saved it. A photo older than "Reagent added" (or
 * the start of an instrument test) was picked from the gallery: refused.
 * Returns { ok: true, captureMs } or { ok: false, error }.
 */
export function checkPhotoTime({ lastModified, notBeforeMs, nowMs }) {
  let taken = lastModified
  if (!taken || taken > nowMs + FUTURE_TOLERANCE_MS) taken = nowMs // unknown or odd: use "now"
  if (notBeforeMs != null && taken < notBeforeMs - EARLY_TOLERANCE_MS) {
    return {
      ok: false,
      error: 'This photo was taken before the test started (from the gallery?). Take a new photo with the camera.',
    }
  }
  const captureMs = notBeforeMs != null ? Math.max(taken, notBeforeMs) : taken
  return { ok: true, captureMs: Math.min(captureMs, nowMs) }
}

/** Is the photo file acceptable? Returns an error message or null. */
export function checkPhotoFile({ size, sniffedType }) {
  if (!sniffedType) {
    return 'This photo format isn\'t supported. Use JPEG (on iPhone: Settings → Camera → Formats → Most Compatible).'
  }
  if (size > MAX_PHOTO_BYTES) return 'The photo is larger than 15 MB. Use a lower camera resolution.'
  return null
}

const MIN_BOX = 0.02
const round4 = (v) => Math.round(v * 10000) / 10000
const clamp01 = (v) => Math.min(1, Math.max(0, v))

/**
 * The strip box from two corners of a drag, as fractions of the photo
 * (what the backend's roiHint expects). null if the box is too small.
 */
export function boxFromDrag(a, b) {
  const x0 = clamp01(Math.min(a.x, b.x))
  const y0 = clamp01(Math.min(a.y, b.y))
  const x1 = clamp01(Math.max(a.x, b.x))
  const y1 = clamp01(Math.max(a.y, b.y))
  if (x1 - x0 < MIN_BOX || y1 - y0 < MIN_BOX) return null
  return { x: round4(x0), y: round4(y0), w: round4(x1 - x0), h: round4(y1 - y0) }
}

/** Keep the best GPS fix: more accurate, or the old one is over 2 minutes stale. */
export function betterFix(current, next) {
  if (!current) return next
  if (next.accuracy <= current.accuracy) return next
  if (next.at - current.at > 2 * 60 * 1000) return next
  return current
}

/** Today's date in UTC, "YYYY-MM-DD": the backend checks kit expiry against it. */
export function todayUtc(nowMs = Date.now()) {
  return new Date(nowMs).toISOString().slice(0, 10)
}

/** Problems with the typed details, by field name ({} when all is well). */
export function checkDetails(d, nowMs = Date.now()) {
  const errors = {}
  for (const [field, label] of [['caseRef', 'Case reference'], ['sampleId', 'Sample ID'],
    ['sampleMatrix', 'Sample type'], ['kitBatchNo', 'Kit batch number']]) {
    if (!d[field] || !String(d[field]).trim()) errors[field] = `${label} is required.`
  }
  if (!d.kitExpiryDate) errors.kitExpiryDate = 'Kit expiry date is required.'
  else if (d.kitExpiryDate < todayUtc(nowMs)) errors.kitExpiryDate = 'This kit has expired. Use an in-date kit.'
  return errors
}

/** The "data" part of POST /api/tests (TestSubmissionService.NewTest). */
export function buildTestData(draft, sentAtMs, client = {}) {
  const p = draft.profile
  return {
    profileId: p.profileId,
    kitBatchNo: draft.kitBatchNo.trim(),
    kitExpiryDate: draft.kitExpiryDate,
    caseRef: draft.caseRef.trim(),
    sampleId: draft.sampleId.trim(),
    sampleMatrix: draft.sampleMatrix.trim(),
    tReagentAdded: draft.tReagentAdded ?? null,
    captureTimestamp: draft.captureTimestamp,
    deviceSentAt: new Date(sentAtMs).toISOString(),
    gpsLat: draft.gps?.lat ?? null,
    gpsLng: draft.gps?.lng ?? null,
    gpsAccuracyM: draft.gps ? Math.round(draft.gps.accuracy * 10) / 10 : null,
    deviceInfo: { ...client, profileVersionSeen: p.version, gps: draft.gps ? 'fix' : (draft.gpsProblem ?? 'none') },
    roiHint: p.mode === 'STRIP' ? draft.roiHint : null,
    clientTestId: draft.testId,
    manualResult: p.mode === 'INSTRUMENT' ? draft.manualResult : null,
    manualClass: p.mode === 'INSTRUMENT' ? (draft.manualClass?.trim() || null) : null,
  }
}

/** Is everything needed to submit present? Returns a list of what's missing. */
export function missingForSubmit(draft) {
  const p = draft.profile
  const missing = []
  if (!p) return ['kit']
  // The kit had to be in date when it was used, not when this is sent.
  const testedMs = draft.captureTimestamp ? Date.parse(draft.captureTimestamp) : Date.now()
  if (Object.keys(checkDetails(draft, testedMs)).length) missing.push('details')
  if (hasTimer(p) && !draft.tReagentAdded) missing.push('reagent timer')
  if (!draft.photo || !draft.captureTimestamp) missing.push('photo')
  if (p.mode === 'STRIP' && !draft.roiHint) missing.push('strip box')
  if (p.mode === 'INSTRUMENT' && !MANUAL_RESULTS.includes(draft.manualResult)) missing.push('result')
  return missing
}
