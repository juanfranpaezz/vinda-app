import * as Sentry from '@sentry/react-native';

/**
 * WAVE B8 fix M14-03: Sentry crash reporting for production builds.
 *
 * Why: pre-WAVE-B8 mobile had ZERO crash reporting — first prod crash invisible
 * until a beta user complained on WhatsApp. EAS build does not surface errors the
 * way Expo Go does in dev, so launch-15-may with 2-3 beta users + scaling = blind.
 *
 * Behaviour:
 *   - Init runs once at app boot from `_layout.tsx` BEFORE any provider mounts.
 *   - DSN read from `EXPO_PUBLIC_SENTRY_DSN` (must be configured in EAS Build env).
 *     If absent, init is a no-op — local Expo Go dev does not need Sentry traffic.
 *   - PII scrub via `beforeSend`: redacts `email`, `phone`, `fullName`,
 *     Authorization headers, refresh tokens. Mirrors web `frontend/src/utils/sentry.js`
 *     pattern so cross-platform PII handling is consistent (R-04 multi-tenant + Ley
 *     25.326 Art 5 minimum-data principle).
 *   - tracesSampleRate 0.1 in prod (10% perf samples) — generous enough for
 *     Apdex/release-health, low enough to fit Sentry free tier (5K events/mo).
 */

// eslint-disable-next-line no-restricted-properties
const SENTRY_DSN = process.env.EXPO_PUBLIC_SENTRY_DSN || '';
// eslint-disable-next-line no-restricted-properties
const APP_ENV = process.env.APP_ENV || (__DEV__ ? 'development' : 'production');

let initialized = false;

/**
 * Idempotent — calling more than once is a no-op (guard via `initialized`).
 * Returns true if Sentry was actually initialized this call, false otherwise
 * (e.g. DSN missing, dev build, already initialized).
 */
export function initSentry(): boolean {
  if (initialized) return false;
  if (!SENTRY_DSN) {
    if (__DEV__) {
      // eslint-disable-next-line no-console
      console.log('[Sentry] No DSN configured (EXPO_PUBLIC_SENTRY_DSN) — skipping init');
    }
    return false;
  }

  Sentry.init({
    dsn: SENTRY_DSN,
    environment: APP_ENV,
    // Disable in dev to avoid noise + token consumption while Expo Go reloads
    enabled: !__DEV__,
    // 10% transaction sample — fits free tier 5K events/mo for V1 user base
    tracesSampleRate: APP_ENV === 'production' ? 0.1 : 1.0,
    // Default integrations cover NavigationContainer + native crashes; keep enabled
    enableAutoSessionTracking: true,
    sessionTrackingIntervalMillis: 30000,
    /**
     * PII scrubber. Runs on every event before send. Pattern mirrors
     * frontend/src/utils/sentry.js to keep web + mobile redaction consistent.
     */
    beforeSend(event) {
      try {
        // Strip Authorization + refresh-token headers from breadcrumbs / requests
        if (event.request?.headers) {
          const h = event.request.headers as Record<string, string>;
          if ('Authorization' in h) h.Authorization = '[REDACTED]';
          if ('authorization' in h) h.authorization = '[REDACTED]';
        }
        if (event.breadcrumbs) {
          for (const b of event.breadcrumbs) {
            if (b.data && typeof b.data === 'object') {
              const data = b.data as Record<string, unknown>;
              if ('Authorization' in data) data.Authorization = '[REDACTED]';
              if ('refreshToken' in data) data.refreshToken = '[REDACTED]';
              if ('token' in data) data.token = '[REDACTED]';
              if ('password' in data) data.password = '[REDACTED]';
            }
          }
        }
        // Redact user PII fields from extra context
        if (event.user) {
          // Keep only id (anonymous identifier); drop email/username/full names
          const { id } = event.user;
          event.user = id ? { id } : undefined;
        }
        if (event.extra) {
          const extra = event.extra as Record<string, unknown>;
          for (const key of ['email', 'phone', 'fullName', 'firstName', 'lastName', 'password']) {
            if (key in extra) extra[key] = '[REDACTED]';
          }
        }
      } catch {
        // beforeSend MUST never throw — would silently drop the event
      }
      return event;
    },
  });

  initialized = true;
  return true;
}

/**
 * Wrap the root component for navigation tracing + error boundary.
 * Returns identity function in dev or when DSN missing.
 */
export function wrapRoot<T>(Component: T): T {
  if (!initialized) return Component;
  // Cast through unknown — Sentry.wrap signature is loose (typed as ComponentType)
  return Sentry.wrap(Component as never) as unknown as T;
}

/**
 * Test hook for unit tests — returns whether init succeeded.
 * Not for prod use.
 */
export function __isInitialized(): boolean {
  return initialized;
}

/**
 * Test reset — clears the initialized flag so a new init() call will run.
 * Only intended for jest tests.
 */
export function __resetForTests(): void {
  initialized = false;
}
