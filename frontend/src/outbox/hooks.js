import { useEffect, useState } from 'react'

import { dbAll } from '../db.js'
import { refreshKits } from '../newtest/kits.js'
import { OUTBOX_EVENT, sendWaiting } from './outbox.js'

/** Every test still on this phone (all users), kept up to date. */
export function useOutbox() {
  const [items, setItems] = useState([])
  useEffect(() => {
    let alive = true
    const load = () => dbAll('outbox')
      .then((all) => alive && setItems(all.sort((a, b) => a.createdAt - b.createdAt)))
      .catch(() => {})
    load()
    window.addEventListener(OUTBOX_EVENT, load)
    return () => {
      alive = false
      window.removeEventListener(OUTBOX_EVENT, load)
    }
  }, [])
  return items
}

/** While logged in: sends waiting tests and keeps the kit list ready for offline use. */
export function useOutboxSender(userId) {
  useEffect(() => {
    if (!userId) return undefined
    const start = () => {
      refreshKits().catch(() => {})
      sendWaiting(userId, { now: true })
    }
    const check = () => {
      if (document.visibilityState === 'visible') sendWaiting(userId)
    }
    start()
    const t = setInterval(check, 15000)
    window.addEventListener('online', start)
    document.addEventListener('visibilitychange', check)
    return () => {
      clearInterval(t)
      window.removeEventListener('online', start)
      document.removeEventListener('visibilitychange', check)
    }
  }, [userId])
}
