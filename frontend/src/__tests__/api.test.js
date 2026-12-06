import { describe, expect, it } from 'vitest'

import { ApiError, errorMessage } from '../api.js'

describe('errorMessage', () => {
  it('uses the login error text', () => {
    expect(errorMessage(401, { error: 'Invalid username or password' })).toBe('Invalid username or password')
  })

  it('uses a ProblemDetail detail, then title', () => {
    expect(errorMessage(400, { title: 'Bad Request', detail: 'kitBatchNo is required' })).toBe('kitBatchNo is required')
    expect(errorMessage(409, { title: 'Conflict' })).toBe('Conflict')
  })

  it('falls back to a plain message', () => {
    expect(errorMessage(403, null)).toBe("You don't have permission to do that.")
    expect(errorMessage(502, '')).toMatch(/server had a problem/)
    expect(errorMessage(418, {})).toBe('Request failed (HTTP 418).')
  })

  it('marks no-connection errors as offline', () => {
    expect(new ApiError(0, 'x').offline).toBe(true)
    expect(new ApiError(500, 'x').offline).toBe(false)
  })
})
