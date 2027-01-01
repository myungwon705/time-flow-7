/* 타이모 PWA service worker — app-shell offline cache */
const CACHE_NAME = 'time-flow-7-v13';
const APP_SHELL = [
  './',
  './index.html',
  './manifest.webmanifest',
  './icon-192.png',
  './icon-512.png',
  './apple-touch-icon.png',
  './mochi-3d.png',
  './mochi-3d-right.png',
  './mochi-3d-back.png',
  './mochi-3d-left.png'
];

self.addEventListener('install', (event) => {
  event.waitUntil(
    caches.open(CACHE_NAME)
      .then((cache) => cache.addAll(APP_SHELL))
      .then(() => self.skipWaiting())
  );
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches.keys()
      .then((keys) => Promise.all(keys.filter((k) => k !== CACHE_NAME).map((k) => caches.delete(k))))
      .then(() => self.clients.claim())
  );
});

// Network-first (so updates land), falling back to cache when offline.
// `cache: 'no-store'` skips the browser HTTP cache (GitHub Pages sends max-age=600),
// so a freshly deployed index.html is picked up on the very next load.
self.addEventListener('fetch', (event) => {
  const req = event.request;
  if (req.method !== 'GET') return;
  const url = new URL(req.url);
  if (url.origin !== self.location.origin) return;

  // A navigate-mode Request cannot take a custom init, so build a plain URL fetch for it.
  const networkFetch = req.mode === 'navigate'
    ? fetch(req.url, { cache: 'no-store', credentials: 'same-origin' })
    : fetch(req, { cache: 'no-store' });

  event.respondWith(
    networkFetch
      .then((res) => {
        if (res && res.status === 200 && res.type === 'basic') {
          const copy = res.clone();
          caches.open(CACHE_NAME).then((cache) => cache.put(req, copy)).catch(() => {});
        }
        return res;
      })
      .catch(() =>
        caches.match(req).then((hit) => {
          if (hit) return hit;
          if (req.mode === 'navigate') return caches.match('./index.html');
          return Response.error();
        })
      )
  );
});
