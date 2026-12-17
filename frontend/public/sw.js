/**
 * VINDA — Service Worker (app shell cache)
 *
 * Estrategia:
 *  - App shell (HTML, CSS, JS principales) → cache-first
 *  - API calls → network-only (no cachear datos dinámicos)
 *  - Archivos estáticos de assets → stale-while-revalidate
 *
 * Cache names están versionados; al actualizar el SW la versión
 * anterior se elimina en el evento `activate`.
 */

// FIX-DEEP-NO-REFRESH 2026-05-09: bump CACHE_VERSION para invalidar caches v1 viejos en clientes que aún lo tengan
const CACHE_VERSION = 'v2';
const APP_SHELL_CACHE = `vinda-shell-${CACHE_VERSION}`;
const STATIC_CACHE = `vinda-static-${CACHE_VERSION}`;

/** Recursos del app shell que se pre-cachean en install */
const APP_SHELL_URLS = [
  '/',
  '/manifest.webmanifest',
];

/** Hosts de API — nunca cachear */
const API_HOSTS = ['localhost:8080', 'api.vinda.app'];

// ── Install: pre-cache app shell ─────────────────────────────────────────────
self.addEventListener('install', (event) => {
  event.waitUntil(
    caches
      .open(APP_SHELL_CACHE)
      .then((cache) => cache.addAll(APP_SHELL_URLS))
      .then(() => self.skipWaiting())
  );
});

// ── Activate: limpiar caches viejos ──────────────────────────────────────────
self.addEventListener('activate', (event) => {
  const currentCaches = [APP_SHELL_CACHE, STATIC_CACHE];
  event.waitUntil(
    caches
      .keys()
      .then((cacheNames) =>
        Promise.all(
          cacheNames
            .filter((name) => !currentCaches.includes(name))
            .map((name) => caches.delete(name))
        )
      )
      .then(() => self.clients.claim())
  );
});

// ── Fetch: estrategia por tipo de recurso ────────────────────────────────────
self.addEventListener('fetch', (event) => {
  const { request } = event;
  const url = new URL(request.url);

  // No interceptar peticiones que no sean GET
  if (request.method !== 'GET') return;

  // No cachear llamadas a la API
  if (API_HOSTS.some((host) => url.host.includes(host))) return;

  // No cachear peticiones de extensiones del navegador
  if (!url.protocol.startsWith('http')) return;

  // Navegación (HTML) → network-first con fallback a cache del shell
  if (request.mode === 'navigate') {
    event.respondWith(
      fetch(request)
        .then((response) => {
          if (response.ok) {
            const cloned = response.clone();
            caches.open(APP_SHELL_CACHE).then((cache) => cache.put(request, cloned));
          }
          return response;
        })
        .catch(() => caches.match('/'))
    );
    return;
  }

  // Assets estáticos (JS, CSS, fuentes, imágenes) → stale-while-revalidate
  if (
    url.pathname.match(/\.(js|css|woff2?|ttf|png|jpg|jpeg|svg|webp|ico)$/)
  ) {
    event.respondWith(
      caches.open(STATIC_CACHE).then((cache) =>
        cache.match(request).then((cached) => {
          const networkFetch = fetch(request).then((response) => {
            if (response.ok) cache.put(request, response.clone());
            return response;
          });
          return cached || networkFetch;
        })
      )
    );
    return;
  }
});
