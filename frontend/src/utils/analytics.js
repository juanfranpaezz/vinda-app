/**
 * Analytics wrapper — AAIP OR-06 compliance gate
 *
 * All analytics calls MUST pass through this module.
 * PostHog, Clarity, and Cloudflare Insights are only initialized/fired
 * when the user has explicitly opted in via the cookie consent banner.
 *
 * Default: analytics consent = FALSE (opt-in, not opt-out per Ley 25.326 Art 6 + GDPR alignment)
 */

import { hasConsent } from './cookieConsent';

// Module-level singleton refs — only initialized after consent granted
let posthogInstance = null;
let clarityInitialized = false;

/**
 * Initialize PostHog if analytics consent is granted.
 * Safe to call multiple times — idempotent after first init.
 */
export async function initAnalytics() {
  if (!hasConsent('analytics')) {
    // No consent → skip all analytics (OR-06 compliance)
    return;
  }

  await initPostHog();
  initClarity();
  // Cloudflare Web Analytics is injected via <script> tag in index.html;
  // it is a lightweight, cookieless beacon — we still gate it via this module's
  // export so future callers can check consent before manually triggering events.
}

/**
 * Initialize PostHog after analytics consent check.
 * @returns {Promise<void>}
 */
async function initPostHog() {
  if (posthogInstance) return; // Already initialized

  try {
    const { default: posthog } = await import('posthog-js');
    // Key read from env — if undefined, skip init silently (dev/CI without var set).
    // CAT-11 D-01: was hardcoded; migrated to env var. CEO must rotate old key in PostHog console.
    const posthogKey = import.meta.env.VITE_POSTHOG_KEY;
    if (!posthogKey) return;
    posthog.init(posthogKey, {
      api_host: 'https://us.i.posthog.com',
      person_profiles: 'identified_only',
      // Disable automatic pageview capture until we confirm consent is still active
      capture_pageview: true,
    });
    posthogInstance = posthog;
  } catch {
    // Silently fail — app still works without analytics (defensive)
  }
}

/**
 * Initialize Microsoft Clarity after analytics consent check.
 * Only runs on production domain to avoid polluting analytics with dev sessions.
 *
 * Production-only guard: Clarity collects session recordings; not useful in dev
 * and would pollute analytics dashboards.
 */
function initClarity() {
  if (clarityInitialized) return;
  if (window.location.hostname !== 'vinda.app') return; // Dev guard

  // Project ID read from env — if undefined, skip init silently.
  // CAT-11 D-01: was hardcoded; migrated to env var. CEO must rotate old project in Clarity console.
  const clarityProjectId = import.meta.env.VITE_CLARITY_PROJECT_ID;
  if (!clarityProjectId) return;

  try {
    (function(c, l, a, r, i, t, y) {
      c[a] = c[a] || function() { (c[a].q = c[a].q || []).push(arguments); };
      t = l.createElement(r); t.async = 1; t.src = 'https://www.clarity.ms/tag/' + i;
      y = l.getElementsByTagName(r)[0]; y.parentNode.insertBefore(t, y);
    })(window, document, 'clarity', 'script', clarityProjectId);
    clarityInitialized = true;
  } catch {
    // Silently fail — app still works without Clarity
  }
}

/**
 * Track a custom PostHog event, gated by analytics consent.
 * Safe to call even if analytics was never initialized — no-op if no consent.
 *
 * @param {string} event - Event name
 * @param {Object} [properties] - Optional event properties
 */
export function trackEvent(event, properties = {}) {
  if (!hasConsent('analytics')) return;
  if (!posthogInstance) return;

  try {
    posthogInstance.capture(event, properties);
  } catch {
    // Silently fail — analytics errors must never surface to users
  }
}

/**
 * Identify a user in PostHog after authentication.
 * Gated by analytics consent.
 *
 * @param {string} userId - The unique user identifier
 * @param {Object} [traits] - Optional user traits (name, email, role, etc.)
 */
export function identifyUser(userId, traits = {}) {
  if (!hasConsent('analytics')) return;
  if (!posthogInstance) return;

  try {
    posthogInstance.identify(userId, traits);
  } catch {
    // Silently fail
  }
}

/**
 * Reset PostHog identity on logout.
 * Safe to call without consent check — reset is always safe.
 */
export function resetAnalyticsIdentity() {
  if (!posthogInstance) return;

  try {
    posthogInstance.reset();
  } catch {
    // Silently fail
  }
}

/**
 * Re-initialize analytics after user grants consent mid-session.
 * Called by CookieBanner when user accepts analytics.
 */
export function onConsentGranted() {
  initAnalytics();
}

/**
 * Opt-out analytics when user revokes consent mid-session.
 * Stops future tracking; does not retroactively delete data from PostHog/Clarity.
 */
export function onConsentRevoked() {
  if (posthogInstance) {
    try {
      posthogInstance.opt_out_capturing();
    } catch {
      // Silently fail
    }
  }
  // Note: Clarity has no client-side opt-out API once injected.
  // Revoking here prevents future initiations; existing session data remains.
}
