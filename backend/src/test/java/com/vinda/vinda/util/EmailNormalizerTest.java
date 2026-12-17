package com.vinda.vinda.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests unitarios para EmailNormalizer (Q13-2026-05-11).
 *
 * Cubre: dots Gmail, plus-addressing Gmail, proveedores no-Gmail,
 * casos borde (null, blank, sin @).
 */
class EmailNormalizerTest {

    // ─────────────────────────────────────────────────────────────────────────
    // Gmail — dots normalization
    // ─────────────────────────────────────────────────────────────────────────

    @ParameterizedTest(name = "gmail dots: [{0}] → [{1}]")
    @CsvSource({
        "user.name@gmail.com,         username@gmail.com",
        "u.s.e.r@gmail.com,           user@gmail.com",
        "username@gmail.com,          username@gmail.com",   // sin puntos — sin cambio
        "USER.NAME@gmail.com,         username@gmail.com",   // case insensitive
        "user.name@GMAIL.COM,         username@gmail.com",   // dominio uppercase
        "user.name@googlemail.com,    username@googlemail.com", // alias de Gmail
    })
    void gmailDots(String input, String expected) {
        assertThat(EmailNormalizer.normalize(input)).isEqualTo(expected);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Gmail — plus-addressing
    // ─────────────────────────────────────────────────────────────────────────

    @ParameterizedTest(name = "gmail plus: [{0}] → [{1}]")
    @CsvSource({
        "user+tag@gmail.com,          user@gmail.com",
        "user+a@gmail.com,            user@gmail.com",
        "user+b@gmail.com,            user@gmail.com",   // igual que user+a después de normalizar
        "user.name+tag@gmail.com,     username@gmail.com", // dots + plus combinados
        "user+@gmail.com,             user@gmail.com",   // plus al final
    })
    void gmailPlusAddressing(String input, String expected) {
        assertThat(EmailNormalizer.normalize(input)).isEqualTo(expected);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Proveedores no-Gmail — no tocar sub-addresses ni dots
    // ─────────────────────────────────────────────────────────────────────────

    @ParameterizedTest(name = "non-gmail: [{0}] → [{1}]")
    @CsvSource({
        "user.name@outlook.com,       user.name@outlook.com",   // dots preservados
        "user+tag@hotmail.com,        user+tag@hotmail.com",    // plus preservado
        "user.name+tag@yahoo.com,     user.name+tag@yahoo.com", // ambos preservados
        "USER@VINDA.APP,              user@vinda.app",           // solo lowercase
        "  user@vinda.app  ,          user@vinda.app",           // trim
    })
    void nonGmailPreserved(String input, String expected) {
        assertThat(EmailNormalizer.normalize(input)).isEqualTo(expected);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Casos borde
    // ─────────────────────────────────────────────────────────────────────────

    @NullSource
    @ParameterizedTest
    void nullReturnsNull(String input) {
        assertThat(EmailNormalizer.normalize(input)).isNull();
    }

    @Test
    void blankReturnsBlank() {
        assertThat(EmailNormalizer.normalize("   ")).isEmpty();
    }

    @Test
    void noAtSignReturnsLowercaseTrimmed() {
        // Bean Validation rechaza esto antes de llegar al normalizer,
        // pero el normalizer no debe explotar.
        assertThat(EmailNormalizer.normalize("NOTANEMAIL")).isEqualTo("notanemail");
    }

    @Test
    void gmailVariantsResolveToSameAccount() {
        // Caso concreto del CEO: user+a@ y user+b@ deben resolver al mismo local-part
        String variantA = EmailNormalizer.normalize("user.laura+booking@gmail.com");
        String variantB = EmailNormalizer.normalize("userlaura@gmail.com");
        assertThat(variantA).isEqualTo(variantB);
    }
}
