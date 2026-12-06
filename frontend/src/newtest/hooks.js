import { useEffect, useRef, useState } from 'react'

/** The current time, updated every `ms` while `active` (frozen otherwise). */
export function useNow(active, ms = 250) {
  const [now, setNow] = useState(() => Date.now())
  useEffect(() => {
    if (!active) return undefined
    const t = setInterval(() => setNow(Date.now()), ms)
    return () => clearInterval(t)
  }, [active, ms])
  return now
}

/** Keeps the screen on while `active` (the reagent timer), where the phone supports it. */
export function useWakeLock(active) {
  useEffect(() => {
    if (!active || !('wakeLock' in navigator)) return undefined
    let lock = null
    let cancelled = false
    const acquire = async () => {
      try {
        lock = await navigator.wakeLock.request('screen')
        if (cancelled) lock.release()
      } catch {
        // battery saver etc.: the timer still works, the screen may dim
      }
    }
    const onVisible = () => {
      if (document.visibilityState === 'visible') acquire()
    }
    acquire()
    document.addEventListener('visibilitychange', onVisible)
    return () => {
      cancelled = true
      document.removeEventListener('visibilitychange', onVisible)
      lock?.release().catch(() => {})
    }
  }, [active])
}

/**
 * Watches the position while `active`. Calls onFix({ lat, lng, accuracy, at })
 * for every reading and onProblem('denied' | 'unavailable' | 'unsupported').
 */
export function useGeolocation(active, onFix, onProblem) {
  const handlers = useRef({ onFix, onProblem })
  useEffect(() => {
    handlers.current = { onFix, onProblem }
  })
  useEffect(() => {
    if (!active) return undefined
    if (!('geolocation' in navigator)) {
      handlers.current.onProblem('unsupported')
      return undefined
    }
    const id = navigator.geolocation.watchPosition(
      (pos) => handlers.current.onFix({
        lat: pos.coords.latitude,
        lng: pos.coords.longitude,
        accuracy: pos.coords.accuracy,
        at: pos.timestamp || Date.now(),
      }),
      (err) => handlers.current.onProblem(err.code === err.PERMISSION_DENIED ? 'denied' : 'unavailable'),
      { enableHighAccuracy: true, maximumAge: 0, timeout: 30000 },
    )
    return () => navigator.geolocation.clearWatch(id)
  }, [active])
}

/** An object URL for showing a photo Blob, revoked when no longer needed. */
export function useBlobUrl(blob) {
  const [url, setUrl] = useState(null)
  useEffect(() => {
    if (!blob) return undefined
    const u = URL.createObjectURL(blob)
    // Deliberate: the URL must be created and revoked together, which a
    // memo can't do under React's development double-run.
    // eslint-disable-next-line react/set-state-in-effect
    setUrl(u)
    return () => URL.revokeObjectURL(u)
  }, [blob])
  return blob ? url : null
}
