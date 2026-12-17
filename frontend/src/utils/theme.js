/**
 * VINDA Theme Utility (2026-04-08)
 * Manages dark/light theme toggle with localStorage persistence.
 * Dark mode is the DEFAULT — matches CEO decision (2026-04-08).
 *
 * [UX-LOCK] Dark mode as default — CEO-approved. See project_color_decision.md
 */
// NEW-03 W-B10b: privacy-mode crash protection — incognito users still get persistent theme
// for their session via in-memory fallback inside safeLocalStorage helpers.
import { safeGetItem, safeSetItem } from './safeLocalStorage';

const STORAGE_KEY = 'vinda-theme';
const VALID_THEMES = ['dark', 'light'];

/**
 * Returns the current theme.
 * Priority: localStorage → system preference → 'dark' (default)
 */
export function getTheme() {
  const stored = safeGetItem(STORAGE_KEY);
  if (stored && VALID_THEMES.includes(stored)) {
    return stored;
  }

  // Respect system preference only if user has never chosen
  if (window.matchMedia && window.matchMedia('(prefers-color-scheme: light)').matches) {
    return 'light';
  }

  // [UX-LOCK] Default = dark — CEO decision 2026-04-08
  return 'dark';
}

/**
 * Applies a theme by setting data-theme on <html> and persisting to localStorage.
 * @param {'dark'|'light'} theme
 */
export function setTheme(theme) {
  if (!VALID_THEMES.includes(theme)) {
    console.warn(`[VINDA] Invalid theme: "${theme}". Must be 'dark' or 'light'.`);
    return;
  }

  document.documentElement.setAttribute('data-theme', theme);
  safeSetItem(STORAGE_KEY, theme);
}

/**
 * Toggles between dark and light themes.
 * @returns {'dark'|'light'} The new theme after toggle
 */
export function toggleTheme() {
  const current = document.documentElement.getAttribute('data-theme') || getTheme();
  const next = current === 'dark' ? 'light' : 'dark';
  setTheme(next);
  return next;
}

/**
 * Initializes the theme on app load. Call this once at the top of App.jsx.
 * Must run before first render to prevent flash of wrong theme.
 */
export function initTheme() {
  const theme = getTheme();
  setTheme(theme);
}
