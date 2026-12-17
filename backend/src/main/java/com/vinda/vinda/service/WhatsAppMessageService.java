package com.vinda.vinda.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Sends messages via Meta WhatsApp Cloud API.
 *
 * Endpoint: POST https://graph.facebook.com/v21.0/{phoneNumberId}/messages
 * Auth: Bearer {accessToken}
 *
 * Required env vars:
 *   WHATSAPP_ACCESS_TOKEN   — permanent or temporary token from Meta Developer Console
 *   WHATSAPP_PHONE_NUMBER_ID — numeric ID from Meta > WhatsApp > Getting Started
 *
 * @since 2026-04-10 (Kaszek × Anthropic Hackathon)
 */
@Slf4j
@Service
public class WhatsAppMessageService {

    private static final String GRAPH_API_BASE = "https://graph.facebook.com/v21.0";

    @Value("${whatsapp.access.token:}")
    private String accessToken;

    @Value("${whatsapp.phone.number.id:}")
    private String phoneNumberId;

    private final ObjectMapper objectMapper;

    // F1-02 G-03 (R-phase consolidated 2026-05-06): mismo patrón aplicado a VindaAIService +
    // OnboardingAIService. HttpClient.newHttpClient() per-call (a) sin connectTimeout =
    // bloquea thread indefinidamente si Meta Graph API no responde, (b) leak de NIO selector
    // threads. Singleton con 5s connectTimeout; per-request 15s timeout (Meta typical p99 < 5s).
    private final HttpClient graphApiHttpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    /**
     * P0-5: Micrometer counter for Graph API send failures.
     *
     * Incremented whenever Meta Graph API returns a non-2xx status code OR throws a
     * network exception. Before this counter, every failure was a silent drop — the user
     * never received the AI reply and VINDA had no visibility into the failure rate.
     *
     * Metric name "wab.send.failure" with tag "service=whatsapp_message".
     * Alert rule: wab_send_failure_total increase > 5 in 5m → check access token + network.
     * meta_error_code=190 in logs → access token expired, rotate WHATSAPP_ACCESS_TOKEN.
     *
     * Counter vs AtomicLong: Micrometer Counter integrates with the existing Prometheus
     * scrape endpoint (actuator/prometheus). AtomicLong would require a custom gauge.
     */
    private final Counter sendFailureCounter;

    public WhatsAppMessageService(ObjectMapper objectMapper, MeterRegistry meterRegistry) {
        this.objectMapper = objectMapper;
        // Counter registered once at construction; Micrometer deduplicates by name+tags
        this.sendFailureCounter = Counter.builder("wab.send.failure")
                .description("WhatsApp Graph API send failures (non-2xx responses or network exceptions)")
                .tag("service", "whatsapp_message")
                .register(meterRegistry);
    }

    /**
     * Sends a plain text message to a WhatsApp recipient.
     *
     * @param recipientPhone the recipient's phone number in E.164 format (e.g. "5491112345678")
     * @param messageText    the message body to send
     */
    public void sendTextMessage(String recipientPhone, String messageText) {
        // SEC FIX-4: Use masked phone in all log statements — recipientPhone is PII.
        String maskedPhone = maskPhone(recipientPhone);

        if (accessToken == null || accessToken.isBlank()) {
            log.warn("[WhatsApp] WHATSAPP_ACCESS_TOKEN not configured — skipping send to {}", maskedPhone);
            return;
        }
        if (phoneNumberId == null || phoneNumberId.isBlank()) {
            log.warn("[WhatsApp] WHATSAPP_PHONE_NUMBER_ID not configured — skipping send to {}", maskedPhone);
            return;
        }

        try {
            String url = GRAPH_API_BASE + "/" + phoneNumberId + "/messages";

            ObjectNode body = objectMapper.createObjectNode();
            body.put("messaging_product", "whatsapp");
            body.put("to", recipientPhone);
            body.put("type", "text");

            ObjectNode textNode = objectMapper.createObjectNode();
            textNode.put("body", messageText);
            body.set("text", textNode);

            String requestBody = objectMapper.writeValueAsString(body);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + accessToken)
                    .timeout(Duration.ofSeconds(15))   // F1-02 G-03: Meta typical p99 < 5s
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                    .build();

            HttpResponse<String> response = graphApiHttpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() == 200) {
                // Parse message ID from response for tracing
                try {
                    JsonNode responseJson = objectMapper.readTree(response.body());
                    String messageId = responseJson.path("messages").path(0).path("id").asText("unknown");
                    // SEC FIX-4: Log masked phone, not raw recipientPhone
                    log.info("[WhatsApp] Message sent to {} — id={}", maskedPhone, messageId);
                } catch (Exception parseEx) {
                    log.info("[WhatsApp] Message sent to {} — status=200", maskedPhone);
                }
            } else {
                // P0-5: Increment alertable counter — every non-2xx means user never receives reply.
                // Counter fires before log so the metric is recorded even if the log call throws.
                sendFailureCounter.increment();
                // SEC FIX-4: Log masked phone and only the error code from Meta response body,
                // not the full body (which may contain token scope hints or internal details).
                // [WAB][SEND-FAIL] tag is grep-able in docker logs and can be used as an alert filter.
                // meta_error_code=190 → access token expired; rotate WHATSAPP_ACCESS_TOKEN.
                String errorCode = extractMetaErrorCode(response.body());
                log.error("[WAB][SEND-FAIL] Failed to send to {} — status={} meta_error_code={}. " +
                                "User did NOT receive the AI reply. " +
                                "If meta_error_code=190: rotate WHATSAPP_ACCESS_TOKEN.",
                        maskedPhone, response.statusCode(), errorCode);
            }

        } catch (Exception e) {
            // P0-5: Network/IO exceptions also count as send failures — user did not receive reply.
            sendFailureCounter.increment();
            // SEC FIX-4: Log masked phone, not raw recipientPhone
            // [WAB][SEND-FAIL] tag ensures this is captured by the same alert filter as HTTP failures.
            log.error("[WAB][SEND-FAIL] Exception sending message to {}: {}", maskedPhone, e.getMessage(), e);
        }
    }

    /**
     * Masks a phone number for safe logging. Shows only last 4 digits.
     * E.g. "5491112345678" → "***5678"
     * Mirrors the masking pattern from WhatsAppWebhookController.maskPhone().
     */
    private String maskPhone(String phone) {
        if (phone == null || phone.length() <= 4) return "***";
        return "***" + phone.substring(phone.length() - 4);
    }

    /**
     * Extracts only the numeric error code from a Meta Graph API error response body.
     * Returns the error code string (e.g. "190") or "unknown" if parsing fails.
     *
     * Avoids logging the full response body which may contain token scope hints
     * or partial credential information in Meta error messages.
     *
     * Example Meta error body: {"error":{"message":"...","type":"OAuthException","code":190,"fbtrace_id":"..."}}
     */
    private String extractMetaErrorCode(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) return "unknown";
        try {
            JsonNode errorNode = objectMapper.readTree(responseBody).path("error");
            if (!errorNode.isMissingNode()) {
                int code = errorNode.path("code").asInt(-1);
                return code >= 0 ? String.valueOf(code) : "unknown";
            }
        } catch (Exception ignored) {
            // Parsing failure is safe — return unknown rather than logging raw body
        }
        return "unknown";
    }
}
