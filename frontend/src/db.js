// Storage on the phone (IndexedDB): it can hold photos, unlike localStorage.
//   drafts: the test being entered, one per user, so a reload (or the phone
//           closing the browser while the camera is open) loses nothing
//   outbox: finished tests waiting for a connection (Step 7, piece 4)

const DB_NAME = 'fdl'
const DB_VERSION = 1
let opening = null

function open() {
  if (!opening) {
    opening = new Promise((resolve, reject) => {
      const req = indexedDB.open(DB_NAME, DB_VERSION)
      req.onupgradeneeded = () => {
        const db = req.result
        if (!db.objectStoreNames.contains('drafts')) db.createObjectStore('drafts')
        if (!db.objectStoreNames.contains('outbox')) db.createObjectStore('outbox', { keyPath: 'id' })
      }
      req.onsuccess = () => resolve(req.result)
      req.onerror = () => {
        opening = null
        reject(req.error)
      }
    })
  }
  return opening
}

async function run(store, mode, action) {
  const db = await open()
  return new Promise((resolve, reject) => {
    const tx = db.transaction(store, mode)
    const req = action(tx.objectStore(store))
    tx.oncomplete = () => resolve(req?.result)
    tx.onerror = () => reject(tx.error)
    tx.onabort = () => reject(tx.error)
  })
}

export const dbGet = (store, key) => run(store, 'readonly', (s) => s.get(key))
export const dbPut = (store, value, key) => run(store, 'readwrite', (s) => (key === undefined ? s.put(value) : s.put(value, key)))
export const dbDelete = (store, key) => run(store, 'readwrite', (s) => s.delete(key))
export const dbAll = (store) => run(store, 'readonly', (s) => s.getAll())
