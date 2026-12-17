/**
 * Cookie Consent Manager — Ley 25.326 compliance (Art 6 + Art 11)
 *
 * localStorage key: vinda_cookie_consent
 * Shape: {necessary: true, analytics: false, marketing: false, timestamp, version}
 *
 * Default: analytics + marketing FALSE (opt-in required per AAIP guidance OR-06).
 *
 * C03-09 (2026-04-25): three INDEPENDENT toggle categories — each persisted as a
 * separate boolean. Necessary/functional (auth, session, theme, consent itself) is
 * always TRUE under the contract-execution legal basis (Art 6) and cannot be
 * disabled. Analytics (PostHog + Microsoft Clarity) and Marketing (placeholder for
 * email-campaign tracking — not active in V1) require explicit user consent and
 * default to FALSE per AAIP opt-in guidance. Granular revocation is supported via
 * the "Gestionar cookies" footer button which clears consent and reopens the banner
 * with the previous selections preserved per category.
 */

const CONSENT_KEY = 'vinda_cookie_consent';
// CONSENT_VERSION bump signals to existing browsers that the consent semantics
// changed — older cached values are discarded and the banner re-shown.
// v2 (2026-04-25 C03-09): three INDEPENDENT categories enforced + revocation UX
// documented; analytics/marketing remain opt-in default FALSE.
const CONSENT_VERSION = 2;

/**
 * FIX-F6: In-memory fallback when localStorage is unavailable (incognito strict mode,
 * Safari ITP with storage blocked, Firefox containers with enhanced privacy).
 * Session-scoped only — resets on tab close, which is acceptable privacy-safe behavior.
 */
let _storageAvailable = null;      // null = not tested yet
let _inMemoryConsent = null;       // session-scoped fallback store

/**
 * Check if localStorage is available and writable.
 * Cached after first call — localStorage availability does not change mid-session.
 * @returns {boolean}
 */
export function isStorageAvailable() {
  if (_storageAvailable !== null) return _storageAvailable;
  try {
    const testKey = '__vinda_storage_test__';
    localStorage.setItem(testKey, '1');
    localStorage.removeItem(testKey);
    _storageAvailable = true;
  } catch {
    // SecurityError thrown in strict incognito or when storage quota is exceeded
    _storageAvailable = false;
  }
  return _storageAvailable;
}

/**
 * Default consent state — necessary/functional cookies always enabled, analytics
 * and marketing are independent opt-in toggles (default FALSE).
 *
 * C03-09: each category is persisted as a SEPARATE boolean. Toggling one does NOT
 * affect the others — granular revocation is the legal requirement (AAIP guidance:
 * revocation must be as easy as granting).
 */
const DEFAULT_CONSENT = {
  necessary: true,     // [Functional] Session, auth, theme, consent storage — Art 6 contract execution, cannot be disabled
  analytics: false,    // PostHog + Microsoft Clarity — requires explicit consent (Art 6 inc. a)
  marketing: false,    // Email-campaign tracking (placeholder, not active V1) — requires explicit consent
  timestamp: null,
  version: CONSENT_VERSION,
};

/**
 * Get current consent state from localStorage (or in-memory fallback if storage unavailable).
 * Returns default (analytics: false) if user has not decided yet.
 */
export function getConsent() {
  // FIX-F6: use in-memory store if localStorage is blocked
  if (!isStorageAvailable()) {
    return _inMemoryConsent ? { ..._inMemoryConsent } : { ...DEFAULT_CONSENT };
  }
  try {
    const stored = localStorage.getItem(CONSENT_KEY);
    if (!stored) return { ...DEFAULT_CONSENT };

    const parsed = JSON.parse(stored);

    // Version mismatch: treat as undecided, return default
    if (parsed.version !== CONSENT_VERSION) {
      return { ...DEFAULT_CONSENT };
    }

    return parsed;
  } catch (error) {
    console.warn('Failed to read cookie consent from localStorage:', error);
    return { ...DEFAULT_CONSENT };
  }
}

/**
 * Save consent state to localStorage (or in-memory fallback if storage unavailable).
 * @param {Object} consent - {necessary, analytics, marketing}
 */
export function setConsent(consent) {
  const updated = {
    necessary: true, // Always true, non-negotiable
    analytics: !!consent.analytics,
    marketing: !!consent.marketing,
    timestamp: new Date().toISOString(),
    version: CONSENT_VERSION,
  };

  // FIX-F6: if localStorage blocked, persist to session-scoped memory so banner does not loop.
  // In-memory consent is volatile (lost on tab close) — user will see banner again next session.
  // This is acceptable: safer than looping forever, and analytics stay OFF without explicit consent.
  if (!isStorageAvailable()) {
    _inMemoryConsent = updated;
    return;
  }

  try {
    localStorage.setItem(CONSENT_KEY, JSON.stringify(updated));
  } catch (error) {
    console.error('Failed to save cookie consent to localStorage:', error);
    // Last resort: fall back to memory even if storage was available but quota exceeded
    _inMemoryConsent = updated;
  }
}

/**
 * Check if user has consented to a specific category.
 * @param {string} category - 'necessary' | 'analytics' | 'marketing'
 * @returns {boolean}
 */
export function hasConsent(category) {
  const consent = getConsent();
  return consent[category] === true;
}

/**
 * Check if user has made a consent decision (either accepted or rejected).
 * Used to determine whether to show the banner.
 * @returns {boolean}
 */
export function hasDecided() {
  // FIX-F6: in-memory fallback — if storage is blocked, check the session-scoped store.
  // Returns true if user clicked any banner option this session (prevents infinite banner loop).
  if (!isStorageAvailable()) {
    return _inMemoryConsent !== null && !!_inMemoryConsent.timestamp;
  }
  try {
    const stored = localStorage.getItem(CONSENT_KEY);
    if (!stored) return false;

    const parsed = JSON.parse(stored);
    // User has decided if version matches and timestamp exists
    return parsed.version === CONSENT_VERSION && !!parsed.timestamp;
  } catch {
    return false;
  }
}

/**
 * Clear consent (for testing or user-requested reset via "Gestionar cookies" footer button).
 * Banner will re-appear on next interaction.
 */
export function clearConsent() {
  // FIX-F6: also clear in-memory store so banner re-shows even in storage-blocked sessions
  _inMemoryConsent = null;

  if (!isStorageAvailable()) return;
  try {
    localStorage.removeItem(CONSENT_KEY);
  } catch (error) {
    console.error('Failed to clear cookie consent:', error);
  }
}
