package com.vinda.vinda.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Verifies MercadoPago webhook signatures.
 *
 * MP sends x-signature header with format: ts=TIMESTAMP,v1=HASH
 * The hash is HMAC-SHA256 of "id:PAYMENT_ID;request-id:REQUEST_ID;ts:TIMESTAMP;"
 * using the webhook secret as the key.
 *
 * Reference: https://www.mercadopago.com.ar/developers/en/docs/your-integrations/notifications/webhooks
 */
@Slf4j
@Component
public class MercadoPagoWebhookVerifier {

    @Value("${mercadopago.webhook-secret:}")
    private String webhookSecret;

    /**
     * Verifies the webhook signature from MercadoPago.
     *
     * @param xSignature  value of x-signature header (e.g. "ts=1234567890,v1=abc123...")
     * @param xRequestId  value of x-request-id header
     * @param dataId      payment ID from body or query param
     * @return true if signature is valid or if webhook secret is not configured (backwards compat)
     */
    public boolean verify(String xSignature, String xRequestId, String dataId) {
        if (webhookSecret == null || webhookSecret.isBlank()) {
            // SEC-05: Reject ALL webhooks when secret is not configured.
            // Accepting webhooks without verification allows forged payment callbacks.
            log.warn("MP_WEBHOOK_SECRET not configured — rejecting webhook request. " +
                     "Set mercadopago.webhook-secret (env: MP_WEBHOOK_SECRET) to enable MercadoPago webhooks.");
            return false;
        }

        if (xSignature == null || xSignature.isBlank()) {
            log.warn("MP webhook received without x-signature header — rejecting");
            return false;
        }

        String timestamp = extractField(xSignature, "ts");
        String v1Hash = extractField(xSignature, "v1");

        if (timestamp == null || v1Hash == null) {
            log.warn("MP webhook x-signature malformed: {}", xSignature);
            return false;
        }

        // MP M-03: Reject webhooks older than 5 minutes to prevent replay attacks.
        // The timestamp in x-signature is Unix epoch seconds (MP spec).
        // We return true here (not false) so MP does not retry — the event is intentionally ignored.
        if (!isTimestampWithinWindow(timestamp)) {
            log.warn("MP webhook rejected: timestamp {} is outside the 5-minute replay window", timestamp);
            return false;
        }

        // PENTEST-B02 (2026-04-21): require at least one of dataId or xRequestId.
        // Without both, manifest degrades to "ts:X;" and HMAC collision resistance weakens —
        // an attacker controlling only the timestamp could precompute signatures.
        // Reject to fail-closed; legitimate MP webhooks always include at least one ID.
        boolean hasDataId = dataId != null && !dataId.isBlank();
        boolean hasRequestId = xRequestId != null && !xRequestId.isBlank();
        if (!hasDataId && !hasRequestId) {
            log.warn("MP webhook rejected: both dataId and x-request-id are null/blank — " +
                     "HMAC manifest would degrade (PENTEST-B02)");
            return false;
        }

        // Build the manifest string per MP spec:
        // "id:PAYMENT_ID;request-id:REQUEST_ID;ts:TIMESTAMP;"
        String manifest = buildManifest(dataId, xRequestId, timestamp);

        try {
            String computedHash = computeHmacSha256(manifest, webhookSecret);
            // F4-11 (2026-05-06): constant-time compare — prevents timing-side-channel attacks
            // that would otherwise let an attacker recover the expected HMAC byte-by-byte by
            // measuring response latency. Both sides lowercased so the compare is case-insensitive
            // (MP can emit upper or lower hex) AND constant-time (MessageDigest.isEqual short-circuits
            // ONLY on length mismatch, never on content). Replaces equalsIgnoreCase().
            byte[] computedBytes = computedHash.getBytes(StandardCharsets.UTF_8);
            byte[] receivedBytes = v1Hash.toLowerCase().getBytes(StandardCharsets.UTF_8);
            boolean valid = MessageDigest.isEqual(computedBytes, receivedBytes);
            if (!valid) {
                log.warn("MP webhook signature mismatch — possible forgery. " +
                         "Expected hash does not match v1 from x-signature.");
            }
            return valid;
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            log.error("MP webhook signature computation error: {}", e.getMessage(), e);
            return false;
        }
    }

    /**
     * MP M-03: Validates the webhook timestamp is within a 5-minute window.
     * Timestamp is Unix epoch seconds as a string (MP spec).
     * Returns false if the timestamp is missing, malformed, or too old.
     */
    private boolean isTimestampWithinWindow(String timestamp) {
        try {
            long tsSeconds = Long.parseLong(timestamp);
            long nowSeconds = System.currentTimeMillis() / 1000L;
            long diffSeconds = Math.abs(nowSeconds - tsSeconds);
            return diffSeconds <= 300; // 5 minutes
        } catch (NumberFormatException e) {
            log.warn("MP webhook x-signature ts field is not a valid number: {}", timestamp);
            return false;
        }
    }

    /**
     * Builds the manifest string that MP uses to compute the HMAC.
     * Fields are optional — only include non-null/non-blank values.
     */
    private String buildManifest(String dataId, String requestId, String timestamp) {
        StringBuilder sb = new StringBuilder();
        if (dataId != null && !dataId.isBlank()) {
            sb.append("id:").append(dataId).append(";");
        }
        if (requestId != null && !requestId.isBlank()) {
            sb.append("request-id:").append(requestId).append(";");
        }
        if (timestamp != null && !timestamp.isBlank()) {
            sb.append("ts:").append(timestamp).append(";");
        }
        return sb.toString();
    }

    /**
     * Computes HMAC-SHA256 of the message using the given key, returns lowercase hex.
     */
    private String computeHmacSha256(String message, String key)
            throws NoSuchAlgorithmException, InvalidKeyException {
        Mac mac = Mac.getInstance("HmacSHA256");
        SecretKeySpec secretKey = new SecretKeySpec(
                key.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        mac.init(secretKey);
        byte[] hash = mac.doFinal(message.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(hash);
    }

    /**
     * Extracts a field value from "key1=val1,key2=val2" format.
     * Returns null if field not found.
     */
    private String extractField(String header, String fieldName) {
        for (String part : header.split(",")) {
            String trimmed = part.trim();
            if (trimmed.startsWith(fieldName + "=")) {
                return trimmed.substring(fieldName.length() + 1);
            }
        }
        return null;
    }
}
