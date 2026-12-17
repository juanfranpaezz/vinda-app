package com.vinda.vinda.service.paypal;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.exception.PaypalAuthException;
import com.vinda.vinda.exception.PaypalRetriableException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

/**
 * Low-level HTTP client for PayPal REST API (Modelo 1 — pass-through).
 *
 * PP-T3 2026-05-06: wraps RestTemplate calls to PayPal with:
 *   - OAuth 2.0 client_credentials token acquisition per-company
 *   - Structured error mapping (4xx/5xx → domain exceptions)
 *   - Idempotency-Key support for capture calls
 *   - No company-specific business logic — that lives in PaypalPaymentServiceImpl
 *
 * Base URL is injected per-call to support SANDBOX vs LIVE mode per-company
 * (Company.paypalMode determines which URL to use).
 *
 * Logging discipline (PP-T3):
 *   - Log orderId, companyId, HTTP status — NEVER access tokens or client secrets.
 *   - PiiMaskUtil.mask() on any potentially sensitive string before logging.
 */
@Slf4j
@Component
public class PaypalApiClient {

    // R-46 (timeout bug fix 2026-05-14): inyectamos el bean paypalRestTemplate (15s readTimeout)
    // en lugar del restTemplate general (5s). Sin @Qualifier, Spring inyectaría el bean primario
    // "restTemplate" (5s) — que causa "primera conexión siempre falla" por TLS handshake frío.
    // @Qualifier requiere constructor explícito porque @RequiredArgsConstructor no lo permite.
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    public PaypalApiClient(
            @Qualifier("paypalRestTemplate") RestTemplate restTemplate,
            ObjectMapper objectMapper) {
        this.restTemplate = restTemplate;
        this.objectMapper = objectMapper;
    }

    // Token endpoint path (same for sandbox and live, base URL differs)
    private static final String TOKEN_PATH = "/v1/oauth2/token";
    private static final String ORDERS_PATH = "/v2/checkout/orders";

    // PP-T4: webhook signature verification endpoint (Webhooks v1 REST)
    private static final String VERIFY_WEBHOOK_SIG_PATH = "/v1/notifications/verify-webhook-signature";

    // PP-T4: allowed cert URL prefixes (SSRF guard — user-controlled header must only point to PayPal)
    // Headers from PayPal are user-controlled from our perspective — an attacker could substitute them.
    // Restrict to known PayPal cert domains before forwarding to PayPal verify endpoint (defense-in-depth).
    private static final String CERT_URL_PREFIX_SANDBOX = "https://api.sandbox.paypal.com/";
    private static final String CERT_URL_PREFIX_LIVE = "https://api.paypal.com/";

    // ==================== TOKEN ACQUISITION ====================

    /**
     * Obtains an OAuth 2.0 access token using client_credentials grant.
     *
     * PayPal standard: POST {baseUrl}/v1/oauth2/token
     * Authorization: Basic Base64(clientId:clientSecret)
     * Body: grant_type=client_credentials
     *
     * Token lifetime: typically 32400 seconds (9 hours).
     * V1.0: tokens are NOT cached — fetched fresh on every request.
     * V1.5: add Caffeine cache keyed by companyId with TTL from token.expires_in.
     *
     * @param baseUrl      PayPal API base URL ("https://api-m.paypal.com" or sandbox variant)
     * @param clientId     company's paypalClientId (public)
     * @param clientSecret company's paypalClientSecretEncrypted (decrypted by caller)
     * @return raw access token string (bearer token)
     * @throws PaypalAuthException      HTTP 401 — invalid credentials
     * @throws PaypalRetriableException HTTP 5xx or network failure
     */
    public String getAccessToken(String baseUrl, String clientId, String clientSecret) {
        // Basic auth: Base64(clientId:clientSecret)
        // Never log clientId or clientSecret raw — only log whether request succeeded.
        String credentials = clientId + ":" + clientSecret;
        String basicAuth = Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        headers.set("Authorization", "Basic " + basicAuth);

        // Suppress Accept header default — PayPal token endpoint returns application/json
        MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
        body.add("grant_type", "client_credentials");

        HttpEntity<MultiValueMap<String, String>> request = new HttpEntity<>(body, headers);

        try {
            ResponseEntity<String> response = restTemplate.postForEntity(
                    baseUrl + TOKEN_PATH, request, String.class);

            JsonNode json = objectMapper.readTree(response.getBody());
            String accessToken = json.path("access_token").asText(null);

            if (accessToken == null || accessToken.isBlank()) {
                throw new PaypalRetriableException(
                        "PayPal token response missing access_token field", 200);
            }

            log.debug("PayPal access token acquired successfully for company (token omitted from log)");
            return accessToken;

        } catch (HttpClientErrorException.Unauthorized e) {
            // 401: credentials invalid — owner action required
            log.warn("PayPal auth failed (HTTP 401) — owner should update client_secret in settings");
            throw new PaypalAuthException("PayPal credentials inválidas (HTTP 401). "
                    + "Actualizá el Client Secret en Ajustes → PayPal.", 401, e);

        } catch (HttpClientErrorException e) {
            // Other 4xx: unexpected — treat as retriable for now
            log.warn("PayPal token endpoint returned HTTP {} — treating as retriable", e.getStatusCode().value());
            throw new PaypalRetriableException(
                    "PayPal token endpoint error: " + e.getStatusCode(), e.getStatusCode().value(), e);

        } catch (HttpServerErrorException e) {
            log.warn("PayPal token endpoint server error HTTP {} — retriable", e.getStatusCode().value());
            throw new PaypalRetriableException(
                    "PayPal server error: " + e.getStatusCode(), e.getStatusCode().value(), e);

        } catch (ResourceAccessException e) {
            // Network timeout or connection refused
            log.warn("PayPal token endpoint unreachable (network timeout/connection refused) — retriable");
            throw new PaypalRetriableException("PayPal API unreachable — network error", e);

        } catch (Exception e) {
            log.error("Unexpected error acquiring PayPal token: {}", e.getMessage());
            throw new PaypalRetriableException("Unexpected error acquiring PayPal token", e);
        }
    }

    // ==================== ORDERS ====================

    /**
     * Creates a PayPal order via POST /v2/checkout/orders.
     *
     * The order specifies the amount, currency (hardcoded USD per PP-T0 findings),
     * and a custom_id linking back to the VINDA appointmentId for webhook reconciliation.
     *
     * HATEOAS link rel="approve" in the response is the URL the payer visits.
     *
     * @param baseUrl       PayPal API base URL
     * @param accessToken   bearer token from getAccessToken()
     * @param companyId     for logging (never sensitive)
     * @param appointmentId persisted in custom_id so webhooks can find the appointment
     * @param amountUsd     amount in USD as string "10.00" (BigDecimal.toPlainString() recommended)
     * @param brandName     company name to show in PayPal checkout page (max 127 chars)
     * @return JsonNode of the full PayPal order response
     * @throws PaypalAuthException      401 — access token rejected (race condition: token expired between acquire and use)
     * @throws PaypalRetriableException 5xx / timeout
     */
    public JsonNode createOrder(String baseUrl, String accessToken, Long companyId,
                                Long appointmentId, String amountUsd, String brandName) {
        HttpHeaders headers = authHeaders(accessToken);
        headers.set("PayPal-Request-Id", "create-order-apt-" + appointmentId);

        // Truncate brandName to 127 chars (PayPal limit)
        String safeBrandName = brandName != null && brandName.length() > 127
                ? brandName.substring(0, 127)
                : brandName;

        // Build order payload. intent=CAPTURE means server-side capture (§4.3 of plan).
        // custom_id carries appointmentId so webhooks can reconcile without a DB lookup by orderId first.
        Map<String, Object> payload = Map.of(
                "intent", "CAPTURE",
                "purchase_units", new Object[]{
                        Map.of(
                                "amount", Map.of(
                                        "currency_code", "USD",  // PP-T0: ARS = 422. Hardcoded USD.
                                        "value", amountUsd
                                ),
                                "custom_id", String.valueOf(appointmentId),
                                "description", "Turno VINDA #" + appointmentId
                        )
                },
                "application_context", Map.of(
                        "brand_name", safeBrandName != null ? safeBrandName : "VINDA",
                        "locale", "es-AR",           // PP-T0: locale es-AR approved by PayPal
                        "landing_page", "NO_PREFERENCE",
                        "user_action", "PAY_NOW"
                )
        );

        HttpEntity<Map<String, Object>> request = new HttpEntity<>(payload, headers);

        try {
            ResponseEntity<String> response = restTemplate.postForEntity(
                    baseUrl + ORDERS_PATH, request, String.class);

            log.info("PayPal createOrder OK — companyId={} appointmentId={} httpStatus={}",
                    companyId, appointmentId, response.getStatusCode().value());

            return objectMapper.readTree(response.getBody());

        } catch (HttpClientErrorException.Unauthorized e) {
            log.warn("PayPal createOrder 401 — companyId={} appointmentId={}", companyId, appointmentId);
            throw new PaypalAuthException("PayPal rechazó el access token (401) al crear el order.", 401, e);

        } catch (HttpClientErrorException e) {
            log.warn("PayPal createOrder client error {} — companyId={} appointmentId={}",
                    e.getStatusCode().value(), companyId, appointmentId);
            throw new PaypalRetriableException(
                    "PayPal createOrder error " + e.getStatusCode(), e.getStatusCode().value(), e);

        } catch (HttpServerErrorException e) {
            log.warn("PayPal createOrder server error {} — companyId={} appointmentId={}",
                    e.getStatusCode().value(), companyId, appointmentId);
            throw new PaypalRetriableException(
                    "PayPal server error on createOrder: " + e.getStatusCode(), e.getStatusCode().value(), e);

        } catch (ResourceAccessException e) {
            log.warn("PayPal createOrder network error — companyId={} appointmentId={}: {}",
                    companyId, appointmentId, e.getMessage());
            throw new PaypalRetriableException("PayPal API unreachable on createOrder", e);

        } catch (Exception e) {
            log.error("Unexpected error in PayPal createOrder — companyId={} appointmentId={}: {}",
                    companyId, appointmentId, e.getMessage());
            throw new PaypalRetriableException("Unexpected error in createOrder", e);
        }
    }

    /**
     * Captures a PayPal order via POST /v2/checkout/orders/{orderId}/capture.
     *
     * Includes X-Idempotency-Key header to prevent double-charge on retries.
     * If PayPal returns HTTP 422 ORDER_ALREADY_CAPTURED, the method returns the existing
     * capture details instead of throwing (idempotent behavior).
     *
     * @param baseUrl       PayPal API base URL
     * @param accessToken   bearer token
     * @param paypalOrderId the order ID to capture
     * @param idempotencyKey unique key per capture attempt (UUID recommended)
     * @param companyId     for logging
     * @param appointmentId for logging
     * @return JsonNode of the capture response (or existing capture on 422 duplicate)
     * @throws PaypalAuthException      401 token expired
     * @throws PaypalRetriableException 5xx / timeout / 429
     */
    public JsonNode captureOrder(String baseUrl, String accessToken, String paypalOrderId,
                                 String idempotencyKey, Long companyId, Long appointmentId) {
        HttpHeaders headers = authHeaders(accessToken);
        // X-Idempotency-Key: prevents double-charge if frontend retries captureOrder on network error.
        // PayPal uses this to return the existing capture instead of creating a duplicate.
        headers.set("X-Idempotency-Key", idempotencyKey);

        // Capture body can be empty (PayPal docs: capture uses order amount by default)
        HttpEntity<Map<String, Object>> request = new HttpEntity<>(Map.of(), headers);

        String url = baseUrl + ORDERS_PATH + "/" + paypalOrderId + "/capture";

        try {
            ResponseEntity<String> response = restTemplate.postForEntity(url, request, String.class);

            log.info("PayPal captureOrder OK — companyId={} appointmentId={} paypalOrderId={} httpStatus={}",
                    companyId, appointmentId, paypalOrderId, response.getStatusCode().value());

            return objectMapper.readTree(response.getBody());

        } catch (HttpClientErrorException.Unauthorized e) {
            log.warn("PayPal captureOrder 401 — companyId={} appointmentId={} paypalOrderId={}",
                    companyId, appointmentId, paypalOrderId);
            throw new PaypalAuthException("PayPal rechazó el access token (401) al capturar.", 401, e);

        } catch (HttpClientErrorException e) {
            int status = e.getStatusCode().value();
            String body = e.getResponseBodyAsString();

            // 422 ORDER_ALREADY_CAPTURED: idempotency — return the existing capture JSON
            // so the caller can extract captureId and update the appointment without retrying.
            if (status == 422 && body.contains("ORDER_ALREADY_CAPTURED")) {
                log.info("PayPal captureOrder 422 ORDER_ALREADY_CAPTURED — idempotency OK, "
                        + "returning existing capture — companyId={} appointmentId={} paypalOrderId={}",
                        companyId, appointmentId, paypalOrderId);
                try {
                    // PayPal 422 body on ORDER_ALREADY_CAPTURED includes the order details
                    return objectMapper.readTree(body);
                } catch (Exception parseEx) {
                    log.warn("Could not parse 422 ORDER_ALREADY_CAPTURED body — treat as retriable");
                    throw new PaypalRetriableException("Could not parse 422 body", 422, e);
                }
            }

            log.warn("PayPal captureOrder client error {} — companyId={} appointmentId={} paypalOrderId={}",
                    status, companyId, appointmentId, paypalOrderId);
            throw new PaypalRetriableException("PayPal captureOrder error " + status, status, e);

        } catch (HttpServerErrorException e) {
            log.warn("PayPal captureOrder server error {} — companyId={} appointmentId={} paypalOrderId={}",
                    e.getStatusCode().value(), companyId, appointmentId, paypalOrderId);
            throw new PaypalRetriableException(
                    "PayPal server error on captureOrder: " + e.getStatusCode(), e.getStatusCode().value(), e);

        } catch (ResourceAccessException e) {
            log.warn("PayPal captureOrder network error — companyId={} appointmentId={} paypalOrderId={}: {}",
                    companyId, appointmentId, paypalOrderId, e.getMessage());
            throw new PaypalRetriableException("PayPal API unreachable on captureOrder", e);

        } catch (Exception e) {
            log.error("Unexpected error in PayPal captureOrder — companyId={} appointmentId={} paypalOrderId={}: {}",
                    companyId, appointmentId, paypalOrderId, e.getMessage());
            throw new PaypalRetriableException("Unexpected error in captureOrder", e);
        }
    }

    /**
     * Retrieves an existing PayPal order via GET /v2/checkout/orders/{orderId}.
     *
     * Used for reconciliation: after a network failure on captureOrder,
     * the caller can poll this endpoint to check if capture already completed.
     *
     * @param baseUrl       PayPal API base URL
     * @param accessToken   bearer token
     * @param paypalOrderId the order ID to retrieve
     * @return JsonNode of the order details
     * @throws PaypalAuthException      401 token expired
     * @throws PaypalRetriableException 5xx / timeout
     */
    public JsonNode getOrder(String baseUrl, String accessToken, String paypalOrderId) {
        HttpHeaders headers = authHeaders(accessToken);
        HttpEntity<Void> request = new HttpEntity<>(headers);
        String url = baseUrl + ORDERS_PATH + "/" + paypalOrderId;

        try {
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.GET, request, String.class);
            return objectMapper.readTree(response.getBody());

        } catch (HttpClientErrorException.Unauthorized e) {
            throw new PaypalAuthException("PayPal getOrder 401", 401, e);

        } catch (HttpClientErrorException e) {
            throw new PaypalRetriableException("PayPal getOrder error " + e.getStatusCode(),
                    e.getStatusCode().value(), e);

        } catch (HttpServerErrorException e) {
            throw new PaypalRetriableException("PayPal getOrder server error " + e.getStatusCode(),
                    e.getStatusCode().value(), e);

        } catch (ResourceAccessException e) {
            throw new PaypalRetriableException("PayPal API unreachable on getOrder", e);

        } catch (Exception e) {
            throw new PaypalRetriableException("Unexpected error in getOrder", e);
        }
    }

    // ==================== WEBHOOK SIGNATURE VERIFICATION (PP-T4) ====================

    /**
     * Verifies a PayPal Webhook v1 signature via POST /v1/notifications/verify-webhook-signature.
     *
     * PayPal performs RSA-SHA256 verification server-side using the cert referenced by certUrl.
     * VINDA never touches private keys — we only forward the transmission metadata + body + webhook_id.
     *
     * Fail-closed contract: ANY exception (network, 4xx, 5xx, parse error) returns false.
     * The caller MUST treat false as "reject the webhook".
     *
     * SSRF guard: certUrl must start with an allowed PayPal prefix before being forwarded.
     * certUrl is a user-controlled header — an attacker could substitute an internal URL.
     * See CERT_URL_PREFIX_SANDBOX / CERT_URL_PREFIX_LIVE constants. (PP-T4 defense-in-depth)
     *
     * @param baseUrl          PayPal API base URL (sandbox or live, per company.paypalMode)
     * @param accessToken      valid OAuth2 bearer token for the company's PayPal app
     * @param authAlgo         PAYPAL-AUTH-ALGO header from the webhook request
     * @param certUrl          PAYPAL-CERT-URL header from the webhook request
     * @param transmissionId   PAYPAL-TRANSMISSION-ID header from the webhook request
     * @param transmissionSig  PAYPAL-TRANSMISSION-SIG header from the webhook request
     * @param transmissionTime PAYPAL-TRANSMISSION-TIME header from the webhook request
     * @param webhookId        PayPal webhook_id registered for this company (Company.paypalWebhookId)
     * @param rawBody          raw webhook JSON body string (exact bytes as received)
     * @return true if PayPal confirms verification_status == "SUCCESS", false on FAILURE or any error
     */
    public boolean verifyWebhookSignature(
            String baseUrl, String accessToken,
            String authAlgo, String certUrl,
            String transmissionId, String transmissionSig, String transmissionTime,
            String webhookId, String rawBody) {

        // SSRF guard: certUrl is a user-controlled header — only forward to allowed PayPal domains
        // An attacker could inject an internal URL (e.g. http://169.254.169.254/...) as PAYPAL-CERT-URL
        if (!isCertUrlAllowed(certUrl)) {
            log.warn("PayPal webhook sig verify rejected: certUrl '{}' does not match allowed PayPal prefixes "
                    + "(SSRF guard) — fail-closed", certUrl);
            return false;
        }

        HttpHeaders headers = authHeaders(accessToken);

        // Build the verify-webhook-signature request body per PayPal Webhooks v1 REST docs
        // https://developer.paypal.com/api/rest/webhooks/rest/
        Map<String, Object> body;
        try {
            body = Map.of(
                    "auth_algo",        authAlgo         != null ? authAlgo         : "",
                    "cert_url",         certUrl          != null ? certUrl          : "",
                    "transmission_id",  transmissionId   != null ? transmissionId   : "",
                    "transmission_sig", transmissionSig  != null ? transmissionSig  : "",
                    "transmission_time",transmissionTime != null ? transmissionTime : "",
                    "webhook_id",       webhookId        != null ? webhookId        : "",
                    "webhook_event",    objectMapper.readTree(rawBody != null ? rawBody : "{}")
            );
        } catch (Exception parseEx) {
            // rawBody is not valid JSON — cannot forward to PayPal. Fail-closed.
            log.warn("PayPal webhook sig verify rejected: rawBody is not valid JSON — fail-closed: {}",
                    parseEx.getMessage());
            return false;
        }

        HttpEntity<Map<String, Object>> request = new HttpEntity<>(body, headers);

        try {
            ResponseEntity<String> response = restTemplate.postForEntity(
                    baseUrl + VERIFY_WEBHOOK_SIG_PATH, request, String.class);

            JsonNode json = objectMapper.readTree(response.getBody());
            String verificationStatus = json.path("verification_status").asText(null);

            boolean success = "SUCCESS".equals(verificationStatus);
            if (!success) {
                log.warn("PayPal webhook sig verification returned status='{}' (not SUCCESS) — fail-closed",
                        verificationStatus);
            } else {
                log.debug("PayPal webhook sig verification SUCCESS — transmissionId={}", transmissionId);
            }
            return success;

        } catch (HttpClientErrorException.Unauthorized e) {
            // 401: access token expired between acquire and verify call — fail-closed, caller can retry with fresh token
            log.warn("PayPal webhook sig verify 401 (token expired) — fail-closed — transmissionId={}", transmissionId);
            return false;

        } catch (HttpClientErrorException e) {
            // 4xx: malformed request, bad webhook_id, etc. — fail-closed
            log.warn("PayPal webhook sig verify client error {} — fail-closed — transmissionId={}",
                    e.getStatusCode().value(), transmissionId);
            return false;

        } catch (HttpServerErrorException e) {
            // 5xx: PayPal server error — fail-closed (don't process unverified webhooks on PayPal outage)
            log.warn("PayPal webhook sig verify server error {} — fail-closed — transmissionId={}",
                    e.getStatusCode().value(), transmissionId);
            return false;

        } catch (ResourceAccessException e) {
            // Network timeout or connection refused — fail-closed
            log.warn("PayPal webhook sig verify network timeout/error — fail-closed — transmissionId={}: {}",
                    transmissionId, e.getMessage());
            return false;

        } catch (Exception e) {
            // Any other unexpected exception (parse, etc.) — fail-closed
            log.error("PayPal webhook sig verify unexpected error — fail-closed — transmissionId={}: {}",
                    transmissionId, e.getMessage());
            return false;
        }
    }

    /**
     * SSRF guard: certUrl must start with a known PayPal cert domain.
     *
     * PAYPAL-CERT-URL is a user-controlled header — an attacker could substitute
     * an internal URL (SSRF) or an external attacker-controlled server (MITM on cert fetch).
     * PayPal fetches the cert from this URL internally when verifying — but VINDA ALSO
     * forwards this URL in the verify request body. If PayPal's verify endpoint blindly
     * follows it, SSRF is possible at PayPal's side. Defense-in-depth: reject before sending.
     *
     * Allowed: https://api.sandbox.paypal.com/... and https://api.paypal.com/...
     */
    private boolean isCertUrlAllowed(String certUrl) {
        if (certUrl == null || certUrl.isBlank()) {
            return false;
        }
        return certUrl.startsWith(CERT_URL_PREFIX_SANDBOX)
                || certUrl.startsWith(CERT_URL_PREFIX_LIVE);
    }

    // ==================== Private helpers ====================

    private HttpHeaders authHeaders(String accessToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("Authorization", "Bearer " + accessToken);
        return headers;
    }
}
