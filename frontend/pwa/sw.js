// The service worker: keeps a copy of the app itself on the phone, so it
// opens with no signal. scripts/pwa-plugin.js fills in the two placeholders
// at build time (it does not run in `npm run dev`).
//
// It never touches /api: records and photos are not copied into a cache.

const CACHE = 'fdl-__VERSION__'
const FILES = __FILES__

self.addEventListener('install', (event) => {
  event.waitUntil(
    caches.open(CACHE)
      .then((c) => c.addAll(FILES.map((f) => new Request(f, { cache: 'reload' }))))
      .then(() => self.skipWaiting()),
  )
})

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches.keys()
      .then((keys) => Promise.all(keys.filter((k) => k.startsWith('fdl-') && k !== CACHE).map((k) => caches.delete(k))))
      .then(() => self.clients.claim()),
  )
})

self.addEventListener('fetch', (event) => {
  const { request } = event
  const url = new URL(request.url)
  if (request.method !== 'GET' || url.origin !== self.location.origin || url.pathname.startsWith('/api')) return
  // Every screen is the same page ("/"); the router picks the screen.
  const key = request.mode === 'navigate' ? '/' : request
  // ignoreVary: servers add "Vary: Origin" etc., which would stop a match.
  event.respondWith(
    caches.open(CACHE).then((c) => c.match(key, { ignoreVary: true })).then((hit) => hit ?? fetch(request)),
  )
})
