import { describe, expect, it } from 'vitest'

import { checkUser, compareWithLast, groupKits, parseDefinition, swatches, userChanges } from '../admin/logic.js'

describe('verify', () => {
  it('notices entries removed from the end, or replaced, since the last check', () => {
    const last = { headSeq: 10, headHash: 'aa' }
    expect(compareWithLast({ headSeq: 12, headHash: 'bb' }, last)).toBeNull()
    expect(compareWithLast({ headSeq: 10, headHash: 'aa' }, last)).toBeNull()
    expect(compareWithLast({ headSeq: 10, headHash: 'bb' }, last)).toContain('not the same')
    expect(compareWithLast({ headSeq: 7, headHash: 'bb' }, last)).toContain('removed')
    expect(compareWithLast({ headSeq: null, headHash: null }, last)).toContain('removed')
    expect(compareWithLast({ headSeq: 7, headHash: 'bb' }, null)).toBeNull()
  })
})

describe('users', () => {
  const ok = { username: 'Asha.K', fullName: 'Asha', badgeNo: '', role: 'OPERATOR', password: 'twelve-chars' }

  it('checks a new account, and the password only when one is typed on an edit', () => {
    expect(checkUser(ok, true)).toEqual({})
    expect(Object.keys(checkUser({ ...ok, username: 'a b', fullName: ' ', password: 'short' }, true)))
      .toEqual(['username', 'fullName', 'password'])
    expect(checkUser({ ...ok, password: 'é'.repeat(37) }, true).password).toBe('Too long.')
    expect(checkUser({ ...ok, password: '' }, false)).toEqual({})
  })

  it('sends only what changed; an emptied badge is sent as empty', () => {
    const before = { fullName: 'Asha', badgeNo: 'B1', role: 'OPERATOR' }
    expect(userChanges(before, { ...ok, badgeNo: 'B1', password: '' })).toEqual({})
    expect(userChanges(before, { ...ok, role: 'ADMIN', password: 'x' }))
      .toEqual({ badgeNo: '', role: 'ADMIN', password: 'x' })
    expect(userChanges({ ...before, badgeNo: null }, { ...ok, password: '' })).toEqual({})
  })
})

describe('kits', () => {
  it('groups versions by kit, kits in use first', () => {
    const v = (profileId, version, enabled) => ({ profileId, version, enabled, name: profileId })
    const g = groupKits([v('A', 1, false), v('B', 1, true), v('B', 2, false)])
    expect(g.map((k) => k.profileId)).toEqual(['B', 'A'])
    expect(g[0].versions.map((x) => x.version)).toEqual([2, 1])
    expect(g[0].current.version).toBe(1)
    expect(g[1].current).toBeNull()
  })

  it('reads a typed definition and its colours', () => {
    expect(parseDefinition('{"a": 1}')).toEqual({ value: { a: 1 } })
    expect(parseDefinition('[]').error).toContain('object')
    expect(parseDefinition('{oops').error).toContain('Not valid JSON')
    expect(swatches({ outcomes: [{ ref_hex: '#A1b2C3' }, { ref_hex: 'red' }, null] })).toHaveLength(1)
    expect(swatches({ outcomes: 'x' })).toEqual([])
  })
})
