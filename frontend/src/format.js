// The database and API use UTC; people read Indian time (decision 21).

const IST = 'Asia/Kolkata'

const dateTime = new Intl.DateTimeFormat('en-IN', {
  timeZone: IST, day: '2-digit', month: 'short', year: 'numeric',
  hour: '2-digit', minute: '2-digit', hour12: false,
})
const time = new Intl.DateTimeFormat('en-IN', {
  timeZone: IST, hour: '2-digit', minute: '2-digit', hour12: false,
})

/** "06 Dec 2026, 15:30" in IST, or "—" for nothing. */
export function formatDateTime(value) {
  if (!value) return '—'
  const d = new Date(value)
  return Number.isNaN(d.getTime()) ? '—' : dateTime.format(d)
}

/** "15:30" in IST. */
export function formatTime(value) {
  if (!value) return '—'
  const d = new Date(value)
  return Number.isNaN(d.getTime()) ? '—' : time.format(d)
}

/** 95 → "1:35", 3600 → "60:00". For the reagent timer. */
export function formatSeconds(totalSeconds) {
  const s = Math.max(0, Math.floor(totalSeconds))
  return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`
}

export const ROLE_LABELS = { OPERATOR: 'Operator', SUPERVISOR: 'Supervisor', ADMIN: 'Admin' }
