package com.vinda.vinda.service.mp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Thin HTTP client for MercadoPago's preapproval (recurring subscription) REST API.
 *
 * Paralleled with {@link MpCardTokenClient} — same rationale (SDK 2.1.28 lacks
 * {@code PreapprovalClient}, upgrading would ripple into unrelated MP code). Scope is kept
 * narrow: one POST, one response shape, one exception taxonomy.
 *
 * Endpoint: POST https://api.mercadopago.com/preapproval
 * Auth:     Authorization: Bearer {vindaMpAccessToken}
 * Idempotency: X-Idempotency-Key header (benchmark §B.3 M4 / §C R1) — prevents duplicate
 *              preapprovals on user double-click or transient network retry.
 * Response (201): JSON with id, status ("pending" | "authorized"), init_point (nullable).
 * Response (4xx): caller-caused error (invalid card_token, expired token) — wrapped as
 *                 {@link MpApiException} with status code. Caller decides user-facing mapping
 *                 (e.g. reactivate() translates 4xx to card_capture_required).
 * Response (5xx/timeout): MpApiException — fail-closed per arch plan C.1 #5.
 */
@Slf4j
@Component
public class MpPreapprovalClient {

    private static final String PREAPPROVAL_URL = "https://api.mercadopago.com/preapproval";
    // MP expects this exact header name for idempotency — it de-dupes server-side for 24h.
    private static final String IDEMPOTENCY_HEADER = "X-Idempotency-Key";

    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    public MpPreapprovalClient(RestTemplate restTemplate, ObjectMapper objectMapper) {
        this.restTemplate = restTemplate;
        this.objectMapper = objectMapper;
    }

    /**
     * Creates an MP preapproval (recurring charge mandate).
     *
     * @param cardTokenId    MP card token for the first charge — must already be MP-validated.
     * @param payerEmail     owner's email (MP requires it on preapproval; used for receipts).
     * @param reason         human-readable description — shown to the owner in MP UI. Spanish.
     * @param amount         monthly charge amount (ARS).
     * @param backUrl        URL MP redirects to after any owner-side confirmation step.
     * @param externalRef    VINDA-side reference (e.g. {@code company-{id}}) — echoed back on webhooks.
     * @param idempotencyKey X-Idempotency-Key value (deterministic per reactivate attempt).
     * @param mpAccessToken  VINDA's MP access token.
     */
    public MpPreapprovalResponse create(String cardTokenId,
                                         String payerEmail,
                                         String reason,
                                         BigDecimal amount,
                                         String backUrl,
                                         String externalRef,
                                         String idempotencyKey,
                                         String mpAccessToken) {
        if (cardTokenId == null || cardTokenId.isBlank()) {
            throw new IllegalArgumentException("cardTokenId cannot be null/blank");
        }
        if (payerEmail == null || payerEmail.isBlank()) {
            throw new IllegalArgumentException("payerEmail cannot be null/blank");
        }
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("amount must be > 0");
        }
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            // The whole point of idempotency is lost if we don't pass a key — fail fast.
            throw new IllegalArgumentException("idempotencyKey cannot be null/blank");
        }
        if (mpAccessToken == null || mpAccessToken.isBlank()) {
            throw new IllegalArgumentException("mpAccessToken cannot be null/blank");
        }

        Map<String, Object> body = buildBody(cardTokenId, payerEmail, reason, amount, backUrl, externalRef);

        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(mpAccessToken);
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setAccept(java.util.List.of(MediaType.APPLICATION_JSON));
        // MP de-dupes by this key for 24h — same key -> same preapproval row. Prevents
        // double-activation on user retry / network flake / double-click.
        headers.set(IDEMPOTENCY_HEADER, idempotencyKey);

        HttpEntity<Map<String, Object>> request = new HttpEntity<>(body, headers);

        try {
            ResponseEntity<String> response = restTemplate.exchange(
                    PREAPPROVAL_URL,
                    HttpMethod.POST,
                    request,
                    String.class
            );
            HttpStatus status = HttpStatus.resolve(response.getStatusCode().value());
            if (status == null || !status.is2xxSuccessful()) {
                throw new MpApiException("MP preapproval returned non-2xx: " + response.getStatusCode());
            }
            return parse(response.getBody());

        } catch (HttpClientErrorException e) {
            // 4xx — card token invalid, amount wrong, etc. Propagate as MpApiException so the
            // caller can distinguish user-correctable errors (via status code in message).
            // Do NOT log card token or idempotency key — they are sensitive correlators.
            log.warn("MP preapproval rejected with {}: {}", e.getStatusCode(), truncate(e.getStatusText()));
            throw new MpApiException(
                    "MercadoPago preapproval returned client error: " + e.getStatusCode(), e);

        } catch (HttpServerErrorException e) {
            throw new MpApiException(
                    "MercadoPago preapproval returned server error: " + e.getStatusCode(), e);

        } catch (ResourceAccessException e) {
            throw new MpApiException(
                    "MercadoPago preapproval API unreachable: " + e.getMessage(), e);

        } catch (MpApiException e) {
            throw e;

        } catch (Exception e) {
            throw new MpApiException(
                    "Unexpected error calling MercadoPago preapproval API: " + e.getMessage(), e);
        }
    }

    private Map<String, Object> buildBody(String cardTokenId,
                                          String payerEmail,
                                          String reason,
                                          BigDecimal amount,
                                          String backUrl,
                                          String externalRef) {
        // LinkedHashMap for predictable JSON order in logs — not required by MP but aids debugging.
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("reason", reason);
        root.put("external_reference", externalRef);
        root.put("payer_email", payerEmail);
        root.put("card_token_id", cardTokenId);
        if (backUrl != null && !backUrl.isBlank()) {
            root.put("back_url", backUrl);
        }

        // auto_recurring: monthly ARS charge. Fixed cadence for V1 — no multi-currency, no weekly.
        Map<String, Object> autoRecurring = new LinkedHashMap<>();
        autoRecurring.put("frequency", 1);
        autoRecurring.put("frequency_type", "months");
        autoRecurring.put("transaction_amount", amount);
        autoRecurring.put("currency_id", "ARS");
        root.put("auto_recurring", autoRecurring);

        // status=authorized signals to MP we want immediate activation attempt. MP may still
        // transition to "pending" if the card requires extra auth — that's the case our
        // webhook + PENDING_PAYMENT state machine handles (benchmark §C R5 gate).
        root.put("status", "authorized");

        return root;
    }

    /**
     * Fetches an existing preapproval from MP and returns its {@code status} string.
     *
     * OR-10 (2026-04-24): Used by PaymentReconciliationScheduler to compare the live MP
     * subscription state against VINDA's local subscriptionStatus field. On drift, the
     * scheduler logs a HIGH-severity admin audit entry and fires a Sentry alert (human-in-the-loop).
     *
     * Status values returned by MP: "authorized", "pending", "cancelled", "rejected", "paused".
     * Returned as-is (lowercase recommended on caller side) — no enum mapping here to avoid
     * breaking if MP adds new statuses.
     *
     * @param preapprovalId  the MP preapproval id stored in Company.mpPreapprovalId
     * @param mpAccessToken  VINDA's MP access token (from MERCADOPAGO_VINDA_ACCESS_TOKEN env var)
     * @return Optional.of(status) when MP returns the preapproval; Optional.empty() on 4xx (not found).
     * @throws MpApiException on MP 5xx or network failure — caller must fail-closed (circuit breaker).
     */
    public Optional<String> fetchStatus(String preapprovalId, String mpAccessToken) {
        if (preapprovalId == null || preapprovalId.isBlank()) {
            throw new IllegalArgumentException("preapprovalId cannot be null/blank");
        }
        if (mpAccessToken == null || mpAccessToken.isBlank()) {
            throw new MpApiException("mpAccessToken not configured — cannot fetch preapproval status");
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(mpAccessToken);
        headers.setAccept(java.util.List.of(MediaType.APPLICATION_JSON));
        HttpEntity<Void> request = new HttpEntity<>(headers);

        try {
            ResponseEntity<String> response = restTemplate.exchange(
                    PREAPPROVAL_URL + "/" + preapprovalId,
                    HttpMethod.GET,
                    request,
                    String.class
            );
            return parseStatus(response.getBody());

        } catch (HttpClientErrorException e) {
            // 404 or other 4xx: preapproval not found or access token does not own it.
            // Return empty so the scheduler can log a warning without tripping the circuit breaker
            // (4xx is deterministic — not a transient MP outage).
            log.warn("MP GET /preapproval/{} returned {}: status unknown, treating as not-found",
                    preapprovalId, e.getStatusCode());
            return Optional.empty();
        } catch (HttpServerErrorException e) {
            throw new MpApiException(
                    "MercadoPago GET /preapproval/" + preapprovalId + " returned server error: " + e.getStatusCode(), e);
        } catch (ResourceAccessException e) {
            throw new MpApiException(
                    "MercadoPago GET /preapproval/" + preapprovalId + " unreachable: " + e.getMessage(), e);
        } catch (MpApiException e) {
            throw e;
        } catch (Exception e) {
            throw new MpApiException(
                    "Unexpected error fetching MP preapproval status " + preapprovalId + ": " + e.getMessage(), e);
        }
    }

    private Optional<String> parseStatus(String body) {
        if (body == null || body.isBlank()) {
            throw new MpApiException("MP GET /preapproval response body empty");
        }
        try {
            JsonNode root = objectMapper.readTree(body);
            JsonNode statusNode = root.path("status");
            if (statusNode.isMissingNode() || statusNode.isNull()) {
                // status absent: MP response structure unexpected — treat as unverifiable.
                log.warn("MP preapproval response has no 'status' field");
                return Optional.empty();
            }
            String status = statusNode.asText();
            return status.isBlank() ? Optional.empty() : Optional.of(status);
        } catch (MpApiException e) {
            throw e;
        } catch (Exception e) {
            throw new MpApiException("Failed to parse MP preapproval status: " + e.getMessage(), e);
        }
    }

    /**
     * Fetches an existing preapproval from MP and returns its {@code auto_recurring.transaction_amount}.
     *
     * V3-01: Used in webhook handler to verify the amount MP reports matches what VINDA expects
     * for the company's plan — blocks amount-tamper attacks where an attacker downgrades the
     * preapproval amount on the MP side before triggering the authorized webhook.
     *
     * @return Optional.of(amount) when MP confirms the preapproval; Optional.empty() on 4xx (unknown id).
     * @throws MpApiException on MP 5xx or network failure — caller must fail-closed.
     */
    public Optional<BigDecimal> fetchTransactionAmount(String preapprovalId, String mpAccessToken) {
        if (preapprovalId == null || preapprovalId.isBlank()) {
            throw new IllegalArgumentException("preapprovalId cannot be null/blank");
        }
        if (mpAccessToken == null || mpAccessToken.isBlank()) {
            throw new MpApiException("mpAccessToken not configured — cannot fetch preapproval");
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(mpAccessToken);
        headers.setAccept(java.util.List.of(MediaType.APPLICATION_JSON));
        HttpEntity<Void> request = new HttpEntity<>(headers);

        try {
            ResponseEntity<String> response = restTemplate.exchange(
                    PREAPPROVAL_URL + "/" + preapprovalId,
                    HttpMethod.GET,
                    request,
                    String.class
            );
            return parseTransactionAmount(response.getBody());

        } catch (HttpClientErrorException e) {
            // 404 or other 4xx: preapproval not found or not accessible with this access token.
            log.warn("MP GET /preapproval/{} returned {}: amount unknown, treating as not-found",
                    preapprovalId, e.getStatusCode());
            return Optional.empty();
        } catch (HttpServerErrorException e) {
            throw new MpApiException(
                    "MercadoPago GET /preapproval/" + preapprovalId + " returned server error: " + e.getStatusCode(), e);
        } catch (ResourceAccessException e) {
            throw new MpApiException(
                    "MercadoPago GET /preapproval/" + preapprovalId + " unreachable: " + e.getMessage(), e);
        } catch (MpApiException e) {
            throw e;
        } catch (Exception e) {
            throw new MpApiException(
                    "Unexpected error fetching MP preapproval " + preapprovalId + ": " + e.getMessage(), e);
        }
    }

    private Optional<BigDecimal> parseTransactionAmount(String body) {
        if (body == null || body.isBlank()) {
            throw new MpApiException("MP GET /preapproval response body empty");
        }
        try {
            JsonNode root = objectMapper.readTree(body);
            JsonNode amountNode = root.path("auto_recurring").path("transaction_amount");
            if (amountNode.isMissingNode() || amountNode.isNull()) {
                // auto_recurring.transaction_amount absent: defensive null — treat as unverifiable.
                log.warn("MP preapproval response has no auto_recurring.transaction_amount");
                return Optional.empty();
            }
            return Optional.of(amountNode.decimalValue());
        } catch (MpApiException e) {
            throw e;
        } catch (Exception e) {
            throw new MpApiException("Failed to parse MP preapproval amount: " + e.getMessage(), e);
        }
    }

    private MpPreapprovalResponse parse(String body) {
        if (body == null || body.isBlank()) {
            throw new MpApiException("MP preapproval response body empty");
        }
        try {
            JsonNode root = objectMapper.readTree(body);
            String id = textOrNull(root, "id");
            String status = textOrNull(root, "status");
            String initPoint = textOrNull(root, "init_point");
            if (id == null || id.isBlank()) {
                // Without an id we cannot track the preapproval — treat as infra failure.
                throw new MpApiException("MP preapproval response missing 'id' field");
            }
            return new MpPreapprovalResponse(id, status, initPoint);
        } catch (MpApiException e) {
            throw e;
        } catch (Exception e) {
            throw new MpApiException("Failed to parse MP preapproval response: " + e.getMessage(), e);
        }
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (value.isMissingNode() || value.isNull()) return null;
        String text = value.asText();
        return text.isBlank() ? null : text;
    }

    private static String truncate(String s) {
        if (s == null) return "";
        return s.length() > 200 ? s.substring(0, 200) + "..." : s;
    }
}
