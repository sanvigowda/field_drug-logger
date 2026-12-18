// The outbox: finished tests kept on the phone until the server has them.
// Every submit goes through it, with or without signal, so a connection that
// drops halfway never loses a test.
//
// A test is never saved twice: it carries its own id (clientTestId), and the
// server answers a repeat with the record it already has.
//
// An item: { id, userId, userName, draft, createdAt, state: 'waiting' |
// 'refused', attempts, lastTriedAt, lastError }

import { api } from '../api.js'
import { dbAll, dbDelete, dbGet, dbPut } from '../db.js'
import { buildTestData } from '../newtest/logic.js'
import { loadSession } from '../session.js'

export const OUTBOX_EVENT = 'fdl:outbox'
const UPLOAD_TIMEOUT_MS = 3 * 60 * 1000
const REFUSED = [400, 403, 409, 413, 415, 422]

/** Tests uploaded since the app was opened, newest first: [{ userId, caseRef, recordId }]. */
export const recentlySent = []

const changed = () => window.dispatchEvent(new Event(OUTBOX_EVENT))

/**
 * What a failed upload means:
 *   'stop'     no connection, or the login ended: the other tests would fail too
 *   'refused'  the server won't accept this test as it is: a person must look at it
 *   'retry'    a server problem: try this one again later
 */
export function failureKind(status) {
  if (status === 0 || status === 401) return 'stop'
  return REFUSED.includes(status) ? 'refused' : 'retry'
}

/** Wait 30 s, 1, 2, 4, 8 minutes... (at most 10) between automatic attempts. */
export function isDue(item, nowMs) {
  if (!item.lastTriedAt) return true
  const wait = Math.min(30000 * 2 ** Math.max(0, item.attempts - 1), 10 * 60 * 1000)
  const since = nowMs - item.lastTriedAt
  return since < 0 || since >= wait
}

export function newItem(draft, user, nowMs = Date.now()) {
  return {
    id: draft.testId, userId: user.id, userName: user.fullName, draft,
    createdAt: nowMs, state: 'waiting', attempts: 0, lastTriedAt: null, lastError: null,
  }
}

function clientInfo() {
  return {
    app: 'fdl-web',
    userAgent: navigator.userAgent,
    language: navigator.language,
    timeZone: Intl.DateTimeFormat().resolvedOptions().timeZone,
    screen: `${window.screen.width}x${window.screen.height}`,
  }
}

async function send({ draft }) {
  const form = new FormData()
  const ext = { 'image/png': 'png', 'image/webp': 'webp' }[draft.photoType] ?? 'jpg'
  form.append('photo', draft.photo, `photo.${ext}`)
  form.append('data', new Blob([JSON.stringify(buildTestData(draft, Date.now(), clientInfo()))],
    { type: 'application/json' }))
  return api('/api/tests', { form, signal: AbortSignal.timeout(UPLOAD_TIMEOUT_MS) })
}

/** One sender per test, across tabs. With `wait` false, skips a test that is being sent already. */
function withLock(id, wait, action) {
  if (!navigator.locks) return action()
  return navigator.locks.request(`fdl-upload-${id}`, { ifAvailable: !wait }, (lock) => (lock ? action() : undefined))
}

/** Sends one test. Returns { sent: record } or { failed: kind, message }. */
async function attempt(item) {
  try {
    const record = await send(item)
    await dbDelete('outbox', item.id).catch(() => {})
    recentlySent.unshift({ userId: item.userId, caseRef: item.draft.caseRef, recordId: record.recordId })
    return { sent: record }
  } catch (e) {
    const status = e.status ?? 0
    return { failed: failureKind(status), message: e.message }
  }
}

const afterFailure = (item, r) => ({
  ...item,
  state: r.failed === 'refused' ? 'refused' : 'waiting',
  attempts: item.attempts + 1,
  lastTriedAt: Date.now(),
  lastError: r.message,
})

/**
 * The Submit button. Saves the test on the phone first, then tries to send it.
 * Returns { sent: record }, { saved: true } (it will be sent later), or
 * { error } when the operator has to change something or stay on the screen.
 */
export async function submitTest(draft, user) {
  const item = newItem(draft, user)
  return withLock(item.id, true, async () => {
    let stored = true
    try {
      await dbPut('outbox', item)
      navigator.storage?.persist?.().catch(() => {}) // ask the browser not to clear it
    } catch {
      stored = false
    }
    changed()
    const r = navigator.onLine === false && stored
      ? { failed: 'stop', message: 'No connection to the server.' }
      : await attempt(item)
    try {
      if (r.sent) return r
      if (r.failed === 'refused') {
        // Back to the operator, who is still looking at it.
        if (stored) await dbDelete('outbox', item.id)
        return { error: r.message }
      }
      if (!stored) {
        return { error: `${r.message} This browser can't keep the test on the phone, so stay on this screen and try again.` }
      }
      await dbPut('outbox', afterFailure(item, r))
      return { saved: true }
    } finally {
      changed()
    }
  })
}

let running = false

/** Sends this user's waiting tests, oldest first. `now` ignores the waiting times. */
export async function sendWaiting(userId, { now = false } = {}) {
  if (running || navigator.onLine === false) return
  running = true
  try {
    const items = (await dbAll('outbox'))
      .filter((i) => i.userId === userId && i.state === 'waiting' && (now || isDue(i, Date.now())))
      .sort((a, b) => a.createdAt - b.createdAt)
    for (const { id } of items) {
      // The server takes the operator from the login, so only send your own.
      if (loadSession()?.user.id !== userId) return
      const r = await withLock(id, false, async () => {
        const item = await dbGet('outbox', id)
        if (!item || item.state !== 'waiting') return undefined
        const result = await attempt(item)
        if (!result.sent) await dbPut('outbox', afterFailure(item, result))
        changed()
        return result
      })
      if (r?.failed === 'stop') return
    }
  } catch {
    // storage unavailable: nothing to send
  } finally {
    running = false
  }
}

/**
 * Puts a refused test back into the new-test steps so it can be fixed.
 * Returns an error message, or null when it is ready to open.
 */
export async function reopenRefused(item) {
  const key = `draft-${item.userId}`
  const open = await dbGet('drafts', key)
  if (open?.profile && open.testId !== item.id) {
    return 'You have another test in progress. Finish or discard it first.'
  }
  await dbPut('drafts', { ...item.draft, step: 'review' }, key)
  await dbDelete('outbox', item.id)
  changed()
  return null
}

export async function deleteRefused(item) {
  await dbDelete('outbox', item.id)
  changed()
}
