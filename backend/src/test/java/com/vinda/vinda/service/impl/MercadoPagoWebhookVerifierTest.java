package com.vinda.vinda.service.impl;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for MercadoPagoWebhookVerifier.
 *
 * Critical: This verifies HMAC-SHA256 signatures on payment webhooks.
 * A bug here allows forged payment callbacks (fake payment acceptance).
 *
 * Reference: https://www.mercadopago.com.ar/developers/en/docs/your-integrations/notifications/webhooks
 */
@DisplayName("MercadoPagoWebhookVerifier — Payment Webhook Security")
class MercadoPagoWebhookVerifierTest {

    private MercadoPagoWebhookVerifier verifier;

    private static final String TEST_SECRET = "test-webhook-secret-12345";
    private static final String PAYMENT_ID = "12345678";
    private static final String REQUEST_ID = "req-abc-123";
    // Dynamic timestamp — must be within the 5-minute replay window (MP M-03 protection)
    private static final String TIMESTAMP = String.valueOf(System.currentTimeMillis() / 1000L);
    // Static old timestamp for replay-attack tests (year 2024, always outside window)
    private static final String OLD_TIMESTAMP = "1712345678";

    @BeforeEach
    void setUp() {
        verifier = new MercadoPagoWebhookVerifier();
        ReflectionTestUtils.setField(verifier, "webhookSecret", TEST_SECRET);
    }

    /**
     * Computes HMAC-SHA256 in same way MercadoPago does, for test data generation.
     */
    private String computeExpectedHash(String dataId, String requestId, String timestamp) throws Exception {
        StringBuilder manifest = new StringBuilder();
        if (dataId != null && !dataId.isBlank()) manifest.append("id:").append(dataId).append(";");
        if (requestId != null && !requestId.isBlank()) manifest.append("request-id:").append(requestId).append(";");
        if (timestamp != null && !timestamp.isBlank()) manifest.append("ts:").append(timestamp).append(";");

        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(TEST_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] hash = mac.doFinal(manifest.toString().getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(hash);
    }

    // ──── Valid signature ─────────────────────────────────────────────────────

    @Nested
    @DisplayName("Valid signatures")
    class ValidSignatures {

        @Test
        @DisplayName("Valid signature with all fields — returns true")
        void validSignature_returnsTrue() throws Exception {
            String hash = computeExpectedHash(PAYMENT_ID, REQUEST_ID, TIMESTAMP);
            String xSignature = "ts=" + TIMESTAMP + ",v1=" + hash;

            assertThat(verifier.verify(xSignature, REQUEST_ID, PAYMENT_ID)).isTrue();
        }

        @Test
        @DisplayName("Valid signature with null requestId — returns true")
        void validSignature_nullRequestId_returnsTrue() throws Exception {
            String hash = computeExpectedHash(PAYMENT_ID, null, TIMESTAMP);
            String xSignature = "ts=" + TIMESTAMP + ",v1=" + hash;

            assertThat(verifier.verify(xSignature, null, PAYMENT_ID)).isTrue();
        }

        @Test
        @DisplayName("Valid signature with null dataId — returns true")
        void validSignature_nullDataId_returnsTrue() throws Exception {
            String hash = computeExpectedHash(null, REQUEST_ID, TIMESTAMP);
            String xSignature = "ts=" + TIMESTAMP + ",v1=" + hash;

            assertThat(verifier.verify(xSignature, REQUEST_ID, null)).isTrue();
        }
    }

    // ──── Invalid / tampered signatures ──────────────────────────────────────

    @Nested
    @DisplayName("Invalid / tampered signatures")
    class InvalidSignatures {

        @Test
        @DisplayName("Tampered hash — returns false")
        void tamperedHash_returnsFalse() {
            String xSignature = "ts=" + TIMESTAMP + ",v1=deadbeefdeadbeefdeadbeefdeadbeef";

            assertThat(verifier.verify(xSignature, REQUEST_ID, PAYMENT_ID)).isFalse();
        }

        @Test
        @DisplayName("Modified payment ID — returns false (manifest mismatch)")
        void modifiedPaymentId_returnsFalse() throws Exception {
            // Hash was computed for PAYMENT_ID, but we pass a different ID
            String hash = computeExpectedHash(PAYMENT_ID, REQUEST_ID, TIMESTAMP);
            String xSignature = "ts=" + TIMESTAMP + ",v1=" + hash;

            assertThat(verifier.verify(xSignature, REQUEST_ID, "99999999")).isFalse();
        }

        @Test
        @DisplayName("Null xSignature header — returns false")
        void nullSignatureHeader_returnsFalse() {
            assertThat(verifier.verify(null, REQUEST_ID, PAYMENT_ID)).isFalse();
        }

        @Test
        @DisplayName("Empty xSignature header — returns false")
        void emptySignatureHeader_returnsFalse() {
            assertThat(verifier.verify("", REQUEST_ID, PAYMENT_ID)).isFalse();
        }

        @Test
        @DisplayName("Malformed xSignature (missing ts and v1) — returns false")
        void malformedSignature_returnsFalse() {
            assertThat(verifier.verify("garbage-header", REQUEST_ID, PAYMENT_ID)).isFalse();
        }

        @Test
        @DisplayName("xSignature with ts but no v1 — returns false")
        void signatureWithTsOnly_returnsFalse() {
            assertThat(verifier.verify("ts=" + TIMESTAMP, REQUEST_ID, PAYMENT_ID)).isFalse();
        }
    }

    // ──── Unconfigured webhook secret ─────────────────────────────────────────

    @Nested
    @DisplayName("Unconfigured webhook secret (SEC-05)")
    class UnconfiguredSecret {

        @Test
        @DisplayName("Empty secret — rejects ALL webhooks (fail-secure)")
        void emptySecret_rejectsWebhook() throws Exception {
            // Override secret to empty
            ReflectionTestUtils.setField(verifier, "webhookSecret", "");

            // Even a valid-looking signature should be rejected
            String hash = computeExpectedHash(PAYMENT_ID, REQUEST_ID, TIMESTAMP);
            String xSignature = "ts=" + TIMESTAMP + ",v1=" + hash;

            assertThat(verifier.verify(xSignature, REQUEST_ID, PAYMENT_ID)).isFalse();
        }

        @Test
        @DisplayName("Null secret — rejects ALL webhooks (fail-secure)")
        void nullSecret_rejectsWebhook() {
            ReflectionTestUtils.setField(verifier, "webhookSecret", null);

            assertThat(verifier.verify("ts=" + TIMESTAMP + ",v1=abc", REQUEST_ID, PAYMENT_ID)).isFalse();
        }
    }
}
