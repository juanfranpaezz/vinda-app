/**
 * Shared color palette — VINDA brand colors
 *
 * Used across 19+ files that previously defined their own local `const C = { ... }`.
 * Import this instead of duplicating the palette in every file.
 *
 * Usage:
 *   import C from '../constants/colors'
 *   import C from '../../constants/colors'   (adjust depth as needed)
 *
 * Note: some files use only a subset of these keys — that is fine.
 * This file is the union of all keys used across the codebase.
 *
 * [UX-LOCK] navy #0f3a5a — CEO-approved brand primary. See PO_DECISIONES_FEATURES.md
 */

const C = {
  // ── Neutral scale (pure black → white) ────────────────────────────────────
  black:   '#0a0a0a',
  g900:    '#171717',
  g700:    '#404040',
  g600:    '#525252',
  g500:    '#737373',
  g400:    '#a3a3a3',
  g300:    '#d4d4d4',
  g200:    '#e5e5e5',
  g100:    '#f5f5f5',
  g50:     '#fafafa',
  white:   '#ffffff',

  // ── Tailwind-style aliases (used in admin pages) ───────────────────────────
  border:  '#e5e5e5',
  muted:   '#737373',

  // ── Brand blue (navy) — [UX-LOCK] CEO-approved 2026-04-02 ─────────────────
  blue:    '#0f3a5a',
  blueBg:  '#eef4f8',
  brand:   '#0a0a0a',

  // ── Semantic colors ────────────────────────────────────────────────────────
  green:   '#15803d',
  greenBg: '#dcfce7',

  red:     '#dc2626',
  redBg:   '#fee2e2',

  amber:   '#92400e',
  amberBg: '#fef3c7',

  // ── Overlay ───────────────────────────────────────────────────────────────
  overlay: 'rgba(0,0,0,0.55)',

  // ── Aliases for files using tailwind-style gray naming ────────────────────
  // StatCard.jsx uses gray100/gray500 (maps to g100/g500)
  gray100: '#f5f5f5',  // alias for g100
  gray500: '#737373',  // alias for g500

  // ── Extended semantic (used in some admin pages with tailwind values) ──────
  // These match tailwind's color scale and are used in pages that mix dialects
  yellow:    '#d97706',
  yellowBg:  '#fffbeb',
  orange:    '#ea580c',
  orangeBg:  '#fff7ed',
};

export default C;
