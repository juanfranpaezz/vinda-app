package com.vinda.vinda.util;

/**
 * Normaliza emails antes de persistirlos o buscarlos.
 *
 * Para Gmail y Googlemail:
 *  - Elimina todos los puntos del local-part (user.name = username).
 *  - Trunca en el primer '+' (plus-addressing: user+tag = user).
 *  - Esto hace que user.name@gmail.com, u.s.e.r+tag@gmail.com y username@gmail.com
 *    todos resuelvan al mismo local-part "username" → se tratan como la misma cuenta.
 *
 * Para otros proveedores: solo trim + lowercase (comportamiento previo).
 *
 * Q13-2026-05-11: aplicado en registro, login, OAuth Google y cambio de email.
 * NOTA de migración: si existían dos cuentas Gmail con variantes (user+a@ y user+b@)
 * registradas en prod, ambas normalizan al mismo email → solo la primera queda activa.
 * Para la base local (recién creada) esto no es problema. Ver concern en migration notes.
 */
public final class EmailNormalizer {

    private static final String GMAIL_DOMAIN = "gmail.com";
    private static final String GOOGLEMAIL_DOMAIN = "googlemail.com";

    private EmailNormalizer() {
        // Clase utilitaria — no instanciar.
    }

    /**
     * Normaliza un email:
     * 1. Trim + lowercase siempre.
     * 2. Para Gmail/Googlemail: elimina puntos del local-part y trunca en '+'.
     *
     * @param email email crudo recibido del cliente o de Google OAuth
     * @return email normalizado, o null si la entrada es null/blank
     */
    public static String normalize(String email) {
        if (email == null) return null;
        String trimmed = email.trim().toLowerCase();
        if (trimmed.isEmpty()) return trimmed;

        int atIndex = trimmed.lastIndexOf('@');
        if (atIndex < 0) return trimmed; // email malformado — Bean Validation lo rechaza antes

        String localPart = trimmed.substring(0, atIndex);
        String domain = trimmed.substring(atIndex + 1);

        // Solo normaliza puntos y plus-addressing para Gmail y Googlemail.
        // Otros proveedores (Outlook, Yahoo, etc.) SÍ distinguen sub-addresses.
        if (GMAIL_DOMAIN.equals(domain) || GOOGLEMAIL_DOMAIN.equals(domain)) {
            // Truncar en el primer '+' (sub-addressing: user+tag → user)
            int plusIndex = localPart.indexOf('+');
            if (plusIndex >= 0) {
                localPart = localPart.substring(0, plusIndex);
            }
            // Eliminar todos los puntos del local-part (user.name → username)
            localPart = localPart.replace(".", "");
        }

        return localPart + "@" + domain;
    }
}
