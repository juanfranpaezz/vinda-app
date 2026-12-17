package com.vinda.vinda.util;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.annotation.PostConstruct;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * JPA AttributeConverter that transparently encrypts/decrypts String columns using AES-256-GCM.
 *
 * S-19: OAuth tokens (access_token, refresh_token) must not be stored in plaintext.
 *
 * Configuration:
 *   vinda.encryption.key (env: ENCRYPTION_KEY) — Base64-encoded 32-byte AES key.
 *   Generate: openssl rand -base64 32
 *
 * If key is not configured (empty/unset), the value is stored in plaintext with a WARNING.
 * This allows dev environments to function without the key while enforcing security in prod.
 *
 * Storage format: "enc:" + Base64(IV_12_BYTES || AES-GCM-CIPHERTEXT_WITH_128BIT_TAG)
 * Legacy plaintext values (no "enc:" prefix) are returned as-is on read.
 *
 * Spring Boot 3.x: this converter is managed by Spring (via @Component), so @Value injection works.
 * JPA discovers it via component scan + @Converter annotation.
 * Use @Convert(converter = EncryptedStringConverter.class) on individual columns.
 */
@Slf4j
@Converter
@Component
public class EncryptedStringConverter implements AttributeConverter<String, String> {

    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final int GCM_IV_LENGTH = 12;   // 96-bit IV (GCM recommendation)
    private static final int GCM_TAG_LENGTH = 128;  // 128-bit authentication tag
    private static final String ENCRYPTED_PREFIX = "enc:";

    @Value("${vinda.encryption.key:}")
    private String encryptionKeyBase64;

    // Q16-2026-05-11: perfil activo para distinguir prod (fail-fast) de dev (warn ruidoso).
    @Value("${spring.profiles.active:dev}")
    private String activeProfiles;

    private SecretKey cachedKey;

    // Q16-2026-05-11: MeterRegistry para exponer métrica plaintext-fallback en Grafana.
    // @Autowired(required=false): en tests sin Actuator el bean no existe — fallback a SimpleMeterRegistry.
    @Autowired(required = false)
    private MeterRegistry meterRegistry;

    @PostConstruct
    void init() {
        cachedKey = loadKey();
        if (cachedKey == null) {
            // Q16-2026-05-11: en producción (perfil "prod"), almacenar tokens en plaintext
            // es una vulnerabilidad crítica (S-19). Fail-fast impide arrancar en modo inseguro.
            // En dev/test, se mantiene el fallback con WARN ruidoso para no romper el entorno local.
            boolean isProd = activeProfiles != null && activeProfiles.contains("prod");
            if (isProd) {
                throw new IllegalStateException(
                    "ENCRYPTION_KEY obligatoria en producción — el backend no arrancará en modo " +
                    "plaintext silencioso. Generá una clave con: openssl rand -base64 32 " +
                    "y seteala como variable de entorno ENCRYPTION_KEY (o vinda.encryption.key).");
            }
            // Dev/test: WARN prominente + métrica para detectar si alguien dejó el fallback activo.
            log.warn("⚠ ENCRYPTION_KEY not configured — PaymentIntegration tokens will be stored " +
                     "in plaintext. Set vinda.encryption.key (env: ENCRYPTION_KEY) before going to production. " +
                     "Generate with: openssl rand -base64 32");
            // Registro de métrica para detectar uso accidental del fallback en ambientes monitoreados.
            MeterRegistry registry = (meterRegistry != null) ? meterRegistry : new SimpleMeterRegistry();
            registry.counter("encryption_fallback_used",
                    "profile", activeProfiles != null ? activeProfiles : "unknown").increment();
        } else {
            log.info("EncryptedStringConverter initialized with AES-256-GCM key.");
        }
    }

    // ==================== AttributeConverter ====================

    @Override
    public String convertToDatabaseColumn(String plaintext) {
        if (plaintext == null) return null;
        if (cachedKey == null) {
            return plaintext; // plaintext storage with warning already logged in @PostConstruct
        }
        try {
            byte[] iv = generateIv();
            byte[] ciphertext = encrypt(plaintext.getBytes(StandardCharsets.UTF_8), cachedKey, iv);

            // Store: IV || CIPHERTEXT (both inside the base64 blob)
            byte[] combined = new byte[iv.length + ciphertext.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(ciphertext, 0, combined, iv.length, ciphertext.length);

            return ENCRYPTED_PREFIX + Base64.getEncoder().encodeToString(combined);
        } catch (Exception e) {
            log.error("Encryption error: {}", e.getMessage(), e);
            throw new IllegalStateException("Failed to encrypt value for storage", e);
        }
    }

    @Override
    public String convertToEntityAttribute(String dbValue) {
        if (dbValue == null) return null;

        // Legacy plaintext values (before encryption was added) — return as-is
        if (!dbValue.startsWith(ENCRYPTED_PREFIX)) {
            return dbValue;
        }

        if (cachedKey == null) {
            log.error("ENCRYPTION_KEY not configured but database contains encrypted value (prefix 'enc:'). " +
                      "Cannot decrypt. Set ENCRYPTION_KEY env var to restore access.");
            return null;
        }

        try {
            String encoded = dbValue.substring(ENCRYPTED_PREFIX.length());
            byte[] combined = Base64.getDecoder().decode(encoded);

            if (combined.length <= GCM_IV_LENGTH) {
                log.error("Encrypted value too short to contain IV — data corrupted.");
                return null;
            }

            byte[] iv = new byte[GCM_IV_LENGTH];
            byte[] ciphertext = new byte[combined.length - GCM_IV_LENGTH];
            System.arraycopy(combined, 0, iv, 0, GCM_IV_LENGTH);
            System.arraycopy(combined, GCM_IV_LENGTH, ciphertext, 0, ciphertext.length);

            byte[] plaintext = decrypt(ciphertext, cachedKey, iv);
            return new String(plaintext, StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.error("Decryption failed (wrong key, corrupted data, or tampered value): {}", e.getMessage());
            return null;
        }
    }

    // ==================== Private helpers ====================

    private SecretKey loadKey() {
        if (encryptionKeyBase64 == null || encryptionKeyBase64.isBlank()) return null;
        try {
            byte[] keyBytes = Base64.getDecoder().decode(encryptionKeyBase64.trim());
            if (keyBytes.length != 32) {
                log.error("ENCRYPTION_KEY must decode to exactly 32 bytes for AES-256 (got {}). " +
                          "Generate with: openssl rand -base64 32", keyBytes.length);
                return null;
            }
            return new SecretKeySpec(keyBytes, "AES");
        } catch (IllegalArgumentException e) {
            log.error("ENCRYPTION_KEY is not valid Base64: {}", e.getMessage());
            return null;
        }
    }

    private byte[] generateIv() {
        byte[] iv = new byte[GCM_IV_LENGTH];
        new SecureRandom().nextBytes(iv);
        return iv;
    }

    private byte[] encrypt(byte[] plaintext, SecretKey key, byte[] iv) throws Exception {
        Cipher cipher = Cipher.getInstance(ALGORITHM);
        cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_LENGTH, iv));
        return cipher.doFinal(plaintext);
    }

    private byte[] decrypt(byte[] ciphertext, SecretKey key, byte[] iv) throws Exception {
        Cipher cipher = Cipher.getInstance(ALGORITHM);
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_LENGTH, iv));
        return cipher.doFinal(ciphertext);
    }
}
