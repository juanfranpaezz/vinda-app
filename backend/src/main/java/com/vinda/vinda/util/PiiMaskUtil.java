package com.vinda.vinda.util;

/**
 * Utility for masking PII (email, phone) before logging.
 *
 * Compliance: Ley 25.326 Art 9 (Argentina) — minimization of PII exposure
 * in application logs. Docker stdout + Sentry can capture plaintext logs;
 * any user PII written to log statements must pass through this masker.
 *
 * Pattern: preserve first + last visible char of local-part / phone, mask the rest.
 * Example: "juanfran@gmail.com" -> "j***n@gmail.com"
 *
 * IMPORTANT: only use inside log.info/warn/error/debug calls. Do NOT mask
 * values used for DB persistence, JWT claims, email send, business logic.
 */
public final class PiiMaskUtil {

    private PiiMaskUtil() {
        // Utility class — no instances
    }

    /**
     * Masks an email for safe logging.
     * Returns "(null)" for null/empty input so log lines remain readable.
     */
    public static String maskEmail(String email) {
        if (email == null || email.isEmpty()) return "(null)";
        int at = email.indexOf('@');
        // No '@' or '@' at position 0 — treat as opaque, fully masked
        if (at <= 0) return "***";
        String local = email.substring(0, at);
        String domain = email.substring(at);
        // Local-part of length 1 or 2: too short to keep both ends visible — keep first only
        if (local.length() <= 2) return local.charAt(0) + "***" + domain;
        // Length >= 3: preserve first + last char
        return local.charAt(0) + "***" + local.charAt(local.length() - 1) + domain;
    }

    /**
     * Masks a phone number for safe logging.
     * Returns "(null)" for null/empty input so log lines remain readable.
     */
    public static String maskPhone(String phone) {
        if (phone == null || phone.isEmpty()) return "(null)";
        // Length <= 4: too short to mask middle meaningfully — fully mask
        if (phone.length() <= 4) return "***";
        return phone.substring(0, 2) + "***" + phone.substring(phone.length() - 2);
    }
}
