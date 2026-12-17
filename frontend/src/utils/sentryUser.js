/**
 * Sentry user context wiring (R6-B 2026-05-30).
 *
 * Plugs into AuthContext lifecycle to tag every Sentry event with the
 * authenticated user + tenant context (R-04 multi-tenant invariant).
 *
 * Privacy posture (Ley 25.326 cross-border to US Sentry servers):
 *  - We forward userId (numeric) — non-identifying without DB access.
 *  - We do NOT forward email/name/phone (default-pii=false on init).
 *  - We forward companyId as a TAG (low cardinality, indexable in dashboard).
 *  - We forward role (CLIENT/OWNER/PROFESSIONAL/SUPERVISOR/ADMIN) as TAG.
 *
 * Why a helper instead of inline AuthContext code:
 *  - AuthContext is hot path on every login/logout/role switch — keeping the
 *    Sentry side-effects in a separate module makes the wiring obvious in
 *    diffs and lets us no-op cheaply when @sentry/react never loaded
 *    (e.g. VITE_SENTRY_DSN unset, browser blocked the lazy chunk, etc.).
 *  - Mirrors backend SentryConfig.java which lives in its own file.
 *
 * The implementation is a dynamic import so it shares the same lazy-loaded
 * Sentry chunk as main.jsx — no double-download, no synchronous penalty on
 * the auth path.
 */

let sentryRefPromise = null

/** Lazily import @sentry/react once per session. */
function getSentry() {
  if (!sentryRefPromise) {
    sentryRefPromise = import('@sentry/react').catch(() => null)
  }
  return sentryRefPromise
}

/**
 * Attach user + tenant context to all subsequent Sentry events.
 *
 * Safe to call repeatedly — Sentry merges scope state. Pass null/undefined
 * fields to leave them unset (the previous value persists). Use
 * {@link clearSentryUserContext} to wipe state on logout.
 *
 * @param {object} args
 * @param {object|null} args.user — AuthContext user object ({ id, role, ... })
 * @param {object|null} args.currentCompany — { id, name } currently selected
 * @param {Array}        args.userRoles — array of { companyId, role } entries
 */
export function setSentryUserContext({ user, currentCompany, userRoles } = {}) {
  getSentry().then((Sentry) => {
    if (!Sentry || typeof Sentry.setUser !== 'function') return
    try {
      if (user && (user.id || user.userId)) {
        // Sentry.User: only id. Email/name intentionally omitted (PII).
        Sentry.setUser({ id: String(user.id || user.userId) })
      }
      if (user?.role) {
        Sentry.setTag('role', user.role)
      }
      if (currentCompany?.id != null) {
        Sentry.setTag('companyId', String(currentCompany.id))
      } else {
        Sentry.setTag('companyId', 'none')
      }
      // Multi-company users — flag for dashboard filtering. Most users have 0-1
      // companies; 2+ means the companyId tag is "current selection", inspect
      // breadcrumbs to find the exact tenant context for a given event.
      const companies = userRoles?.companies || []
      Sentry.setTag('companyCount', String(companies.length))
      if (companies.length > 1) {
        const ids = companies.map((c) => c.companyId ?? c.id ?? '?').join(',')
        Sentry.setContext('companies', { ids })
      }
    } catch {
      // Telemetry must never break auth flow — swallow silently.
    }
  })
}

/**
 * Clear user + tenant tags on logout, so the next session (if same browser
 * tab) does not inherit stale tags. Idempotent.
 */
export function clearSentryUserContext() {
  getSentry().then((Sentry) => {
    if (!Sentry) return
    try {
      Sentry.setUser(null)
      Sentry.setTag('companyId', 'none')
      Sentry.setTag('companyCount', '0')
      if (typeof Sentry.setContext === 'function') {
        Sentry.setContext('companies', null)
      }
    } catch {
      // No-op
    }
  })
}
