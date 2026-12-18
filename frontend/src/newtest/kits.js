// The kits operators can use now, with a copy on the phone for offline use.

import { api } from '../api.js'

const CACHE = 'fdl.profiles'

/** The copy on this phone, or null if the list was never loaded. */
export function savedKits() {
  try {
    return JSON.parse(localStorage.getItem(CACHE))
  } catch {
    return null
  }
}

/** Loads the list and updates the copy. Demo kits first: they work without real kits. */
export async function refreshKits() {
  const list = await api('/api/profiles')
  list.sort((a, b) => (Boolean(b.definition?.demo) - Boolean(a.definition?.demo)) || a.name.localeCompare(b.name))
  localStorage.setItem(CACHE, JSON.stringify(list))
  return list
}
