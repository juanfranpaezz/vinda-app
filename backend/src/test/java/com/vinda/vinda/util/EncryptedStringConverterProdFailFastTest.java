package com.vinda.vinda.util;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatNoException;

/**
 * Tests unitarios para EncryptedStringConverter fail-fast (Q16-2026-05-11).
 *
 * Verifica:
 *  - Prod sin ENCRYPTION_KEY → IllegalStateException al arrancar.
 *  - Dev sin ENCRYPTION_KEY → no lanza excepción (fallback warn ruidoso).
 *  - Prod con ENCRYPTION_KEY válida → arranque OK.
 */
class EncryptedStringConverterProdFailFastTest {

    @Test
    void prodWithoutEncryptionKey_shouldFailFast() {
        EncryptedStringConverter converter = new EncryptedStringConverter();
        // Simular perfil prod sin clave
        ReflectionTestUtils.setField(converter, "encryptionKeyBase64", "");
        ReflectionTestUtils.setField(converter, "activeProfiles", "prod");

        assertThatThrownBy(converter::init)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ENCRYPTION_KEY obligatoria en producción");
    }

    @Test
    void devWithoutEncryptionKey_shouldNotThrow() {
        EncryptedStringConverter converter = new EncryptedStringConverter();
        // Simular perfil dev sin clave — debe WARN pero no lanzar
        ReflectionTestUtils.setField(converter, "encryptionKeyBase64", "");
        ReflectionTestUtils.setField(converter, "activeProfiles", "dev");

        assertThatNoException().isThrownBy(converter::init);
    }

    @Test
    void prodWithValidKey_shouldInitializeOk() {
        EncryptedStringConverter converter = new EncryptedStringConverter();
        // Clave de 32 bytes exactos para AES-256 (Base64 de "abcdefghijklmnopqrstuvwxyzabcdef")
        // Generada con: byte[32] con chars a-z ciclados → 44 chars Base64 con '=' padding
        String validKey = "YWJjZGVmZ2hpamtsbW5vcHFyc3R1dnd4eXphYmNkZWY="; // exactamente 32 bytes
        ReflectionTestUtils.setField(converter, "encryptionKeyBase64", validKey);
        ReflectionTestUtils.setField(converter, "activeProfiles", "prod");

        assertThatNoException().isThrownBy(converter::init);
    }
}
