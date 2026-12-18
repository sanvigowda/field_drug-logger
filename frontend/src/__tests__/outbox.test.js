import { describe, expect, it } from 'vitest'

import { failureKind, isDue, newItem } from '../outbox/outbox.js'

describe('outbox', () => {
  it('knows which failures need a person, which need time, and which stop the queue', () => {
    expect([0, 401].map(failureKind)).toEqual(['stop', 'stop'])
    expect([400, 409, 413, 422].map(failureKind)).toEqual(Array(4).fill('refused'))
    expect([404, 408, 429, 500, 502, 503].map(failureKind)).toEqual(Array(6).fill('retry'))
  })

  it('waits longer after each failed attempt, at most 10 minutes', () => {
    const T = 1_000_000_000
    const tried = (attempts) => ({ attempts, lastTriedAt: T })
    expect(isDue({ attempts: 0, lastTriedAt: null }, T)).toBe(true)
    expect(isDue(tried(1), T + 29_000)).toBe(false)
    expect(isDue(tried(1), T + 30_000)).toBe(true)
    expect(isDue(tried(3), T + 119_000)).toBe(false)
    expect(isDue(tried(3), T + 120_000)).toBe(true)
    expect(isDue(tried(50), T + 600_000)).toBe(true)
    expect(isDue(tried(1), T - 5_000)).toBe(true) // the phone's clock was set back
  })

  it('keeps the test under its own id, with the operator who did it', () => {
    const item = newItem({ testId: 't1', caseRef: 'C' }, { id: 'u1', fullName: 'Op' }, 5)
    expect(item).toMatchObject({ id: 't1', userId: 'u1', userName: 'Op', state: 'waiting', attempts: 0, createdAt: 5 })
  })
})
