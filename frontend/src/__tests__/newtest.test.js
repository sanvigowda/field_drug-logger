import { describe, expect, it } from 'vitest'

import {
  betterFix, boxFromDrag, buildTestData, checkDetails, checkPhotoFile, checkPhotoTime,
  missingForSubmit, sniffImageType, stepsFor, timerState, todayUtc,
} from '../newtest/logic.js'

const T0 = Date.parse('2026-12-06T10:00:00Z')

describe('timer', () => {
  const window = { min: 10, max: 90 }

  it('goes idle → wait → read → late', () => {
    expect(timerState(window, null, T0).phase).toBe('idle')
    expect(timerState(window, T0, T0 + 4000)).toMatchObject({ phase: 'wait', secondsToOpen: 6 })
    expect(timerState(window, T0, T0 + 10000)).toMatchObject({ phase: 'read', secondsLeft: 80 })
    expect(timerState(window, T0, T0 + 90000)).toMatchObject({ phase: 'read', secondsLeft: 0 })
    expect(timerState(window, T0, T0 + 95000)).toMatchObject({ phase: 'late', secondsOver: 5 })
  })

  it('has no end without a window', () => {
    expect(timerState(null, T0, T0 + 5000)).toMatchObject({ phase: 'read', secondsLeft: null })
  })
})

describe('photo checks', () => {
  it('recognises JPEG, PNG, WebP and refuses others (e.g. HEIC)', () => {
    expect(sniffImageType([0xff, 0xd8, 0xff, 0xe0])).toBe('image/jpeg')
    expect(sniffImageType([0x89, 0x50, 0x4e, 0x47, 0x0d])).toBe('image/png')
    const webp = [...'RIFF'].map((c) => c.charCodeAt(0)).concat([0, 0, 0, 0], [...'WEBP'].map((c) => c.charCodeAt(0)))
    expect(sniffImageType(webp)).toBe('image/webp')
    const heic = [0, 0, 0, 0x18, ...[...'ftypheic'].map((c) => c.charCodeAt(0))]
    expect(sniffImageType(heic)).toBeNull()
    expect(checkPhotoFile({ size: 100, sniffedType: null })).toMatch(/isn't supported/)
    expect(checkPhotoFile({ size: 16 * 1024 * 1024, sniffedType: 'image/jpeg' })).toMatch(/15 MB/)
    expect(checkPhotoFile({ size: 100, sniffedType: 'image/jpeg' })).toBeNull()
  })

  it('refuses a photo older than "Reagent added" (gallery)', () => {
    const r = checkPhotoTime({ lastModified: T0 - 60000, notBeforeMs: T0, nowMs: T0 + 30000 })
    expect(r.ok).toBe(false)
  })

  it('uses the camera file time, never before the reagent or after now', () => {
    expect(checkPhotoTime({ lastModified: T0 + 20000, notBeforeMs: T0, nowMs: T0 + 30000 }))
      .toEqual({ ok: true, captureMs: T0 + 20000 })
    expect(checkPhotoTime({ lastModified: T0 - 1000, notBeforeMs: T0, nowMs: T0 + 30000 }))
      .toEqual({ ok: true, captureMs: T0 })
    expect(checkPhotoTime({ lastModified: 0, notBeforeMs: T0, nowMs: T0 + 30000 }))
      .toEqual({ ok: true, captureMs: T0 + 30000 })
    expect(checkPhotoTime({ lastModified: T0 + 3000, notBeforeMs: T0, nowMs: T0 + 1000 }))
      .toEqual({ ok: true, captureMs: T0 + 1000 })
  })
})

describe('strip box', () => {
  it('normalises any drag direction and clamps to the photo', () => {
    expect(boxFromDrag({ x: 0.6, y: 0.7 }, { x: 0.4, y: 0.5 })).toEqual({ x: 0.4, y: 0.5, w: 0.2, h: 0.2 })
    expect(boxFromDrag({ x: -0.1, y: 0.2 }, { x: 0.3, y: 1.4 })).toEqual({ x: 0, y: 0.2, w: 0.3, h: 0.8 })
  })

  it('ignores a tap (too small)', () => {
    expect(boxFromDrag({ x: 0.5, y: 0.5 }, { x: 0.505, y: 0.6 })).toBeNull()
  })
})

describe('GPS', () => {
  it('keeps the more accurate fix unless it is stale', () => {
    const a = { lat: 1, lng: 1, accuracy: 10, at: T0 }
    expect(betterFix(null, a)).toBe(a)
    expect(betterFix(a, { ...a, accuracy: 5 }).accuracy).toBe(5)
    expect(betterFix(a, { ...a, accuracy: 50, at: T0 + 1000 })).toBe(a)
    expect(betterFix(a, { ...a, accuracy: 50, at: T0 + 3 * 60 * 1000 }).accuracy).toBe(50)
  })
})

const colour = { profileId: 'DEMO-COLOUR', version: 1, mode: 'COLOUR' }
const details = {
  caseRef: ' FIR 1/2026 ', sampleId: 'S1', sampleMatrix: 'powder', kitBatchNo: 'B1', kitExpiryDate: '2027-01-31',
}

describe('details', () => {
  it('needs every field and an in-date kit (UTC date, like the backend)', () => {
    expect(checkDetails(details, T0)).toEqual({})
    expect(Object.keys(checkDetails({}, T0)).sort())
      .toEqual(['caseRef', 'kitBatchNo', 'kitExpiryDate', 'sampleId', 'sampleMatrix'])
    expect(checkDetails({ ...details, kitExpiryDate: '2026-12-05' }, T0).kitExpiryDate).toMatch(/expired/)
    expect(checkDetails({ ...details, kitExpiryDate: '2026-12-06' }, T0)).toEqual({})
    // 02:00 IST on 7 Dec is still 6 Dec in UTC
    expect(todayUtc(Date.parse('2026-12-06T20:30:00Z'))).toBe('2026-12-06')
  })
})

describe('submission', () => {
  const draft = {
    testId: 'test-1', profile: colour, ...details,
    tReagentAdded: '2026-12-06T10:00:00.000Z', captureTimestamp: '2026-12-06T10:00:30.000Z',
    photo: {}, gps: { lat: 12.97, lng: 77.59, accuracy: 8.26, at: T0 },
    roiHint: { x: 0.1, y: 0.1, w: 0.2, h: 0.2 },
  }

  it('builds the data part the backend expects', () => {
    const d = buildTestData(draft, T0 + 40000, { app: 'fdl-web' })
    expect(d).toMatchObject({
      profileId: 'DEMO-COLOUR', caseRef: 'FIR 1/2026', deviceSentAt: '2026-12-06T10:00:40.000Z',
      gpsLat: 12.97, gpsLng: 77.59, gpsAccuracyM: 8.3,
      roiHint: null, manualResult: null, clientTestId: 'test-1',
    })
    expect(d.deviceInfo).toMatchObject({ app: 'fdl-web', gps: 'fix' })
  })

  it('sends the strip box only for strips, the manual result only for instruments', () => {
    expect(buildTestData({ ...draft, profile: { ...colour, mode: 'STRIP' } }, T0).roiHint).toEqual(draft.roiHint)
    const inst = buildTestData({ ...draft, profile: { ...colour, mode: 'INSTRUMENT' }, manualResult: 'NEGATIVE', manualClass: ' ' }, T0)
    expect(inst).toMatchObject({ manualResult: 'NEGATIVE', manualClass: null })
  })

  it('sends no position when there is no fix, and says why', () => {
    const d = buildTestData({ ...draft, gps: null, gpsProblem: 'denied' }, T0)
    expect(d).toMatchObject({ gpsLat: null, gpsLng: null, gpsAccuracyM: null })
    expect(d.deviceInfo.gps).toBe('denied')
  })

  it('lists what is still missing', () => {
    expect(missingForSubmit(draft)).toEqual([])
    // In date when used, even if it is sent after the kit expired.
    const old = { ...draft, kitExpiryDate: '2020-01-31', captureTimestamp: '2020-01-15T10:00:00.000Z' }
    expect(missingForSubmit(old)).toEqual([])
    expect(missingForSubmit({ ...draft, photo: null })).toEqual(['photo'])
    expect(missingForSubmit({ ...draft, profile: { ...colour, mode: 'STRIP' }, roiHint: null })).toEqual(['strip box'])
    expect(missingForSubmit({ ...draft, tReagentAdded: null })).toEqual(['reagent timer'])
    expect(stepsFor('STRIP')).toContain('box')
    expect(stepsFor('INSTRUMENT')).toEqual(['kit', 'details', 'test', 'manual', 'review'])
  })
})
