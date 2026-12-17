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

import java.util.Optional;

/**
 * Thin HTTP client for MercadoPago's card tokens REST API.
 *
 * Why RestTemplate and not the MP SDK: SDK 2.1.28 exposes PaymentClient,
 * MerchantOrderClient, PreapprovalClient fragments but NOT a CardTokenClient.
 * Upgrading the SDK to 2.2+ would touch PaymentClient semantics and the
 * custom HMAC verification in MpPreapprovalServiceImpl, which is out of scope
 * for the B03 hardening fix. A RestTemplate path is narrower, isolated to this
 * class, and trivially mockable in unit tests.
 *
 * Endpoint: GET https://api.mercadopago.com/v1/card_tokens/{id}
 * Auth:     Authorization: Bearer {vindaMpAccessToken}
 * Response (200): JSON with id, first_six_digits, last_four_digits, status,
 *                 payment_method.id (e.g. "visa").
 * Response (404): token does not exist -> returns Optional.empty().
 * Response (400): malformed token       -> returns Optional.empty() (same user outcome).
 * Response (5xx/timeout): MpApiException -> caller MUST fail-closed (R-04 + B03 fix).
 *
 * This client does NOT cache responses: tokens are single-use and short-lived per
 * MP docs (minutes), so caching would only serve stale data.
 */
@Slf4j
@Component
public class MpCardTokenClient {

    private static final String CARD_TOKENS_URL = "https://api.mercadopago.com/v1/card_tokens/{id}";

    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    public MpCardTokenClient(RestTemplate restTemplate, ObjectMapper objectMapper) {
        this.restTemplate = restTemplate;
        this.objectMapper = objectMapper;
    }

    /**
     * Fetches card metadata from MP for the given token id.
     *
     * @param cardTokenId      token returned by MP's card capture UI
     * @param mpAccessToken    VINDA's own MP access token (NOT a marketplace token)
     * @return Optional.of(info) when MP confirms the token exists and returns metadata;
     *         Optional.empty() when MP returns 4xx (token invalid, does not exist, expired)
     * @throws MpApiException when MP is unreachable, times out, or returns 5xx / unparseable body.
     *                        Caller MUST NOT persist the token in this case (fail-closed, R-04).
     * @throws IllegalArgumentException when cardTokenId or mpAccessToken are null/blank
     *                                   (programmer error — validation belongs to the caller).
     */
    public Optional<MpCardTokenInfo> fetch(String cardTokenId, String mpAccessToken) {
        if (cardTokenId == null || cardTokenId.isBlank()) {
            throw new IllegalArgumentException("cardTokenId cannot be null/blank");
        }
        if (mpAccessToken == null || mpAccessToken.isBlank()) {
            throw new IllegalArgumentException("mpAccessToken cannot be null/blank");
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(mpAccessToken);
        headers.setAccept(java.util.List.of(MediaType.APPLICATION_JSON));
        HttpEntity<Void> request = new HttpEntity<>(headers);

        try {
            ResponseEntity<String> response = restTemplate.exchange(
                    CARD_TOKENS_URL,
                    HttpMethod.GET,
                    request,
                    String.class,
                    cardTokenId
            );

            if (response.getStatusCode() != HttpStatus.OK) {
                // Any non-200 success (203, 204) is unexpected for card_tokens GET — treat as empty.
                log.warn("MP card_tokens returned unexpected status {} for token [REDACTED]",
                        response.getStatusCode());
                return Optional.empty();
            }

            return Optional.of(parse(response.getBody()));

        } catch (HttpClientErrorException e) {
            // 4xx: token does not exist, malformed, or unauthorized — same user-facing outcome (invalid).
            // Do NOT log the token value; log only the status and message prefix.
            log.info("MP card_tokens rejected the token with {}: {}",
                    e.getStatusCode(), truncate(e.getStatusText()));
            return Optional.empty();

        } catch (HttpServerErrorException e) {
            // 5xx: MP is broken. Do NOT persist — fail closed per arch plan C.1 #5.
            throw new MpApiException(
                    "MercadoPago card_tokens API returned server error: " + e.getStatusCode(), e);

        } catch (ResourceAccessException e) {
            // Timeout or DNS / TLS failure. Fail closed.
            throw new MpApiException(
                    "MercadoPago card_tokens API unreachable: " + e.getMessage(), e);

        } catch (Exception e) {
            // Anything else (e.g. parsing exception bubbled up) — fail closed.
            throw new MpApiException(
                    "Unexpected error calling MercadoPago card_tokens API: " + e.getMessage(), e);
        }
    }

    private MpCardTokenInfo parse(String body) {
        if (body == null || body.isBlank()) {
            throw new MpApiException("MP card_tokens response body empty");
        }
        try {
            JsonNode root = objectMapper.readTree(body);
            String id = textOrNull(root, "id");
            String firstSix = textOrNull(root, "first_six_digits");
            String lastFour = textOrNull(root, "last_four_digits");
            String status = textOrNull(root, "status");
            // payment_method.id is the brand identifier in MP's taxonomy ("visa", "master", ...).
            JsonNode paymentMethodNode = root.path("payment_method");
            String paymentMethodId = paymentMethodNode.isMissingNode() || paymentMethodNode.isNull()
                    ? null
                    : textOrNull(paymentMethodNode, "id");
            return new MpCardTokenInfo(id, firstSix, lastFour, status, paymentMethodId);
        } catch (Exception e) {
            throw new MpApiException("Failed to parse MP card_tokens response: " + e.getMessage(), e);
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
