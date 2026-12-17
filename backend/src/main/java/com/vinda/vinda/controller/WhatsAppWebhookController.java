package com.vinda.vinda.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.service.VindaAIService;
import com.vinda.vinda.service.WhatsAppMessageService;
import com.vinda.vinda.service.WhatsAppRoutingService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

/**
 * WhatsApp Cloud API webhook controller.
 *
 * Endpoints:
 *   GET  /api/whatsapp/webhook — Meta webhook verification challenge
 *   POST /api/whatsapp/webhook — Incoming messages from Meta
 *
 * Both endpoints are PUBLIC (no JWT). Meta servers send webhooks server-to-server.
 *
 * Security model:
 *   GET  — verify_token checked against WHATSAPP_VERIFY_TOKEN env var (fails closed if not set)
 *   POST — HMAC-SHA256 signature validated via X-Hub-Signature-256 header
 *          using the Meta App Secret (WHATSAPP_APP_SECRET env var).
 *          If app secret is not configured, ALL POST requests are rejected.
 *
 * Processing model:
 *   The POST handler returns 200 immediately and processes the message async.
 *   Uses a bounded ThreadPoolTaskExecutor (waWebhookExecutor) to prevent thread leaks
 *   under Anthropic latency spikes — replaces the unbounded ForkJoinPool.commonPool (WAB P1-1).
 *   Meta retries on 5xx or timeout — returning 200 always prevents duplicate processing.
 *
 * @since 2026-04-10 (Kaszek × Anthropic Hackathon)
 */
@Slf4j
@RestController
@RequestMapping("/api/whatsapp")
public class WhatsAppWebhookController {

    /**
     * WHATSAPP_VERIFY_TOKEN must be set via environment variable.
     * Empty default forces the env var to be configured — fails closed on verification.
     */
    @Value("${whatsapp.verify.token:}")
    private String verifyToken;

    /**
     * WHATSAPP_APP_SECRET is the Meta App Secret (from Meta Developer Console > App > Settings).
     * Used to validate X-Hub-Signature-256 on every incoming POST.
     * If not set, all POST requests are rejected (fail-closed security posture).
     */
    @Value("${whatsapp.app.secret:}")
    private String appSecret;

    private final VindaAIService vindaAIService;
    private final WhatsAppMessageService whatsAppMessageService;
    private final WhatsAppRoutingService whatsAppRoutingService;
    private final ObjectMapper objectMapper;

    /**
     * Bounded executor for async webhook processing (WAB P1-1 hardening 2026-04-23).
     * Replaces CompletableFuture.runAsync() default ForkJoinPool.commonPool, which is unbounded
     * and can exhaust under Anthropic latency spikes, starving the JVM's parallel streams.
     * See WhatsAppAsyncConfig for sizing rationale (corePoolSize=4, max=16, queue=50).
     */
    private final Executor waWebhookExecutor;

    public WhatsAppWebhookController(
            VindaAIService vindaAIService,
            WhatsAppMessageService whatsAppMessageService,
            WhatsAppRoutingService whatsAppRoutingService,
            ObjectMapper objectMapper,
            @Qualifier("waWebhookExecutor") Executor waWebhookExecutor) {
        this.vindaAIService = vindaAIService;
        this.whatsAppMessageService = whatsAppMessageService;
        this.whatsAppRoutingService = whatsAppRoutingService;
        this.objectMapper = objectMapper;
        this.waWebhookExecutor = waWebhookExecutor;
    }

    /**
     * Deduplication cache for incoming Meta webhook message IDs.
     *
     * Problem: Meta retries the same webhook POST up to 3 times if the server
     * takes >5 seconds to respond (or returns 5xx). Without dedup, the bot
     * would answer the same user message 2-3 times, which is embarrassing in demos.
     *
     * Design: Caffeine in-memory cache. TTL 10 min (Meta retry window is well under that).
     * Max size 10K messages (~1 booking conversation = ~10 messages; supports 1K concurrent sessions).
     *
     * Trade-off: cache is lost on pod restart → retries arriving after a restart will re-process.
     * This is acceptable for the hackathon. For production scale: replace with Redis SETNX.
     *
     * @see <a href="https://developers.facebook.com/docs/whatsapp/cloud-api/webhooks/payload-examples">Meta retry policy</a>
     */
    private final Cache<String, Boolean> processedMessageIds = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterWrite(10, TimeUnit.MINUTES)
            .build();

    // -------------------------------------------------------------------------
    // GET /api/whatsapp/webhook — Meta verification challenge
    // -------------------------------------------------------------------------

    /**
     * Meta sends this request when you first configure the webhook URL in the
     * Meta Developer Console. If hub.verify_token matches, echo hub.challenge.
     *
     * Security: fails closed if WHATSAPP_VERIFY_TOKEN is not configured.
     *
     * @param mode      always "subscribe"
     * @param token     must match WHATSAPP_VERIFY_TOKEN
     * @param challenge random string that Meta expects back
     */
    @GetMapping("/webhook")
    public ResponseEntity<String> verifyWebhook(
            @RequestParam("hub.mode") String mode,
            @RequestParam("hub.verify_token") String token,
            @RequestParam("hub.challenge") String challenge) {

        if (verifyToken == null || verifyToken.isBlank()) {
            log.error("[WhatsApp] WHATSAPP_VERIFY_TOKEN not configured — rejecting verification request");
            return ResponseEntity.status(503).body("Service Unavailable");
        }

        log.info("[WhatsApp] Verification request — mode={}", mode);

        if ("subscribe".equals(mode) && verifyToken.equals(token)) {
            log.info("[WhatsApp] Webhook verified successfully");
            return ResponseEntity.ok(challenge);
        }

        log.warn("[WhatsApp] Verification failed — token mismatch");
        return ResponseEntity.status(403).body("Forbidden");
    }

    // -------------------------------------------------------------------------
    // POST /api/whatsapp/webhook — Incoming messages
    // -------------------------------------------------------------------------

    /**
     * Receives incoming WhatsApp messages from Meta.
     *
     * Security: validates X-Hub-Signature-256 HMAC before processing any payload.
     * Fails closed: if WHATSAPP_APP_SECRET is not configured, rejects all requests.
     *
     * Meta webhook payload structure (simplified):
     * <pre>
     * {
     *   "object": "whatsapp_business_account",
     *   "entry": [{
     *     "changes": [{
     *       "value": {
     *         "messages": [{
     *           "from": "5491112345678",
     *           "text": { "body": "Hola, quiero un turno" }
     *         }]
     *       }
     *     }]
     *   }]
     * }
     * </pre>
     *
     * Returns 200 immediately — processing is asynchronous to avoid Meta retries.
     */
    @PostMapping("/webhook")
    public ResponseEntity<String> receiveMessage(
            @RequestHeader(value = "X-Hub-Signature-256", required = false) String signature,
            @RequestBody String payloadJson) {

        // SECURITY: Validate HMAC signature before processing any payload.
        // Fail closed: if app secret is not configured, reject all requests.
        if (!isSignatureValid(signature, payloadJson)) {
            return ResponseEntity.status(403).body("Forbidden");
        }

        // Always return 200 to Meta immediately — prevent duplicate retries.
        // Bounded executor (waWebhookExecutor) replaces ForkJoinPool.commonPool to prevent
        // thread leaks under Anthropic latency spikes (WAB P1-1 hardening 2026-04-23).
        try {
            CompletableFuture.runAsync(() -> processWebhookPayload(payloadJson), waWebhookExecutor);
        } catch (RejectedExecutionException e) {
            // Pool + queue are full (Anthropic severely degraded). Message is dropped;
            // Meta will retry within its 36h window. Log at WARN — not ERROR — because
            // this is a capacity signal, not a bug. Meta handles the retry.
            log.warn("[WhatsApp] Webhook executor at capacity — message dropped, Meta will retry: {}", e.getMessage());
        }
        return ResponseEntity.ok("EVENT_RECEIVED");
    }

    // -------------------------------------------------------------------------
    // Private: HMAC-SHA256 signature validation
    // -------------------------------------------------------------------------

    /**
     * Validates the X-Hub-Signature-256 header sent by Meta.
     *
     * Meta computes: HMAC-SHA256(appSecret, rawPayloadBytes) and sends it as
     * "sha256=<hex_digest>". We compute the same and compare with constant-time
     * equality to prevent timing attacks.
     *
     * @param signature  the X-Hub-Signature-256 header value (may be null)
     * @param payload    the raw request body string
     * @return true if the signature is valid, false otherwise
     */
    private boolean isSignatureValid(String signature, String payload) {
        if (appSecret == null || appSecret.isBlank()) {
            log.error("[WhatsApp] WHATSAPP_APP_SECRET not configured — rejecting webhook POST (fail-closed)");
            return false;
        }

        if (signature == null || !signature.startsWith("sha256=")) {
            log.warn("[WhatsApp] Missing or malformed X-Hub-Signature-256 header — rejecting request");
            return false;
        }

        try {
            String receivedHex = signature.substring("sha256=".length());

            Mac mac = Mac.getInstance("HmacSHA256");
            SecretKeySpec secretKey = new SecretKeySpec(
                    appSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
            mac.init(secretKey);
            byte[] computedBytes = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            String computedHex = HexFormat.of().formatHex(computedBytes);

            // Constant-time comparison to prevent timing attacks
            boolean valid = constantTimeEquals(computedHex, receivedHex);
            if (!valid) {
                log.warn("[WhatsApp] HMAC signature mismatch — possible forged request rejected");
            }
            return valid;
        } catch (Exception e) {
            log.error("[WhatsApp] Error validating webhook signature: {}", e.getMessage());
            return false;
        }
    }

    /**
     * Constant-time string comparison to prevent timing oracle attacks.
     * Returns false immediately on length mismatch (safe: length is not secret here).
     */
    private boolean constantTimeEquals(String a, String b) {
        if (a.length() != b.length()) return false;
        int result = 0;
        for (int i = 0; i < a.length(); i++) {
            result |= a.charAt(i) ^ b.charAt(i);
        }
        return result == 0;
    }

    // -------------------------------------------------------------------------
    // Private processing logic
    // -------------------------------------------------------------------------

    /**
     * Parses the Meta webhook payload and routes the message to the AI service.
     * Runs asynchronously — exceptions must be caught here (no upstream handler).
     */
    private void processWebhookPayload(String payloadJson) {
        try {
            JsonNode root = objectMapper.readTree(payloadJson);

            // Validate object type
            String objectType = root.path("object").asText();
            if (!"whatsapp_business_account".equals(objectType)) {
                log.debug("[WhatsApp] Ignoring non-message webhook object={}", objectType);
                return;
            }

            // Navigate: entry[0].changes[0].value
            JsonNode entry = root.path("entry").path(0);
            if (entry.isMissingNode()) return;

            JsonNode change = entry.path("changes").path(0);
            if (change.isMissingNode()) return;

            JsonNode value = change.path("value");
            if (value.isMissingNode()) return;

            // SEC WA-AI-04: Extract the receiving WABA phone number ID from webhook metadata.
            // This identifies WHICH company's number received the message, enabling multi-tenant routing.
            // Meta provides this in value.metadata.phone_number_id
            String receivingPhoneNumberId = value.path("metadata").path("phone_number_id").asText(null);

            // Meta sends status updates (delivered, read) in the same webhook structure
            // but without a "messages" field — skip them silently
            JsonNode messagesNode = value.path("messages");
            if (messagesNode.isMissingNode() || !messagesNode.isArray() || messagesNode.isEmpty()) {
                log.debug("[WhatsApp] No messages in payload (status update or empty) — skipping");
                return;
            }

            // Process each message (usually just one per webhook call)
            for (JsonNode message : messagesNode) {
                processIncomingMessage(message, receivingPhoneNumberId);
            }

        } catch (Exception e) {
            log.error("[WhatsApp] Error processing webhook payload: {}", e.getMessage(), e);
        }
    }

    /**
     * Processes a single incoming WhatsApp message node.
     *
     * @param message               the message JsonNode from the webhook payload
     * @param receivingPhoneNumberId the Meta WABA phone_number_id that received the message
     *                              (used for multi-tenant routing — see WA-AI-04)
     */
    private void processIncomingMessage(JsonNode message, String receivingPhoneNumberId) {
        try {
            String senderPhone = message.path("from").asText();
            String messageId = message.path("id").asText("unknown");
            String messageType = message.path("type").asText();

            // CAMBIO 2 — Deduplication: skip messages already processed (Meta retries).
            // Meta retries the same webhook POST up to 3 times on timeout or 5xx.
            // We mark the messageId BEFORE routing to AI so that even if routing is slow,
            // a concurrent retry sees the id in the cache and returns without processing.
            // If the put happened but AI call failed, the user loses that message — acceptable
            // vs. the alternative of duplicate responses that are visible and embarrassing.
            if (processedMessageIds.getIfPresent(messageId) != null) {
                log.info("[WhatsApp] Duplicate messageId={} — skipping (Meta retry)", messageId);
                return;
            }
            processedMessageIds.put(messageId, Boolean.TRUE);

            // CAMBIO 1 — Non-text message reply.
            // Argentina's WhatsApp culture = heavy audio/image usage.
            // Without a reply, the bot appears broken when receiving voice notes.
            // Reply with a friendly text-only notice instead of silently ignoring.
            if (!"text".equals(messageType)) {
                log.info("[WhatsApp] Non-text message received type={} from={} — sending text-only notice",
                        messageType, maskPhone(senderPhone));
                if (!senderPhone.isBlank()) {
                    whatsAppMessageService.sendTextMessage(senderPhone,
                            "Hola! Por ahora solo puedo procesar texto. ¿Me lo podés escribir? 🙏");
                }
                return;
            }

            String messageText = message.path("text").path("body").asText();

            if (senderPhone.isBlank() || messageText.isBlank()) {
                log.warn("[WhatsApp] Received message with blank sender or text — id={}", messageId);
                return;
            }

            // SEC: Log masked phone (last 4 digits only) — never log full phone number (PII)
            String maskedPhone = maskPhone(senderPhone);
            log.info("[WhatsApp] Received message from={} id={} text_length={}",
                    maskedPhone, messageId, messageText.length());

            // SEC WA-AI-04: Route to the correct company using WABA phone number ID mapping.
            // Returns null if no company is mapped to this WABA number (production mode).
            WhatsAppRoutingService.RoutingResult routing =
                    whatsAppRoutingService.resolve(senderPhone, receivingPhoneNumberId);

            if (routing == null) {
                // No company found for this WABA number — discard message silently.
                // Error is already logged in WhatsAppRoutingService.resolve().
                return;
            }

            // Call AI service — phone number is used as session key for conversation continuity
            var aiResponse = vindaAIService.chat(
                    routing.companyId(),
                    routing.sessionKey(),
                    messageText
            );

            log.info("[WhatsApp] AI responded to {} — tools_used={} response_length={}",
                    maskedPhone, aiResponse.getToolsUsed(), aiResponse.getResponse().length());

            // Send response back via WhatsApp
            whatsAppMessageService.sendTextMessage(senderPhone, aiResponse.getResponse());

        } catch (Exception e) {
            log.error("[WhatsApp] Error processing individual message: {}", e.getMessage(), e);
        }
    }

    /**
     * Masks a phone number for safe logging. Shows only last 4 digits.
     * E.g. "5491112345678" → "***5678"
     */
    private String maskPhone(String phone) {
        if (phone == null || phone.length() <= 4) return "***";
        return "***" + phone.substring(phone.length() - 4);
    }
}
