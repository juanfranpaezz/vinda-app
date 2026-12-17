package com.vinda.vinda.utils;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Valida URLs de sesiones virtuales contra una lista blanca de proveedores permitidos.
 *
 * PENTEST-OFF-04: sin validación, un owner podría setear javascript:alert(1), data:text/html,
 * http://127.0.0.1 u otro dominio de phishing como meetingUrl. Este validator es la única
 * entrada de meetingUrl al sistema — cualquier cambio en la lista blanca debe hacerse acá.
 *
 * Lista blanca de proveedores: Zoom, Google Meet, Microsoft Teams, Jitsi Meet, Whereby.
 * Solo se admite https:// — no http, javascript, data, file ni ningún otro esquema.
 *
 * H-1 (2026-05-11): se agrega rechazo explícito de caracteres XSS en path/query/fragment.
 * H-6 (2026-05-11): se agrega rechazo de userinfo en la URL (RFC 3986 §3.2.1 depreca user@host).
 */
public final class MeetingUrlValidator {

    // Lista blanca de hosts exactos permitidos (R-46: explícito por seguridad — no wildcard regex).
    // Agregaráse únicamente cuando el CEO apruebe un nuevo proveedor de videoconferencia.
    private static final Set<String> ALLOWED_EXACT_HOSTS = Set.of(
            "zoom.us",
            "meet.google.com",
            "teams.microsoft.com",
            "meet.jit.si",
            "whereby.com"
    );

    // Lista blanca de sufijos de dominio permitidos (para subdominios: *.zoom.us, *.teams.microsoft.com, *.whereby.com)
    private static final Set<String> ALLOWED_DOMAIN_SUFFIXES = Set.of(
            ".zoom.us",
            ".teams.microsoft.com",
            ".whereby.com"
    );

    // Patrón que detecta IPs privadas RFC 1918 + localhost + IPv4 literal cualquiera.
    // Se rechaza cualquier host que sea una IP (no hostname) para prevenir SSRF.
    private static final Pattern IP_PATTERN = Pattern.compile(
            "^(localhost|127\\.\\d+\\.\\d+\\.\\d+|10\\.\\d+\\.\\d+\\.\\d+|" +
            "172\\.(1[6-9]|2\\d|3[01])\\.\\d+\\.\\d+|192\\.168\\.\\d+\\.\\d+|" +
            "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}|\\[.*\\])$",
            Pattern.CASE_INSENSITIVE
    );

    // H-1 (2026-05-11): caracteres XSS en path/query/fragment — literales y percent-encoded.
    // Un atacante podría setear path="/j/abc<script>" o "%3Cscript%3E" y la URL pasaría la
    // validación de host (zoom.us) pero se interpolaría en href= del email sin escape.
    // Esta lista cubre los 4 chars que rompen contexto HTML en atributos: < > " '
    // Nota: URI.getRawPath() preserva el percent-encoding original — se chequean ambas formas.
    private static final Pattern XSS_CHARS_PATTERN = Pattern.compile(
            "[<>\"']|%3[CcEe]|%22|%27",
            Pattern.CASE_INSENSITIVE
    );

    private MeetingUrlValidator() {
        // Utility class — no instanciar
    }

    /**
     * Valida la URL de sesión virtual.
     *
     * @param url URL a validar (puede ser null — null es válido, significa sin URL)
     * @return true si la URL es null (no seteada) O si cumple todos los criterios
     * @throws IllegalArgumentException si la URL no es null pero no supera la validación;
     *         el mensaje es seguro para exponer al cliente (no filtra info interna)
     */
    public static boolean isValid(String url) {
        if (url == null || url.isBlank()) {
            return true; // Null/vacío es válido: el campo es opcional
        }

        URI uri;
        try {
            uri = new URI(url.trim());
        } catch (URISyntaxException e) {
            // H-1 (2026-05-15 fix): URISyntaxException ocurre cuando la URL contiene chars ilegales
            // RFC3986 como < > " — antes de que lleguemos al check XSS explícito (línea ~120).
            // Condición: solo aplicar el mensaje XSS si la URL parece un intento https (empieza
            // con "https://"), ya que en ese contexto los chars XSS en el path/query son la causa
            // real del rechazo. Para otros esquemas (data:, javascript:, http:, ftp:) el rechazo
            // es por scheme inválido → usar el mensaje genérico de proveedor.
            String trimmed = url.trim();
            if (trimmed.toLowerCase().startsWith("https://") && XSS_CHARS_PATTERN.matcher(trimmed).find()) {
                // Bug fix 2026-05-17: mensaje criollo — el usuario no sabe qué son "caracteres en la ruta".
                // Le decimos qué copiarlo directamente desde la aplicación de la videollamada.
                throw new IllegalArgumentException("El link contiene caracteres no válidos. Copialo directamente desde Zoom, Google Meet o Teams.");
            }
            // R-46: no propagamos el mensaje de URISyntaxException — podría filtrar info de URL interna
            throw new IllegalArgumentException(userFacingError());
        }

        // Solo https:// — rechazar javascript:, data:, http:, file:, etc.
        if (!"https".equalsIgnoreCase(uri.getScheme())) {
            throw new IllegalArgumentException(userFacingError());
        }

        // H-6 (2026-05-11): rechazar userinfo (RFC 3986 §3.2.1 — "user@host" deprecado en https).
        // "https://attacker.com@zoom.us/path" → URI.getHost() retorna "zoom.us" (pasa whitelist)
        // pero el navegador puede mostrar "attacker.com" como credencial antes del @.
        // Chrome/Firefox aún aceptan este formato aunque está deprecado — defensa en profundidad.
        if (uri.getUserInfo() != null) {
            throw new IllegalArgumentException("El link no puede contener usuario antes del @.");
        }

        String host = uri.getHost();

        // Host nulo o vacío (ej: URL malformada como "https:///path")
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException(userFacingError());
        }

        // Rechazar IPs literales (IPv4, IPv6, localhost) — previene SSRF a servicios internos
        if (IP_PATTERN.matcher(host).matches()) {
            throw new IllegalArgumentException(userFacingError());
        }

        // H-1 (2026-05-11): rechazar caracteres XSS en path/query/fragment — literales y encoded.
        // La validación de host (whitelist) no cubre el path. Un path como "/j/abc<script>alert(1)</script>"
        // pasaría el whitelist de zoom.us y se interpolaría en href= del email de turno.
        // Segunda capa: BaseEmailLayout.ctaButton aplica HtmlUtils.htmlEscape(url) también
        // (defensa en profundidad — si una capa falla, la otra protege).
        String rawPath = uri.getRawPath();
        String rawQuery = uri.getRawQuery();
        String rawFragment = uri.getRawFragment();
        if ((rawPath != null && XSS_CHARS_PATTERN.matcher(rawPath).find()) ||
            (rawQuery != null && XSS_CHARS_PATTERN.matcher(rawQuery).find()) ||
            (rawFragment != null && XSS_CHARS_PATTERN.matcher(rawFragment).find())) {
            throw new IllegalArgumentException("El link contiene caracteres no permitidos en la ruta.");
        }

        // Verificar contra lista blanca (host exacto)
        String hostLower = host.toLowerCase();
        if (ALLOWED_EXACT_HOSTS.contains(hostLower)) {
            return true;
        }

        // Verificar sufijos de dominio permitidos (subdominios de proveedores en lista blanca)
        for (String suffix : ALLOWED_DOMAIN_SUFFIXES) {
            if (hostLower.endsWith(suffix)) {
                return true;
            }
        }

        // Ninguna regla coincidió — host no permitido
        throw new IllegalArgumentException(userFacingError());
    }

    /**
     * Mensaje de error uniforme y seguro para el cliente.
     * No menciona internals ni la URL rechazada para evitar filtrar información.
     * Criollo y accionable: dice exactamente qué proveedores son válidos y qué hacer.
     */
    public static String userFacingError() {
        // Bug fix 2026-05-17: mensaje anterior usaba "URL de la sesión virtual" (jerga técnica)
        // y listaba proveedores sin decirle al usuario qué hacer. Nuevo mensaje: criollo,
        // accionable ("copiá el link desde..."), lista los proveedores aceptados.
        return "El link no es válido. Copiá el link de la sala desde Zoom, Google Meet, " +
               "Microsoft Teams, Jitsi Meet o Whereby. Debe empezar con https://.";
    }
}
