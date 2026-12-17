package com.vinda.vinda.service.paypal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Real PayPal Webhooks v1 signature verifier (PP-T4 2026-05-06).
 *
 * Replaces the PP-T3 stub that always returned true (fail-open).
 * This implementation is fail-CLOSED: any error (missing headers, network timeout,
 * FAILURE status, malformed response, SSRF-blocked certUrl) returns false.
 *
 * Verification flow (PayPal Webhooks v1 REST):
 *   1. Caller passes the 5 transmission headers (PAYPAL-AUTH-ALGO, PAYPAL-CERT-URL,
 *      PAYPAL-TRANSMISSION-ID, PAYPAL-TRANSMISSION-SIG, PAYPAL-TRANSMISSION-TIME) +
 *      the raw JSON body + the company's webhook_id.
 *   2. This component calls POST /v1/notifications/verify-webhook-signature via PaypalApiClient.
 *   3. PayPal performs RSA-SHA256 verification server-side and returns {"verification_status":"SUCCESS"|"FAILURE"}.
 *   4. Only "SUCCESS" returns true. Everything else returns false.
 *
 * Why server-side PayPal verify instead of local RSA:
 *   - PP-T0 PoC confirmed the endpoint is operational (14_verify_signature.json → FAILURE for forged sig).
 *   - PayPal manages cert rotation server-side — VINDA doesn't need to cache/download certs.
 *   - Reduces PP-T4 scope by 0.5-1 day-AI vs local RSA (PP_T0_REPORT.md §3.1).
 *
 * Security invariants:
 *   - Fail-closed: return false on ANY deviation from happy path.
 *   - Missing webhook_id (Company.paypalWebhookId == null): immediately return false.
 *   - certUrl SSRF guard enforced inside PaypalApiClient.isCertUrlAllowed().
 *   - Missing or blank required headers: return false before calling PayPal.
 *   - No logging of transmissionSig or rawBody contents in non-DEBUG mode.
 *
 * Idempotency / replay: transmissionId uniqueness check is NOT done here.
 *   ProcessedWebhookEvent dedup in PaypalPaymentServiceImpl handles replay prevention.
 *   (PP-T4 scope: verification only — dedup is a separate concern.)
 *
 * References:
 *   - PayPal docs: https://developer.paypal.com/api/rest/webhooks/rest/
 *   - PP-T0 PoC finding: .planning/pp-t0-poc-paypal-sandbox-2026-05-06/PP_T0_REPORT.md §2 asuncion #5
 *   - F6 audit finding: .planning/ANALYSIS_F6_INTEGRATIONS_2026-05-06.md §2 PayPal
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PaypalWebhookVerifier {

    private final PaypalApiClient paypalApiClient;

    /**
     * Verifies a PayPal Webhook v1 signature.
     *
     * All 5 transmission headers must be non-blank. webhookId must be non-null.
     * Any missing field causes fail-closed (return false) — prevents trivially-crafted
     * webhooks that omit headers from passing verification.
     *
     * @param authAlgo         PAYPAL-AUTH-ALGO header from the webhook HTTP request
     * @param certUrl          PAYPAL-CERT-URL header — validated against PayPal domain whitelist (SSRF guard)
     * @param transmissionId   PAYPAL-TRANSMISSION-ID header (also used for replay dedup upstream)
     * @param transmissionSig  PAYPAL-TRANSMISSION-SIG header (RSA signature, base64)
     * @param transmissionTime PAYPAL-TRANSMISSION-TIME header (ISO-8601 timestamp)
     * @param webhookId        Company.paypalWebhookId — registered webhook ID for this company's app
     * @param rawBody          raw webhook JSON body (exact bytes received from PayPal — do NOT re-serialize)
     * @param baseUrl          PayPal API base URL (sandbox or live, per company.paypalMode)
     * @param accessToken      valid OAuth2 bearer token for the company's PayPal app
     * @return true only if PayPal returns verification_status == "SUCCESS"; false on any other outcome
     */
    public boolean verify(
            String authAlgo,
            String certUrl,
            String transmissionId,
            String transmissionSig,
            String transmissionTime,
            String webhookId,
            String rawBody,
            String baseUrl,
            String accessToken) {

        // Guard: all required fields must be present — missing header = fail-closed
        // An attacker who omits headers cannot bypass verification (fail-closed invariant)
        if (isBlank(authAlgo) || isBlank(certUrl) || isBlank(transmissionId)
                || isBlank(transmissionSig) || isBlank(transmissionTime)) {
            log.warn("PayPal webhook sig verify failed: one or more required transmission headers missing "
                    + "(authAlgo={}, certUrl=present={}, transmissionId=present={}, "
                    + "transmissionSig=present={}, transmissionTime=present={}) — fail-closed",
                    authAlgo,
                    certUrl != null && !certUrl.isBlank(),
                    transmissionId != null && !transmissionId.isBlank(),
                    transmissionSig != null && !transmissionSig.isBlank(),
                    transmissionTime != null && !transmissionTime.isBlank());
            return false;
        }

        // Guard: webhookId must be configured per-company — if null, owner hasn't completed setup
        // Fail-closed: webhooks rejected until owner configures their webhook_id in settings
        if (isBlank(webhookId)) {
            log.warn("PayPal webhook sig verify failed: Company.paypalWebhookId is null/blank "
                    + "— owner must complete PayPal webhook setup in settings — fail-closed "
                    + "transmissionId={}", transmissionId);
            return false;
        }

        // Guard: rawBody must be present — can't verify an empty payload
        if (isBlank(rawBody)) {
            log.warn("PayPal webhook sig verify failed: rawBody is null/blank — fail-closed "
                    + "transmissionId={}", transmissionId);
            return false;
        }

        // Guard: accessToken must be present — can't authenticate against PayPal without it
        if (isBlank(accessToken)) {
            log.warn("PayPal webhook sig verify failed: accessToken is null/blank — fail-closed "
                    + "transmissionId={}", transmissionId);
            return false;
        }

        // Delegate actual HTTP call + SSRF guard to PaypalApiClient (PP-T4 §implementation)
        // PaypalApiClient.verifyWebhookSignature() is itself fail-closed: returns false on any exception
        return paypalApiClient.verifyWebhookSignature(
                baseUrl, accessToken,
                authAlgo, certUrl,
                transmissionId, transmissionSig, transmissionTime,
                webhookId, rawBody);
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
