package com.vinda.vinda.util;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Utility for normalizing Argentine phone numbers and building WhatsApp deep links.
 *
 * WhatsApp wa.me format requires E.164 without the leading +.
 * Argentine mobile numbers in E.164: 549XXXXXXXXXX (11 digits after 549)
 *
 * Common input formats handled:
 *   +54 9 11 1234-5678  → 5491112345678
 *   011-1234-5678       → 5491112345678
 *   1112345678          → 5491112345678
 *   15-1234-5678        → 5491112345678  (within GBA, assumes 011 area)
 *   3512345678          → 54093512345678 (interior, 0xx prefix)
 *   54911XXXXXXXX       → as-is (already normalized)
 *
 * This class contains pure static helpers and has no Spring dependencies.
 */
public final class PhoneUtils {

    private PhoneUtils() {
        // Utility class — no instances
    }

    /**
     * Normalizes an Argentine phone number to WhatsApp E.164 format (digits only, no +).
     *
     * Returns null if the input is null, blank, or cannot be normalized to a plausible number.
     *
     * @param phone Raw phone string from any Argentine source
     * @return Normalized number string (e.g. "5491112345678"), or null
     */
    public static String toWhatsAppNumber(String phone) {
        if (phone == null || phone.isBlank()) {
            return null;
        }

        // Strip everything except digits
        String digits = phone.replaceAll("[^0-9]", "");

        if (digits.isEmpty()) {
            return null;
        }

        // Already in E.164 starting with 54
        if (digits.startsWith("54")) {
            // Ensure mobile prefix 9 is present: 5411XXXXXXXX → 54911XXXXXXXX
            // 5411 + 8 digits = 54 + 11 + 8 digits (landline style) → add 9
            if (digits.startsWith("5411") && digits.length() == 12) {
                return "549" + digits.substring(2); // 549 + 11XXXXXXXX → 54911XXXXXXXX
            }
            // Already 549XXXXXXXXXX (13 digits total) — return as-is
            return digits;
        }

        // +54 stripped to 54 is handled above.
        // Numbers starting with 0 (0xx area codes)
        if (digits.startsWith("0")) {
            // 011-XXXX-XXXX → Capital/GBA 8-digit local
            if (digits.startsWith("011") && digits.length() == 11) {
                return "54911" + digits.substring(3);
            }
            // 0351-XXXXXXX (interior 0xx) — remove leading 0, add 549
            String withoutZero = digits.substring(1); // remove leading 0
            return "549" + withoutZero;
        }

        // 15-XXXX-XXXX (GBA 15 mobile, assumes 011 area)
        if (digits.startsWith("15") && digits.length() == 10) {
            return "54911" + digits.substring(2);
        }

        // 11XXXXXXXX — Capital/GBA without 0 prefix (10 digits)
        if (digits.startsWith("11") && digits.length() == 10) {
            return "549" + digits;
        }

        // 8-digit local number (GBA assumption — least reliable)
        if (digits.length() == 8) {
            return "54911" + digits;
        }

        // 10-digit interior (e.g. 3512345678 — 3-digit area + 7-digit local)
        if (digits.length() == 10) {
            return "549" + digits;
        }

        // Cannot normalize: return null so callers can skip the WA link
        return null;
    }

    /**
     * Builds a wa.me direct link to a specific WhatsApp number with a pre-filled message.
     *
     * @param phone   Raw phone number (will be normalized internally)
     * @param message Plain-text message (will be URL-encoded)
     * @return Full wa.me URL, or null if phone normalization fails
     */
    public static String buildWhatsAppUrl(String phone, String message) {
        String normalized = toWhatsAppNumber(phone);
        if (normalized == null) {
            return null;
        }
        if (message == null || message.isBlank()) {
            return "https://wa.me/" + normalized;
        }
        String encoded = URLEncoder.encode(message, StandardCharsets.UTF_8);
        return "https://wa.me/" + normalized + "?text=" + encoded;
    }

    /**
     * Builds a full WhatsApp reminder URL for a professional to send to a client.
     *
     * Template (Spanish):
     *   Hola {clientName}! Te recordamos tu turno en {businessName}:
     *   📅 {date} a las {time}
     *   💇 {serviceName}
     *   👤 {professionalName}
     *   Si necesitas cancelar o reprogramar, contactanos por aca.
     *
     * @param clientPhone      Client's raw phone number
     * @param clientName       Client's display name
     * @param businessName     Business display name
     * @param date             Formatted date string (e.g. "15/04/2026")
     * @param time             Formatted time string (e.g. "10:30")
     * @param serviceName      Service name, or null to omit
     * @param professionalName Professional first name, or null to omit
     * @return wa.me URL or null if phone normalization fails
     */
    public static String buildReminderUrl(
            String clientPhone,
            String clientName,
            String businessName,
            String date,
            String time,
            String serviceName,
            String professionalName) {

        String resolvedClient = clientName != null && !clientName.isBlank() ? clientName : "cliente";
        String resolvedBusiness = businessName != null ? businessName : "el negocio";
        String dateTime = (date != null ? date : "") + " a las " + (time != null ? time : "");

        StringBuilder msg = new StringBuilder();
        msg.append("Hola ").append(resolvedClient).append("! Te recordamos tu turno en ").append(resolvedBusiness).append(":\n");
        msg.append("📅 ").append(dateTime).append("\n");
        if (serviceName != null && !serviceName.isBlank()) {
            msg.append("💇 ").append(serviceName).append("\n");
        }
        if (professionalName != null && !professionalName.isBlank()) {
            msg.append("👤 ").append(professionalName).append("\n");
        }
        msg.append("Si necesitas cancelar o reprogramar, contactanos por aca.");

        return buildWhatsAppUrl(clientPhone, msg.toString());
    }

    /**
     * Builds a wa.me URL for a client to contact a business about an existing appointment.
     *
     * Template (Spanish):
     *   Hola! Tengo un turno el {date} a las {time} en {businessName} y necesito hacer una consulta.
     *
     * @param businessPhone Raw business phone number
     * @param businessName  Business display name
     * @param date          Formatted date string
     * @param time          Formatted time string
     * @return wa.me URL or null if phone normalization fails
     */
    public static String buildClientToBusinessUrl(
            String businessPhone,
            String businessName,
            String date,
            String time) {

        String resolvedBusiness = businessName != null ? businessName : "el negocio";
        String msg = "Hola! Tengo un turno el " + (date != null ? date : "") +
                " a las " + (time != null ? time : "") +
                " en " + resolvedBusiness + " y necesito hacer una consulta.";

        return buildWhatsAppUrl(businessPhone, msg);
    }
}
