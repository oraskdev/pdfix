const CACHE_NAME = 'pdfix-v1';
const SHARED_CACHE = 'pdfix-shared-files';
const APP_SHELL = [
  './',
  './index.html',
  './manifest.json',
  './icon-192.png',
  './icon-512.png'
];

self.addEventListener('install', (event) => {
  self.skipWaiting();
  event.waitUntil(
    caches.open(CACHE_NAME).then((cache) => cache.addAll(APP_SHELL)).catch(() => {})
  );
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches.keys().then((keys) =>
      Promise.all(keys.filter((k) => k !== CACHE_NAME && k !== SHARED_CACHE).map((k) => caches.delete(k)))
    ).then(() => self.clients.claim())
  );
});

self.addEventListener('fetch', (event) => {
  const url = new URL(event.request.url);

  // Intercept Android Share Target POST requests
  if (event.request.method === 'POST' && url.pathname.endsWith('/share-target')) {
    event.respondWith((async () => {
      try {
        const formData = await event.request.formData();
        const file = formData.get('pdf_file');
        if (file) {
          const cache = await caches.open(SHARED_CACHE);
          const headers = new Headers({
            'Content-Type': file.type || 'application/pdf',
            'X-File-Name': encodeURIComponent(file.name || 'shared.pdf')
          });
          await cache.put('./_shared_pdf', new Response(file, { headers }));
        }
      } catch (err) {
        console.error('Share target error:', err);
      }
      return Response.redirect('./index.html?shared=1', 303);
    })());
    return;
  }

  // Network-first for HTML/JSON, cache-first for static assets
  if (event.request.method === 'GET') {
    event.respondWith(
      fetch(event.request)
        .then((res) => {
          if (res && res.status === 200 && res.type === 'basic') {
            const clone = res.clone();
            caches.open(CACHE_NAME).then((c) => c.put(event.request, clone));
          }
          return res;
        })
        .catch(() => caches.match(event.request))
    );
  }
});
