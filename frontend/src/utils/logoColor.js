/**
 * Utilidad para obtener el color correcto del logo VINDA según el tema activo.
 *
 * Regla: en dark mode siempre usar #e0f2fe (blanco azulado), en light mode
 * usar el color del preset o navy por defecto.
 *
 * [UX-LOCK] Color adapta al tema — CEO decision 2026-04-08. Ver PO_DECISIONES_FEATURES.md
 */

/**
 * @param {string} theme - 'dark' | 'light'
 * @param {string} [presetColor] - color del preset (usado en light mode)
 * @returns {string} color hex
 */
export function getLogoColor(theme, presetColor) {
  if (theme === 'dark') return '#e0f2fe';
  return presetColor || '#0f3a5a';
}

/**
 * Lee el tema actual del DOM y devuelve el color apropiado.
 * @param {string} [presetColor]
 * @returns {string}
 */
export function getLogoColorFromDOM(presetColor) {
  const theme =
    (typeof document !== 'undefined' &&
      document.documentElement.getAttribute('data-theme')) ||
    'dark';
  return getLogoColor(theme, presetColor);
}
