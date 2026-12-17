import React from 'react'
import ReactDOM from 'react-dom/client'
import App from './App'
import './index.css'

// Render app immediately — monitoring/analytics load in background
ReactDOM.createRoot(document.getElementById('root')).render(
  <React.StrictMode>
    <App />
  </React.StrictMode>,
)

// Load Sentry asynchronously (non-blocking, ~37kb brotli saved from initial bundle)
// Sentry is error monitoring, not analytics — no consent required (legitimate interest, Art 6 Ley 25.326)
// Declared in PrivacyPolicy §9 (data recipients) + §14.1 (necessary technologies).
//
// R6-B 2026-05-30: DSN migrated from hardcoded literal to VITE_SENTRY_DSN env var
// (S-18 invariant: DSNs are configuration, not source). If unset, Sentry init is skipped
// silently and the app boots normally — matches backend behaviour when sentry.dsn is empty.
// Set in frontend/.env locally; in production it must be present in the Vite build env.
const SENTRY_DSN = import.meta.env.VITE_SENTRY_DSN

if (SENTRY_DSN) {
  import("@sentry/react").then((Sentry) => {
    // FIX-F2: Sensitive URL params must not reach Sentry US servers.
    // browserTracingIntegration captures full request URLs including query params.
    // These params may appear in auth flows (e.g. /consumer/verify?token=...) — redact before send.
    const SENSITIVE_PARAMS = ['token', 'code', 'access_token', 'refresh_token', 'password', 'api_key', 'secret', 'signature', 'reset', 'verify'];

    Sentry.init({
      dsn: SENTRY_DSN,
      // Environment tag — distinguishes prod vs staging vs local in Sentry dashboard filters.
      // import.meta.env.MODE is 'production' on `npm run build`, 'development' on `npm run dev`.
      environment: import.meta.env.MODE || 'production',
      // Release tag — Sentry can correlate stack traces with sourcemaps from a specific build.
      // VITE_SENTRY_RELEASE is set by CI on tagged builds; falls back to git SHA / build timestamp.
      // If absent, Sentry generates a runtime-only release tag (less useful for sourcemap matching).
      release: import.meta.env.VITE_SENTRY_RELEASE || undefined,
      integrations: [
        Sentry.browserTracingIntegration(),
        // R6-B 2026-05-30: Session Replay (free tier 50 replays/mo).
        // PII privacy posture (Ley 25.326 cross-border to US):
        //   - maskAllText: every <span>/<p>/<input>/etc text content is masked before transmission.
        //     User names, emails, addresses, appointment notes — none of these reach Sentry servers.
        //   - blockAllMedia: every <img>/<video>/<canvas> is blocked. Avatars, logos, X-rays etc.
        //     do not leak in replays.
        //   - replaysSessionSampleRate=0: don't sample healthy sessions (preserves 50/mo quota).
        //   - replaysOnErrorSampleRate=1.0: ALWAYS record the 60s before an error, on every error.
        //     This is the actually useful case: "what did the user do before the crash".
        Sentry.replayIntegration({
          maskAllText: true,
          blockAllMedia: true,
        }),
      ],
      tracesSampleRate: 0.1,
      replaysSessionSampleRate: 0.0,
      replaysOnErrorSampleRate: 1.0,
      // Send-default-pii false on backend; mirror posture on frontend by not auto-attaching
      // user IP. The Sentry server still infers IP from the TCP connection unless we
      // explicitly opt out via beforeSend below.
      sendDefaultPii: false,
      beforeSend(event) {
        // Redact sensitive URL query params before transmission to Sentry (cross-border transfer to US)
        if (event.request?.url) {
          try {
            const url = new URL(event.request.url);
            SENSITIVE_PARAMS.forEach(p => {
              if (url.searchParams.has(p)) url.searchParams.set(p, '[REDACTED]');
            });
            event.request.url = url.toString();
          } catch {
            // Malformed URL — leave as-is rather than crashing the error reporter
          }
        }
        // Also scrub breadcrumb URLs (navigation + fetch/xhr spans captured by browserTracing)
        if (event.breadcrumbs?.values) {
          event.breadcrumbs.values = event.breadcrumbs.values.map(crumb => {
            if (crumb.data?.url) {
              try {
                const url = new URL(crumb.data.url);
                SENSITIVE_PARAMS.forEach(p => {
                  if (url.searchParams.has(p)) url.searchParams.set(p, '[REDACTED]');
                });
                crumb.data.url = url.toString();
              } catch { /* non-URL data field — skip */ }
            }
            return crumb;
          });
        }
        // R6-B 2026-05-30: strip IP from event server-side too.
        // sendDefaultPii=false above tells the SDK; this is a defence-in-depth scrub
        // for events that bypass the default-pii flag (manual captureException with
        // request context already attached).
        if (event.user) {
          delete event.user.ip_address;
        }
        return event;
      },
    })
  }).catch(() => {
    // Silently fail if Sentry cannot load — app still works
  })
}

// Removed unconditional PostHog/Clarity init — gate is in analytics.js (consent-aware). NEW-01 HIGH 2026-04-24.
// PostHog + Clarity are initialized only after explicit user consent via initAnalytics() in utils/analytics.js.

// Service Worker (PWA — app shell cache)
// FIX-DEEP-NO-REFRESH 2026-05-09: SW solo en prod. En dev, auto-unregister + clear caches
// para que cambios de código (HMR de Vite) se vean inmediatamente sin caches viejos.
// Caso real: CEO no veía cambios en localhost porque sw.js de sesiones previas precacheaba
// bundles JS con stale-while-revalidate. Ni Ctrl+F5 ni incógnito limpian un SW activo.
if ('serviceWorker' in navigator) {
  if (import.meta.env.DEV) {
    // DEV: desregistrar SW existente + limpiar caches (rescate de browsers que ya lo tenían)
    navigator.serviceWorker.getRegistrations().then((regs) => {
      regs.forEach((reg) => reg.unregister());
    }).catch(() => { /* noop */ });
    if ('caches' in window) {
      caches.keys().then((names) => {
        names.forEach((name) => caches.delete(name));
      }).catch(() => { /* noop */ });
    }
  } else {
    // PROD: registrar SW normalmente
    window.addEventListener('load', () => {
      navigator.serviceWorker
        .register('/sw.js', { scope: '/' })
        .catch((err) => {
          // No bloquear la app si el SW falla (ej. HTTP sin TLS)
          console.warn('Service Worker registration failed:', err);
        });
    });
  }
}
