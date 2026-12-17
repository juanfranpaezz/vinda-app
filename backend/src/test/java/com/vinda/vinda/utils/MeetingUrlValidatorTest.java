package com.vinda.vinda.utils;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests unitarios para {@link MeetingUrlValidator}.
 *
 * PENTEST-OFF-04: valida que la lista blanca rechaza todos los vectores de ataque
 * documentados: javascript:, data:, http://, IPs RFC 1918, localhost, hosts arbitrarios.
 * Valida también que los proveedores permitidos y sus subdominios pasan correctamente.
 */
@DisplayName("MeetingUrlValidator — lista blanca de proveedores y rechazo de vectores de ataque")
class MeetingUrlValidatorTest {

    // ─── Casos válidos: deben retornar true sin excepción ───────────────────────

    @ParameterizedTest(name = "Proveedor permitido: {0}")
    @ValueSource(strings = {
            "https://zoom.us/j/123456789",
            "https://us06web.zoom.us/j/987654321",   // subdominio *.zoom.us
            "https://meet.google.com/abc-defg-hij",
            "https://teams.microsoft.com/l/meetup-join/...",
            "https://company.teams.microsoft.com/meet", // subdominio *.teams.microsoft.com
            "https://meet.jit.si/MiReunion",
            "https://whereby.com/mi-sala",
            "https://mycompany.whereby.com/sala",      // subdominio *.whereby.com
    })
    @DisplayName("Proveedores en lista blanca → true")
    void allowedProviders_returnsTrue(String url) {
        assertThat(MeetingUrlValidator.isValid(url)).isTrue();
    }

    @Test
    @DisplayName("null → true (campo opcional, sin URL es válido)")
    void nullUrl_returnsTrue() {
        assertThat(MeetingUrlValidator.isValid(null)).isTrue();
    }

    @Test
    @DisplayName("blank → true (campo opcional)")
    void blankUrl_returnsTrue() {
        assertThat(MeetingUrlValidator.isValid("   ")).isTrue();
    }

    // ─── Esquemas no permitidos: deben lanzar IllegalArgumentException ────────

    @ParameterizedTest(name = "Esquema peligroso rechazado: {0}")
    @ValueSource(strings = {
            "javascript:alert(1)",
            "data:text/html,<script>alert(1)</script>",
            "http://zoom.us/j/123",        // http sin TLS rechazado
            "file:///etc/passwd",
            "ftp://zoom.us/",
    })
    @DisplayName("Esquemas no https → IllegalArgumentException")
    void nonHttpsSchemes_throws(String url) {
        // BUG-4 fix 2026-05-17: mensaje actualizado a criollo ("El link no es válido...").
        // El comportamiento de seguridad no cambió — solo el string amigable.
        assertThatThrownBy(() -> MeetingUrlValidator.isValid(url))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("El link no es válido");
    }

    // ─── IPs y localhost: deben lanzar IllegalArgumentException ──────────────

    @ParameterizedTest(name = "IP/localhost rechazado: {0}")
    @ValueSource(strings = {
            "https://127.0.0.1/meet",
            "https://localhost/sala",
            "https://10.0.0.1/meet",       // RFC 1918 clase A
            "https://172.16.0.1/meet",     // RFC 1918 clase B
            "https://192.168.1.100/meet",  // RFC 1918 clase C
            "https://8.8.8.8/meet",        // IP pública literal — también rechazada (SSRF)
    })
    @DisplayName("IPs literales y localhost → IllegalArgumentException (previene SSRF)")
    void ipAndLocalhost_throws(String url) {
        // BUG-4 fix 2026-05-17: mensaje actualizado a criollo ("El link no es válido...").
        assertThatThrownBy(() -> MeetingUrlValidator.isValid(url))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("El link no es válido");
    }

    // ─── Hosts arbitrarios (phishing): deben lanzar IllegalArgumentException ──

    @ParameterizedTest(name = "Host fuera de lista blanca rechazado: {0}")
    @ValueSource(strings = {
            "https://evil.com/meet",
            "https://zoom.us.evil.com/j/123",  // IDN homograph / typosquat
            "https://fakemeet.google.com/abc",  // No es *.google.com — google.com no está en lista blanca, solo meet.google.com
            "https://myzoom.us/j/123",          // Contiene "zoom.us" pero no es el host correcto
    })
    @DisplayName("Hosts fuera de lista blanca → IllegalArgumentException")
    void unknownHosts_throws(String url) {
        // BUG-4 fix 2026-05-17: mensaje actualizado a criollo ("El link no es válido...").
        assertThatThrownBy(() -> MeetingUrlValidator.isValid(url))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("El link no es válido");
    }

    // ─── Mensaje de error uniforme ────────────────────────────────────────────

    @Test
    @DisplayName("Mensaje de error no expone internals — contiene texto amigable")
    void errorMessage_isFriendly() {
        // BUG-4 fix 2026-05-17: userFacingError() fue refactorizado a criollo accionable.
        // "proveedor permitido" reemplazado por "El link no es válido"; Zoom y Google Meet siguen presentes.
        assertThatThrownBy(() -> MeetingUrlValidator.isValid("javascript:alert(1)"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("El link no es válido")
                .hasMessageContaining("Zoom")
                .hasMessageContaining("Google Meet");
    }

    @Test
    @DisplayName("userFacingError() contiene proveedores esperados")
    void userFacingError_containsProviders() {
        String msg = MeetingUrlValidator.userFacingError();
        assertThat(msg).contains("Zoom", "Google Meet", "Microsoft Teams", "Jitsi", "Whereby");
    }

    // ─── H-1: caracteres XSS en path/query/fragment ──────────────────────────

    @ParameterizedTest(name = "XSS en path/query/fragment rechazado (literal): {0}")
    @ValueSource(strings = {
            "https://zoom.us/j/<script>alert(1)</script>",        // < > literales en path
            "https://zoom.us/j/abc\"onload=\"alert(1)",           // comilla doble literal
            "https://zoom.us/j/abc'onload='alert(1)",             // comilla simple literal
            "https://meet.google.com/abc?x=<img src=x onerror=alert(1)>",  // < > en query
            "https://zoom.us/j/abc#<fragment>",                   // < > en fragment
    })
    @DisplayName("H-1: caracteres XSS literales en path/query/fragment → IllegalArgumentException")
    void xssLiteralCharsInPath_throws(String url) {
        // BUG-4 fix 2026-05-17: chars < > " son ilegales en URI (RFC 3986) → URISyntaxException →
        // mensaje "El link contiene caracteres no válidos". Chars ' son legales en URI path →
        // pasan el parse y llegan al XSS_CHARS_PATTERN check → "El link contiene caracteres no
        // permitidos en la ruta". Ambos mensajes comienzan con "El link contiene caracteres no" —
        // usamos esa substring como aserción común para cubrir ambos caminos.
        assertThatThrownBy(() -> MeetingUrlValidator.isValid(url))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("El link contiene caracteres no");
    }

    @ParameterizedTest(name = "XSS en path/query/fragment rechazado (percent-encoded): {0}")
    @ValueSource(strings = {
            "https://zoom.us/j/abc%3Cscript%3Ealert(1)%3C/script%3E",  // %3C = <, %3E = >
            "https://zoom.us/j/abc%3cscript%3e",                         // lowercase encoding
            "https://zoom.us/j/abc%22onerror%22",                        // %22 = "
            "https://meet.google.com/abc?x=%27payload%27",               // %27 = '
    })
    @DisplayName("H-1: caracteres XSS percent-encoded en path/query/fragment → IllegalArgumentException")
    void xssEncodedCharsInPath_throws(String url) {
        assertThatThrownBy(() -> MeetingUrlValidator.isValid(url))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("caracteres no permitidos");
    }

    @ParameterizedTest(name = "Path limpio sin caracteres XSS sigue siendo válido: {0}")
    @ValueSource(strings = {
            "https://zoom.us/j/123456789?pwd=AbCdEfGhIjKlMnOpQ",   // path + query sin XSS
            "https://meet.google.com/abc-defg-hij",                   // path alfanumérico
            "https://us06web.zoom.us/j/987?pwd=mypassword123",       // subdominio + query OK
    })
    @DisplayName("H-1: paths limpios (sin XSS) siguen pasando la validación")
    void cleanPaths_stillValid(String url) {
        assertThat(MeetingUrlValidator.isValid(url)).isTrue();
    }

    // ─── H-6: userinfo en URL ─────────────────────────────────────────────────

    @ParameterizedTest(name = "Userinfo rechazado: {0}")
    @ValueSource(strings = {
            "https://attacker.com@zoom.us/j/123",               // host spoofing via userinfo
            "https://evil@meet.google.com/abc-defg-hij",        // userinfo en proveedor real
            "https://user:password@zoom.us/j/999",              // credenciales en URL
            "https://admin@whereby.com/sala",                   // userinfo con username solo
    })
    @DisplayName("H-6: userinfo en URL (user@host) → IllegalArgumentException")
    void userinfoUrl_throws(String url) {
        assertThatThrownBy(() -> MeetingUrlValidator.isValid(url))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("usuario antes del @");
    }
}
