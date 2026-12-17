/**
 * sanitizeHtml.js — Client-side XSS sanitization utility (LF-7 2026-04-28).
 *
 * Defense-in-depth: server-side jsoup already sanitized infoBlockContent before DB.
 * This is the second layer — protects against hypothetical bypass or future injection paths.
 *
 * Allowlist is intentionally restrictive (matches jsoup Safelist.basic() server-side):
 * block text (p, h4-h6, br), inline emphasis (b, strong, i, em), lists (ul, ol, li),
 * links (a with href only — no target/class), code (code, pre).
 * Script tags, event handlers (onclick, onerror…), data: URIs → stripped silently.
 *
 * Usage:
 *   import { sanitizeServiceInfoHtml } from '../utils/sanitizeHtml';
 *   <div dangerouslySetInnerHTML={{ __html: sanitizeServiceInfoHtml(service.infoBlockContent) }} />
 */
import DOMPurify from 'dompurify';

/**
 * DOMPurify config for service info blocks.
 * ALLOWED_TAGS: conservative list matching jsoup Safelist.basic() + h4/h5/h6 for structure.
 * ALLOWED_ATTR: only href (for <a>) — no style, class, id, event handlers.
 * FORCE_BODY: wraps orphan text nodes in a body to prevent tag injection edge cases.
 *
 * Non-obvious constraint: ALLOW_DATA_ATTR: false — prevents data-* attributes being
 * used as gadgets by React or custom event systems. Not in jsoup allowlist either.
 */
const INFO_BLOCK_CONFIG = {
  ALLOWED_TAGS: ['p', 'br', 'b', 'strong', 'i', 'em', 'ul', 'ol', 'li', 'a', 'code', 'pre', 'h4', 'h5', 'h6'],
  ALLOWED_ATTR: ['href'],
  ALLOW_DATA_ATTR: false,
  FORCE_BODY: true,
};

/**
 * Sanitizes HTML content for safe rendering in service info modals.
 * Returns empty string for null/undefined/blank inputs (safe default for dangerouslySetInnerHTML).
 *
 * @param {string|null|undefined} rawHtml - HTML content from API (already jsoup-sanitized server-side)
 * @returns {string} Sanitized HTML safe for dangerouslySetInnerHTML
 */
export function sanitizeServiceInfoHtml(rawHtml) {
  if (!rawHtml || !rawHtml.trim()) return '';
  return DOMPurify.sanitize(rawHtml, INFO_BLOCK_CONFIG);
}
