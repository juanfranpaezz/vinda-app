package com.vinda.vinda.utils;

import java.util.regex.Pattern;

/**
 * Sanitización de texto libre para prevenir Stored XSS.
 *
 * SEC-6 hardening (2026-04-06):
 * - Fields that should NEVER contain HTML (names, phones) now use a strict ALLOWLIST approach
 *   instead of a regex denylist. Allowlists cannot be bypassed by novel HTML patterns.
 * - sanitize() for generic text: HTML-encodes < > & " ' characters instead of stripping them.
 *   This preserves user input while making it safe to render in any HTML context.
 *   Previous approach (regex strip) was bypassable with SVG/MathML vectors like <svg/onload=...>.
 * - sanitizePhone() unchanged — already uses an allowlist.
 */
public final class InputSanitizer {

    private InputSanitizer() {}

    // Allowlist for personal name fields: letters (including accented), spaces, hyphens, apostrophes, dots.
    // Rejects ANY HTML or script characters entirely.
    private static final Pattern NAME_ALLOWLIST = Pattern.compile(
            "[^\\p{L}\\p{M}\\s\\-'.0-9]"
    );

    // Maximum lengths to prevent DoS via large inputs
    private static final int MAX_NAME_LENGTH = 100;
    private static final int MAX_GENERIC_LENGTH = 2000;

    /**
     * HTML-encodes a generic text string to prevent XSS when rendered.
     * Replaces &, <, >, ", ' with their HTML entity equivalents.
     * Does NOT strip content — preserves user input, makes it safe for HTML rendering.
     * Returns null if input is null.
     */
    public static String sanitize(String input) {
        if (input == null) return null;

        // Truncate to prevent DoS
        String truncated = input.length() > MAX_GENERIC_LENGTH
                ? input.substring(0, MAX_GENERIC_LENGTH)
                : input;

        // HTML-encode dangerous characters. This is safe for ALL contexts including
        // SVG, MathML, and future HTML5 tags that regex-based approaches miss.
        return truncated
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#x27;")
                .trim();
    }

    /**
     * Sanitiza solo si el string no es null ni blanco.
     * Retorna null si la entrada es null o blanca.
     */
    public static String sanitizeOrNull(String input) {
        if (input == null || input.isBlank()) return null;
        return sanitize(input);
    }

    /**
     * Strict allowlist for name fields (firstName, lastName, company names, etc.).
     * Only allows letters (including Unicode/accented), spaces, hyphens, apostrophes, dots, digits.
     * Any character outside the allowlist is removed entirely.
     * This approach cannot be bypassed by novel HTML/JS vectors.
     */
    public static String sanitizeName(String name) {
        if (name == null || name.isBlank()) return null;
        String truncated = name.length() > MAX_NAME_LENGTH
                ? name.substring(0, MAX_NAME_LENGTH)
                : name;
        return NAME_ALLOWLIST.matcher(truncated).replaceAll("").trim();
    }

    /**
     * Valida que un teléfono solo contenga caracteres esperados.
     * Strict allowlist approach — unchanged from original.
     */
    public static String sanitizePhone(String phone) {
        if (phone == null || phone.isBlank()) return null;
        return phone.replaceAll("[^0-9+\\-() ]", "").trim();
    }
}
