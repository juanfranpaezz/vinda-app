/**
 * Safe localStorage wrapper — returns fallback when storage is unavailable.
 *
 * Why: In strict incognito (iOS Safari, Firefox containers, Brave) `localStorage` access
 * throws `SecurityError`. Reading directly inside `useState(() => localStorage.getItem(...))`
 * crashes the component on first render — observed cause of AdvancedCalendar white-screen
 * in privacy modes (audit CAT-07 F06).
 *
 * Pattern mirrors `utils/cookieConsent.js` FIX-F6 (in-memory fallback). All getItem/setItem
 * calls are wrapped in try-catch with cached availability flag (perf: avoids repeated probe).
 *
 * Usage:
 *   import { safeGetItem, safeSetItem, safeRemoveItem } from '../utils/safeLocalStorage';
 *   const initial = safeGetItem('my_key', 'default');
 *   safeSetItem('my_key', 'value');
 */

let _storageAvailable = null;          // Cached result of probe (null = not yet tested)
const _inMemoryFallback = new Map();   // Session-scoped store when localStorage blocked

/**
 * Probe localStorage availability once and cache result.
 * Availability does not change mid-session, so caching is safe.
 */
function isStorageAvailable() {
  if (_storageAvailable !== null) return _storageAvailable;
  try {
    const testKey = '__vinda_safe_storage_test__';
    localStorage.setItem(testKey, '1');
    localStorage.removeItem(testKey);
    _storageAvailable = true;
  } catch {
    // SecurityError in strict incognito, QuotaExceededError when full
    _storageAvailable = false;
  }
  return _storageAvailable;
}

/**
 * Get item from localStorage with fallback. Never throws.
 * @param {string} key - storage key
 * @param {*} fallback - returned when key missing OR storage unavailable
 * @returns {string|*} stored string OR fallback
 */
export function safeGetItem(key, fallback = null) {
  if (!isStorageAvailable()) {
    // Use in-memory map as session-scoped fallback so app behavior is consistent
    return _inMemoryFallback.has(key) ? _inMemoryFallback.get(key) : fallback;
  }
  try {
    const value = localStorage.getItem(key);
    return value !== null ? value : fallback;
  } catch {
    // Defensive: even after probe passes, individual ops can throw on corrupted profiles
    return fallback;
  }
}

/**
 * Set item in localStorage. Falls back to in-memory store when blocked. Never throws.
 * @param {string} key
 * @param {string} value - localStorage stores strings only; serialize objects with JSON.stringify before passing
 */
export function safeSetItem(key, value) {
  if (!isStorageAvailable()) {
    _inMemoryFallback.set(key, String(value));
    return;
  }
  try {
    localStorage.setItem(key, value);
  } catch {
    // Quota exceeded mid-session — fall back to memory so feature still works this tab
    _inMemoryFallback.set(key, String(value));
  }
}

/**
 * Remove item from localStorage. Never throws.
 */
export function safeRemoveItem(key) {
  _inMemoryFallback.delete(key);
  if (!isStorageAvailable()) return;
  try {
    localStorage.removeItem(key);
  } catch {
    // Swallow — best-effort removal
  }
}

/**
 * Get + JSON.parse with try-catch around both storage access AND parse.
 * @param {string} key
 * @param {*} fallback - returned on storage error OR parse error OR missing
 */
export function safeGetJSON(key, fallback = null) {
  const raw = safeGetItem(key, null);
  if (raw === null) return fallback;
  try {
    return JSON.parse(raw);
  } catch {
    return fallback;
  }
}

/**
 * JSON.stringify + setItem with try-catch.
 */
export function safeSetJSON(key, value) {
  try {
    safeSetItem(key, JSON.stringify(value));
  } catch {
    // Stringify can throw on circular refs — silently drop, do not crash caller
  }
}
