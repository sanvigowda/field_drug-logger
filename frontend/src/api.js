// Every call to the backend goes through api(). It adds the login token,
// turns error replies into a readable message, and tells the app when the
// server says the login is no longer valid.

import { clearSession, loadSession } from './session.js'

export const LOGGED_OUT_EVENT = 'fdl:logged-out'

export class ApiError extends Error {
  constructor(status, message, body = null) {
    super(message)
    this.status = status // 0 = no connection
    this.body = body
  }

  get offline() {
    return this.status === 0
  }
}

/**
 * The backend replies with { error } (login), a Spring ProblemDetail
 * ({ title, detail }) or nothing. Pick the most useful text.
 */
export function errorMessage(status, body) {
  if (body && typeof body === 'object') {
    if (typeof body.error === 'string' && body.error) return body.error
    if (typeof body.detail === 'string' && body.detail) return body.detail
    if (typeof body.title === 'string' && body.title) return body.title
  }
  if (status === 401) return 'Please log in again.'
  if (status === 403) return "You don't have permission to do that."
  if (status === 404) return 'Not found.'
  if (status >= 500) return 'The server had a problem. Try again in a moment.'
  return `Request failed (HTTP ${status}).`
}

/**
 * @param {string} path  e.g. '/api/auth/me'
 * @param {object} opts  method, json (a body to send as JSON), form (FormData),
 *                       auth (default true), signal, raw (return the Response)
 */
export async function api(path, { method, json, form, auth = true, signal, raw = false } = {}) {
  const headers = {}
  let body
  if (json !== undefined) {
    headers['Content-Type'] = 'application/json'
    body = JSON.stringify(json)
  } else if (form) {
    body = form // the browser sets the multipart boundary itself
  }
  const session = auth ? loadSession() : null
  if (session) headers.Authorization = `Bearer ${session.token}`

  let res
  try {
    res = await fetch(path, { method: method ?? (body ? 'POST' : 'GET'), headers, body, signal })
  } catch (e) {
    if (e.name === 'AbortError') throw e
    throw new ApiError(0, 'No connection to the server.')
  }

  if (res.status === 401 && session) {
    clearSession()
    window.dispatchEvent(new Event(LOGGED_OUT_EVENT))
  }
  if (!res.ok) {
    const data = await readBody(res)
    throw new ApiError(res.status, errorMessage(res.status, data), data)
  }
  if (raw) return res
  return readBody(res)
}

async function readBody(res) {
  if (res.status === 204) return null
  const text = await res.text()
  if (!text) return null
  try {
    return JSON.parse(text)
  } catch {
    return text
  }
}
