// The login session kept on this phone: { token, expiresAt, user }.
//
// Stored in localStorage (not sessionStorage) so a login survives the app
// being closed or killed by the phone during a shift. Offline mode needs that:
// with no signal you can't log in again, but you can still run tests (see
// decision 42). It is removed on logout and as soon as it expires.

const KEY = 'fdl.session'

/** The saved session, or null if there is none or it has expired. */
export function loadSession(storage = globalThis.localStorage, now = Date.now()) {
  let s
  try {
    s = JSON.parse(storage.getItem(KEY))
  } catch {
    s = null
  }
  if (!isValid(s, now)) {
    storage.removeItem(KEY)
    return null
  }
  return s
}

export function saveSession(session, storage = globalThis.localStorage) {
  storage.setItem(KEY, JSON.stringify(session))
}

export function clearSession(storage = globalThis.localStorage) {
  storage.removeItem(KEY)
}

export function isValid(s, now = Date.now()) {
  return Boolean(
    s && typeof s.token === 'string' && s.user && s.expiresAt
      && Date.parse(s.expiresAt) > now,
  )
}

/** Milliseconds until the session ends (0 if it already has). */
export function msLeft(s, now = Date.now()) {
  return s ? Math.max(0, Date.parse(s.expiresAt) - now) : 0
}
