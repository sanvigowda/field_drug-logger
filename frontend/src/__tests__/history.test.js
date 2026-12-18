import { describe, expect, it } from 'vitest'

import {
  appendPage, buildCorrection, changesBetween, checkCorrection, correctionForm, searchQuery, timeline,
} from '../history/logic.js'

const entry = {
  recordId: 'a', rootRecordId: 'a', entryType: 'TEST', amendsRecordId: null, operatorName: 'Op One',
  caseRef: 'FIR 1/2026', sampleId: 'S1', sampleMatrix: 'powder', kitBatchNo: 'B1',
  kitExpiryDate: '2027-01-31', result: 'POSITIVE', resultClass: null,
}

describe('search', () => {
  it('turns whole Indian days into UTC, including the last day', () => {
    const q = new URLSearchParams(searchQuery({ from: '2026-12-06', to: '2026-12-06' }))
    expect(q.get('from')).toBe('2026-12-05T18:30:00.000Z')
    expect(q.get('to')).toBe('2026-12-06T18:30:00.000Z')
  })

  it('leaves out empty and broken filters and escapes text', () => {
    expect(searchQuery({ caseRef: ' A&B/1 ', result: '', from: 'nonsense' }, 2))
      .toBe('caseRef=A%26B%2F1&page=2&size=20')
  })

  it('drops a test repeated on the next page', () => {
    const t = (id) => ({ rootRecordId: id })
    expect(appendPage([t(1), t(2)], [t(2), t(3)])).toEqual([t(1), t(2), t(3)])
  })
})

describe('corrections', () => {
  it('needs a reason, a change and no emptied fields', () => {
    const form = correctionForm(entry)
    expect(Object.keys(checkCorrection(entry, form)).sort()).toEqual(['form', 'reason'])
    expect(checkCorrection(entry, { ...form, reason: 'x', caseRef: ' ' })).toHaveProperty('caseRef')
    expect(checkCorrection(entry, { ...form, reason: 'x', caseRef: ' FIR 1/2026 ' })).toHaveProperty('form')
    expect(checkCorrection(entry, { ...form, reason: 'x', caseRef: 'FIR 2/2026' })).toEqual({})
  })

  it('sends only what changed, never an untouched result', () => {
    const form = { ...correctionForm(entry), reason: ' typo ', sampleId: ' S2 ' }
    expect(buildCorrection(entry, form)).toEqual({ reason: 'typo', sampleId: 'S2' })
  })

  it('sends result and details together', () => {
    const was = { ...entry, resultClass: 'MOR' }
    const negative = { ...correctionForm(was), reason: 'lab', result: 'NEGATIVE', resultClass: '' }
    expect(buildCorrection(was, negative)).toEqual({ reason: 'lab', result: 'NEGATIVE', resultClass: null })
    const details = { ...correctionForm(was), reason: 'lab', resultClass: 'THC' }
    expect(buildCorrection(was, details)).toEqual({ reason: 'lab', result: 'POSITIVE', resultClass: 'THC' })
  })

  it('refuses details on a result that is still pending', () => {
    const was = { ...entry, result: 'PENDING' }
    expect(checkCorrection(was, { ...correctionForm(was), reason: 'x', resultClass: 'THC' }))
      .toHaveProperty('resultClass')
  })
})

describe('timeline', () => {
  it('shows who did what and what changed', () => {
    const pending = { ...entry, result: 'PENDING' }
    const analysed = { ...entry, recordId: 'b', entryType: 'ANALYSIS', amendsRecordId: 'a' }
    const fixed = {
      ...analysed, recordId: 'c', entryType: 'CORRECTION', amendsRecordId: 'b', operatorName: 'Sup', caseRef: 'FIR 2/2026',
    }
    const rows = timeline([pending, analysed, fixed])
    expect(rows.map((r) => [r.title, r.who]))
      .toEqual([['Test sent', 'Op One'], ['Analysed later', 'Automatic'], ['Corrected', 'Sup']])
    expect(rows[0].changes).toEqual([])
    expect(rows[1].changes).toEqual([{ field: 'result', label: 'Result', from: 'PENDING', to: 'POSITIVE' }])
    expect(rows[2].changes)
      .toEqual([{ field: 'caseRef', label: 'Case reference', from: 'FIR 1/2026', to: 'FIR 2/2026' }])
    expect(changesBetween(entry, entry)).toEqual([])
  })
})
