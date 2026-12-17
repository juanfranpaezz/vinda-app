package com.vinda.vinda.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.service.PaypalPaymentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Public HTTP endpoint for PayPal webhook events (PP-T6 2026-05-06).
 *
 * POST /api/paypal/webhook — receives server-to-server notifications from PayPal.
 * No JWT required: this endpoint is called by PayPal's servers, not by browser clients.
 * Security is enforced by signature verification inside PaypalWebhookVerifier (PP-T4,
 * real fail-closed impl: calls PayPal /v1/notifications/verify-webhook-signature).
 *
 * ALWAYS returns HTTP 200 OK, even on invalid/unverifiable events.
 * Rationale: non-2xx responses trigger PayPal's retry mechanism (up to 3 days of retries).
 * For forged/invalid webhooks we want a silent discard, not a retry storm.
 * The service layer logs WARN for signature failures; the controller stays silent.
 *
 * Raw body contract: the 'rawBody' String is passed to processWebhookEvent BEFORE any
 * Jackson deserialization of its content. This preserves byte-for-byte integrity required
 * by the HMAC-based signature verification. If Spring deserializes the body into a DTO
 * first, JSON pretty-printing / key reordering may break the HMAC.
 * See: https://developer.paypal.com/api/rest/webhooks/
 */
@Slf4j
@RestController
@RequestMapping("/api/paypal")
@RequiredArgsConstructor
public class PaypalWebhookController {

    private final PaypalPaymentService paypalPaymentService;
    private final ObjectMapper objectMapper;

    /**
     * Receives a PayPal webhook event.
     *
     * Extraction order (deliberate):
     *   1. Parse rawBody → JsonNode (needed to extract eventType).
     *   2. Validate required headers are present — silent reject if any are missing.
     *   3. Delegate to service (which calls verifier before any DB mutation).
     *
     * Headers are read case-insensitively by Spring (@RequestHeader). PayPal documents them
     * in uppercase (PAYPAL-AUTH-ALGO) but HTTP headers are case-insensitive (RFC 7230 §3.2).
     *
     * @param rawBody          full webhook JSON body as string — preserved byte-for-byte for sig verify
     * @param authAlgo         PAYPAL-AUTH-ALGO header
     * @param certUrl          PAYPAL-CERT-URL header
     * @param transmissionId   PAYPAL-TRANSMISSION-ID header
     * @param transmissionSig  PAYPAL-TRANSMISSION-SIG header
     * @param transmissionTime PAYPAL-TRANSMISSION-TIME header
     * @return 200 OK always (non-2xx would trigger PayPal retries — PP-T6 design decision)
     */
    @PostMapping("/webhook")
    public ResponseEntity<Void> handleWebhook(
            // required=false: allows Spring to pass null instead of throwing 400 when body is empty.
            // Guard below rejects null/blank bodies with 200 (not 4xx) — no info leak, no retry trigger.
            @RequestBody(required = false) String rawBody,
            @RequestHeader(value = "paypal-auth-algo", required = false) String authAlgo,
            @RequestHeader(value = "paypal-cert-url", required = false) String certUrl,
            @RequestHeader(value = "paypal-transmission-id", required = false) String transmissionId,
            @RequestHeader(value = "paypal-transmission-sig", required = false) String transmissionSig,
            @RequestHeader(value = "paypal-transmission-time", required = false) String transmissionTime) {

        // Early reject: empty or blank body cannot be verified — discard silently.
        // No 4xx: PayPal should NOT retry an empty-body request.
        if (rawBody == null || rawBody.isBlank()) {
            log.warn("PayPal webhook received with empty body — discarding silently");
            return ResponseEntity.ok().build();
        }

        // Required header validation: all 5 PAYPAL-* headers must be present.
        // If any are missing, the signature verification in PP-T4 would fail-closed anyway,
        // but we short-circuit here to avoid the unnecessary DB query to resolve the company.
        // Silent 200 — not 4xx — to avoid leaking which header was missing (info disclosure).
        if (isBlank(authAlgo) || isBlank(certUrl)
                || isBlank(transmissionId) || isBlank(transmissionSig) || isBlank(transmissionTime)) {
            log.warn("PayPal webhook missing required transmission header(s) — "
                    + "authAlgo={} certUrl={} transmissionId={} — discarding silently",
                    maskPresence(authAlgo), maskPresence(certUrl), maskPresence(transmissionId));
            return ResponseEntity.ok().build();
        }

        // Parse body → JsonNode to extract event type.
        // We parse here (not in the service) so the controller can log eventType for observability
        // while still passing rawBody (unparsed string) to the service for signature verification.
        JsonNode payload;
        String eventType;
        try {
            payload = objectMapper.readTree(rawBody);
            eventType = payload.path("event_type").asText(null);
        } catch (Exception e) {
            log.warn("PayPal webhook body is not valid JSON — discarding silently. error={}",
                    e.getMessage());
            return ResponseEntity.ok().build();
        }

        // INFO level with masked transmissionId (not PII but not necessary in prod logs either).
        // Body content is NOT logged — it can contain payer email (PII) and order IDs.
        log.info("PayPal webhook received — eventType={} transmissionId={}",
                eventType, transmissionId);

        try {
            // Delegate to service. The service calls PaypalWebhookVerifier (PP-T4 real, fail-closed)
            // before any DB state mutation. If verification fails, the service returns silently.
            paypalPaymentService.processWebhookEvent(
                    eventType, payload, rawBody,
                    authAlgo, certUrl, transmissionId, transmissionSig, transmissionTime);

        } catch (Exception e) {
            // Catch ALL exceptions: if the service throws (network error contacting PayPal verify,
            // unexpected NPE, etc.) we still return 200. Rationale:
            //   - Non-2xx → PayPal retries the same webhook → if the error is transient, the next
            //     retry will work; but if it's a permanent error, we get a retry storm.
            //   - V1.0 alpha-Laura: better to silently lose a webhook than to get 3 days of retries.
            //   - PayPal dedup is also the caller's responsibility (ProcessedWebhookEvent table, PP-T5).
            log.error("PayPal webhook processing threw exception — eventType={} transmissionId={} — "
                    + "returning 200 to prevent retry storm. error={}",
                    eventType, transmissionId, e.getMessage(), e);
        }

        return ResponseEntity.ok().build();
    }

    // ==================== Private helpers ====================

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    /**
     * Returns "present" or "MISSING" for log output.
     * Does NOT log header values — they may contain opaque tokens.
     * Multi-tenant: no company data in this method.
     */
    private static String maskPresence(String value) {
        return (value != null && !value.isBlank()) ? "present" : "MISSING";
    }
}
