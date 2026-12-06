import { describe, expect, it } from 'vitest'

import { formatDateTime, formatSeconds, formatTime } from '../format.js'

describe('format', () => {
  it('shows UTC times in IST (+5:30)', () => {
    expect(formatTime('2026-12-06T10:00:00Z')).toBe('15:30')
    expect(formatDateTime('2026-12-06T20:00:00Z')).toMatch(/07 Dec 2026.*01:30/)
  })

  it('handles missing or bad values', () => {
    expect(formatDateTime(null)).toBe('—')
    expect(formatTime('nonsense')).toBe('—')
  })

  it('formats timer seconds', () => {
    expect(formatSeconds(0)).toBe('0:00')
    expect(formatSeconds(95.7)).toBe('1:35')
    expect(formatSeconds(3600)).toBe('60:00')
    expect(formatSeconds(-3)).toBe('0:00')
  })
})
