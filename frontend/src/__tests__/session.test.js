import { describe, expect, it } from 'vitest'

import { clearSession, isValid, loadSession, msLeft, saveSession } from '../session.js'

function memoryStorage() {
  const m = new Map()
  return {
    getItem: (k) => (m.has(k) ? m.get(k) : null),
    setItem: (k, v) => m.set(k, String(v)),
    removeItem: (k) => m.delete(k),
    size: () => m.size,
  }
}

const NOW = Date.parse('2026-12-06T10:00:00Z')
const session = {
  token: 'abc',
  expiresAt: '2026-12-06T18:00:00Z',
  user: { id: 'u1', username: 'op1', fullName: 'Op One', role: 'OPERATOR' },
}

describe('session', () => {
  it('saves and loads a valid session', () => {
    const s = memoryStorage()
    saveSession(session, s)
    expect(loadSession(s, NOW)).toEqual(session)
  })

  it('drops an expired session from storage', () => {
    const s = memoryStorage()
    saveSession(session, s)
    expect(loadSession(s, Date.parse('2026-12-06T18:00:01Z'))).toBeNull()
    expect(s.size()).toBe(0)
  })

  it('drops garbage instead of crashing', () => {
    const s = memoryStorage()
    s.setItem('fdl.session', '{not json')
    expect(loadSession(s, NOW)).toBeNull()
    s.setItem('fdl.session', JSON.stringify({ token: 'x' }))
    expect(loadSession(s, NOW)).toBeNull()
  })

  it('clears on logout', () => {
    const s = memoryStorage()
    saveSession(session, s)
    clearSession(s)
    expect(loadSession(s, NOW)).toBeNull()
  })

  it('knows how long is left', () => {
    expect(msLeft(session, NOW)).toBe(8 * 3600 * 1000)
    expect(msLeft(session, Date.parse('2026-12-07T00:00:00Z'))).toBe(0)
    expect(msLeft(null, NOW)).toBe(0)
    expect(isValid(null, NOW)).toBe(false)
  })
})
