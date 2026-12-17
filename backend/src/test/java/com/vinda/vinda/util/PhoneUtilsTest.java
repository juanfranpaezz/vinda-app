package com.vinda.vinda.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for PhoneUtils — Argentine phone normalization and WhatsApp URL generation.
 */
class PhoneUtilsTest {

    // ─────────────────────────────────────────────────────────────────────────
    // toWhatsAppNumber
    // ─────────────────────────────────────────────────────────────────────────

    @ParameterizedTest(name = "normalize [{0}] → [{1}]")
    @CsvSource({
        // GBA formats
        "+54 9 11 1234-5678,  5491112345678",
        "011-1234-5678,       5491112345678",
        "01112345678,         5491112345678",
        "1112345678,          5491112345678",
        "15-1234-5678,        5491112345678",
        "1512345678,          5491112345678",
        // Already normalized (E.164 — 13 digits starting with 549)
        "5491112345678,       5491112345678",
        "5493517654321,       5493517654321",
        // Interior (Córdoba area 351)
        "3512345678,          5493512345678",
        "0351-234-5678,       5493512345678",
        // Plain 8-digit (GBA assumption)
        "12345678,            5491112345678",
    })
    void toWhatsAppNumber_normalizes(String raw, String expected) {
        // Remove spaces from expected (CsvSource trims but we add extras for readability)
        String exp = expected.replaceAll("\\s+", "");
        assertThat(PhoneUtils.toWhatsAppNumber(raw)).isEqualTo(exp);
    }

    @Test
    void toWhatsAppNumber_alreadyE164_returnsAsIs() {
        assertThat(PhoneUtils.toWhatsAppNumber("5491112345678")).isEqualTo("5491112345678");
    }

    @Test
    void toWhatsAppNumber_withPlusPrefix_normalizes() {
        // +54 becomes 54 after stripping non-digits
        assertThat(PhoneUtils.toWhatsAppNumber("+5491112345678")).isEqualTo("5491112345678");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  ", "abc", "---"})
    void toWhatsAppNumber_invalidInput_returnsNull(String input) {
        assertThat(PhoneUtils.toWhatsAppNumber(input)).isNull();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // buildWhatsAppUrl
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    void buildWhatsAppUrl_validPhoneAndMessage_returnsEncodedUrl() {
        String url = PhoneUtils.buildWhatsAppUrl("1112345678", "Hola mundo");
        assertThat(url).startsWith("https://wa.me/5491112345678?text=");
        assertThat(url).contains("Hola+mundo");
    }

    @Test
    void buildWhatsAppUrl_validPhoneNoMessage_returnsUrlWithoutText() {
        String url = PhoneUtils.buildWhatsAppUrl("1112345678", null);
        assertThat(url).isEqualTo("https://wa.me/5491112345678");
    }

    @Test
    void buildWhatsAppUrl_invalidPhone_returnsNull() {
        assertThat(PhoneUtils.buildWhatsAppUrl(null, "hola")).isNull();
        assertThat(PhoneUtils.buildWhatsAppUrl("", "hola")).isNull();
        assertThat(PhoneUtils.buildWhatsAppUrl("abc", "hola")).isNull();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // buildReminderUrl
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    void buildReminderUrl_allFields_containsRequiredText() {
        String url = PhoneUtils.buildReminderUrl(
                "1112345678",
                "Juan",
                "Peluqueria Sol",
                "15/04/2026",
                "10:30",
                "Corte",
                "Ana");

        assertThat(url).isNotNull();
        assertThat(url).startsWith("https://wa.me/5491112345678?text=");
        // URL-encoded content should contain key terms
        assertThat(url).contains("Juan");
        assertThat(url).contains("Peluqueria+Sol");
        assertThat(url).contains("Corte");
        assertThat(url).contains("Ana");
    }

    @Test
    void buildReminderUrl_nullPhone_returnsNull() {
        String url = PhoneUtils.buildReminderUrl(null, "Juan", "Biz", "01/01", "10:00", null, null);
        assertThat(url).isNull();
    }

    @Test
    void buildReminderUrl_nullServiceAndProfessional_omitsOptionalFields() {
        String url = PhoneUtils.buildReminderUrl(
                "1112345678", "Maria", "Gym", "01/04/2026", "09:00", null, null);
        assertThat(url).isNotNull();
        // Should still produce a valid URL
        assertThat(url).startsWith("https://wa.me/");
    }

    // ─────────────────────────────────────────────────────────────────────────
    // buildClientToBusinessUrl
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    void buildClientToBusinessUrl_validPhone_containsMessage() {
        String url = PhoneUtils.buildClientToBusinessUrl(
                "1112345678", "Gym Central", "10/04/2026", "15:00");

        assertThat(url).isNotNull();
        assertThat(url).startsWith("https://wa.me/5491112345678?text=");
        assertThat(url).contains("Gym+Central");
    }

    @Test
    void buildClientToBusinessUrl_invalidPhone_returnsNull() {
        assertThat(PhoneUtils.buildClientToBusinessUrl(null, "Biz", "01/01", "09:00")).isNull();
    }
}
