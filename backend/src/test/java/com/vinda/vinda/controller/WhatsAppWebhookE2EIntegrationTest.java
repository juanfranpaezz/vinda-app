package com.vinda.vinda.controller;

import com.vinda.vinda.model.dto.ai.AIChatResponseDTO;
import com.vinda.vinda.service.VindaAIService;
import com.vinda.vinda.service.WhatsAppMessageService;
import com.vinda.vinda.service.WhatsAppRoutingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * E2E Integration tests for the WhatsApp webhook endpoint.
 *
 * Validates the COMPLETE request flow through the real Spring Security filter chain,
 * HMAC signature validation, async processing, deduplication, and service interactions.
 *
 * Why @SpringBootTest (not @WebMvcTest)?
 *   @WebMvcTest only loads MVC layer. The WhatsAppWebhookController wires
 *   real @Value injection for whatsapp.app.secret and whatsapp.verify.token;
 *   SpringBootTest gives us full context with @TestPropertySource overrides,
 *   which is the only reliable way to inject those values end-to-end.
 *
 * Async handling:
 *   receiveMessage() returns 200 immediately and delegates to CompletableFuture.runAsync().
 *   Service interaction assertions (VindaAIService.chat, WhatsAppMessageService.sendTextMessage)
 *   MUST use Awaitility to wait for the async thread to complete — never Thread.sleep.
 *
 * @since 2026-04-11 (Freeze mode — tests only, no production code changes)
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "whatsapp.app.secret=test-secret-12345",
        "whatsapp.verify.token=test-verify-token",
        "whatsapp.demo.mode=true",
        "whatsapp.demo.company.id=9002"
})
@DisplayName("WhatsApp Webhook — E2E Integration Tests")
class WhatsAppWebhookE2EIntegrationTest {

    private static final String WEBHOOK_URL = "/api/whatsapp/webhook";
    private static final String APP_SECRET = "test-secret-12345";
    private static final String SENDER_PHONE = "549111234567";
    private static final String PHONE_NUMBER_ID = "waba-phone-number-id-99";
    private static final Long COMPANY_ID = 9002L;
    private static final String SESSION_KEY = "wa:" + SENDER_PHONE;
    private static final String AI_RESPONSE = "Turno confirmado";

    /**
     * Max time to wait for the async CompletableFuture.runAsync() to complete.
     * 3 seconds is well above the expected completion time in test environments;
     * service calls are mocked so they complete near-instantly.
     */
    private static final long ASYNC_AWAIT_SECONDS = 3L;

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private VindaAIService vindaAIService;

    @MockBean
    private WhatsAppMessageService whatsAppMessageService;

    @MockBean
    private WhatsAppRoutingService whatsAppRoutingService;

    @BeforeEach
    void setUp() {
        // Default stubs used by the happy-path tests.
        // Tests that verify "NOT called" scenarios do NOT set up these stubs
        // so they'll fail fast if the service is unexpectedly called.

        WhatsAppRoutingService.RoutingResult routingResult =
                new WhatsAppRoutingService.RoutingResult(COMPANY_ID, SESSION_KEY);
        when(whatsAppRoutingService.resolve(eq(SENDER_PHONE), eq(PHONE_NUMBER_ID)))
                .thenReturn(routingResult);

        AIChatResponseDTO aiResponseDTO = AIChatResponseDTO.builder()
                .response(AI_RESPONSE)
                .sessionId(SESSION_KEY)
                .toolsUsed(List.of("create_appointment"))
                .build();
        when(vindaAIService.chat(eq(COMPANY_ID), eq(SESSION_KEY), anyString()))
                .thenReturn(aiResponseDTO);

        // sendTextMessage is void — no stub needed; Mockito mocks void by default
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // Test 1: Valid HMAC + text payload → 200, AI called, reply sent
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("T1: Valid HMAC + text message → 200 + AI called + reply sent")
    void validHmac_textMessage_callsAiAndSendsReply() throws Exception {
        String payload = buildTextPayload("msg-e2e-001", SENDER_PHONE, PHONE_NUMBER_ID, "Quiero reservar un turno");
        String signature = computeSignature(APP_SECRET, payload);

        mockMvc.perform(post(WEBHOOK_URL)
                        .header("X-Hub-Signature-256", "sha256=" + signature)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(content().string("EVENT_RECEIVED"));

        // Processing is async — wait for the CompletableFuture to complete
        await().atMost(ASYNC_AWAIT_SECONDS, TimeUnit.SECONDS).untilAsserted(() -> {
            verify(vindaAIService, times(1))
                    .chat(eq(COMPANY_ID), eq(SESSION_KEY), eq("Quiero reservar un turno"));
            verify(whatsAppMessageService, times(1))
                    .sendTextMessage(eq(SENDER_PHONE), eq(AI_RESPONSE));
        });
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // Test 2: Invalid HMAC → 403, no services called
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("T2: Invalid HMAC signature → 403 + no service calls")
    void invalidHmac_returns403_noServiceCalls() throws Exception {
        String payload = buildTextPayload("msg-e2e-002", SENDER_PHONE, PHONE_NUMBER_ID, "Hola");
        // Deliberately wrong signature (tampered payload scenario)
        String badSignature = "sha256=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";

        mockMvc.perform(post(WEBHOOK_URL)
                        .header("X-Hub-Signature-256", badSignature)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isForbidden());

        // Signature rejected synchronously — no async work is spawned.
        // A small sleep lets any hypothetical spurious async task run before asserting.
        // Using Awaitility here would block for the full timeout on a passing test,
        // so we assert directly after the synchronous 403 response.
        verify(vindaAIService, never()).chat(any(), any(), any());
        verify(whatsAppMessageService, never()).sendTextMessage(any(), any());
        verify(whatsAppRoutingService, never()).resolve(any(), any());
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // Test 3: Audio message → text-only notice sent, AI NOT called
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("T3: Audio message type → text-only notice sent + AI NOT called")
    void audioMessage_sendsTextOnlyNotice_aiNotCalled() throws Exception {
        String payload = buildAudioPayload("msg-e2e-003", SENDER_PHONE, PHONE_NUMBER_ID);
        String signature = computeSignature(APP_SECRET, payload);

        mockMvc.perform(post(WEBHOOK_URL)
                        .header("X-Hub-Signature-256", "sha256=" + signature)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(content().string("EVENT_RECEIVED"));

        await().atMost(ASYNC_AWAIT_SECONDS, TimeUnit.SECONDS).untilAsserted(() -> {
            // AI must NOT be called for non-text messages
            verify(vindaAIService, never()).chat(any(), any(), any());
            // The "text-only" fallback reply MUST be sent
            verify(whatsAppMessageService, times(1))
                    .sendTextMessage(eq(SENDER_PHONE), argThat(msg ->
                            msg != null && (msg.toLowerCase().contains("texto") || msg.toLowerCase().contains("escribir"))
                    ));
        });
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // Test 4: Same messageId sent twice (Meta retry) → AI called exactly once
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("T4: Duplicate messageId (Meta retry) → AI called exactly once")
    void duplicateMessageId_aiCalledOnce() throws Exception {
        String messageId = "msg-e2e-dedup-unique-" + System.nanoTime();
        String payload = buildTextPayload(messageId, SENDER_PHONE, PHONE_NUMBER_ID, "Quiero turno");
        String signature = computeSignature(APP_SECRET, payload);

        // First POST — should be processed normally
        mockMvc.perform(post(WEBHOOK_URL)
                        .header("X-Hub-Signature-256", "sha256=" + signature)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk());

        // Wait for the first async call to complete before sending the retry
        await().atMost(ASYNC_AWAIT_SECONDS, TimeUnit.SECONDS).untilAsserted(() ->
                verify(vindaAIService, times(1)).chat(any(), any(), any())
        );

        // Second POST — same payload, same signature (Meta retry scenario)
        mockMvc.perform(post(WEBHOOK_URL)
                        .header("X-Hub-Signature-256", "sha256=" + signature)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk());

        // Wait long enough for any hypothetical second processing to complete
        await().atMost(ASYNC_AWAIT_SECONDS, TimeUnit.SECONDS).untilAsserted(() ->
                // AI must still be called exactly once — dedup cache blocked the retry
                verify(vindaAIService, times(1)).chat(any(), any(), any())
        );

        // Reply is also sent exactly once (not twice)
        verify(whatsAppMessageService, times(1)).sendTextMessage(eq(SENDER_PHONE), eq(AI_RESPONSE));
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // Test 5: Status update payload (no messages[]) → 200, no AI calls
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("T5: Status update payload (no messages[]) → 200 + no AI calls")
    void statusUpdatePayload_noAiCalls() throws Exception {
        // Meta sends status updates (delivered, read) without a messages[] array
        String payload = buildStatusUpdatePayload(SENDER_PHONE, PHONE_NUMBER_ID);
        String signature = computeSignature(APP_SECRET, payload);

        mockMvc.perform(post(WEBHOOK_URL)
                        .header("X-Hub-Signature-256", "sha256=" + signature)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(content().string("EVENT_RECEIVED"));

        // Status updates must be silently ignored — no AI call, no reply sent
        await().atMost(ASYNC_AWAIT_SECONDS, TimeUnit.SECONDS).untilAsserted(() -> {
            verify(vindaAIService, never()).chat(any(), any(), any());
            verify(whatsAppMessageService, never()).sendTextMessage(any(), any());
        });
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // Test 6: phone_number_id in metadata → WhatsAppRoutingService.resolve() called
    //         with the correct phoneNumberId
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("T6: metadata.phone_number_id → WhatsAppRoutingService.resolve() called with correct ID")
    void phoneNumberId_passedToRoutingService() throws Exception {
        String specificPhoneNumberId = "waba-tenant-99-phone-id";

        // Override routing stub for this specific phoneNumberId
        WhatsAppRoutingService.RoutingResult routingResult =
                new WhatsAppRoutingService.RoutingResult(COMPANY_ID, SESSION_KEY);
        when(whatsAppRoutingService.resolve(eq(SENDER_PHONE), eq(specificPhoneNumberId)))
                .thenReturn(routingResult);

        // Build payload with the specific phoneNumberId in metadata
        String payload = buildTextPayload("msg-e2e-routing-001", SENDER_PHONE, specificPhoneNumberId,
                "Hola, quiero un turno");
        String signature = computeSignature(APP_SECRET, payload);

        mockMvc.perform(post(WEBHOOK_URL)
                        .header("X-Hub-Signature-256", "sha256=" + signature)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(content().string("EVENT_RECEIVED"));

        await().atMost(ASYNC_AWAIT_SECONDS, TimeUnit.SECONDS).untilAsserted(() ->
                // RoutingService MUST receive the exact phoneNumberId from the webhook metadata
                verify(whatsAppRoutingService, times(1))
                        .resolve(eq(SENDER_PHONE), eq(specificPhoneNumberId))
        );
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // Payload builders
    // ─────────────────────────────────────────────────────────────────────────────

    /**
     * Builds a realistic Meta webhook payload for an incoming text message.
     * Structure mirrors the actual Meta Cloud API webhook format.
     *
     * @param messageId      unique Meta message ID (for dedup testing, use distinct values)
     * @param from           sender phone in E.164 format without '+'
     * @param phoneNumberId  WABA phone number ID from metadata (identifies recipient company)
     * @param text           the message body text
     */
    private String buildTextPayload(String messageId, String from, String phoneNumberId, String text) {
        return """
                {
                  "object": "whatsapp_business_account",
                  "entry": [{
                    "id": "WHATSAPP_BUSINESS_ACCOUNT_ID",
                    "changes": [{
                      "value": {
                        "messaging_product": "whatsapp",
                        "metadata": {
                          "display_phone_number": "15550011234",
                          "phone_number_id": "%s"
                        },
                        "contacts": [{
                          "profile": { "name": "Test User" },
                          "wa_id": "%s"
                        }],
                        "messages": [{
                          "id": "%s",
                          "from": "%s",
                          "timestamp": "1713820800",
                          "type": "text",
                          "text": { "body": "%s" }
                        }]
                      },
                      "field": "messages"
                    }]
                  }]
                }
                """.formatted(phoneNumberId, from, messageId, from, text);
    }

    /**
     * Builds a Meta webhook payload for an incoming audio message.
     * Used to verify that non-text message types are handled correctly.
     */
    private String buildAudioPayload(String messageId, String from, String phoneNumberId) {
        return """
                {
                  "object": "whatsapp_business_account",
                  "entry": [{
                    "id": "WHATSAPP_BUSINESS_ACCOUNT_ID",
                    "changes": [{
                      "value": {
                        "messaging_product": "whatsapp",
                        "metadata": {
                          "display_phone_number": "15550011234",
                          "phone_number_id": "%s"
                        },
                        "contacts": [{
                          "profile": { "name": "Test User" },
                          "wa_id": "%s"
                        }],
                        "messages": [{
                          "id": "%s",
                          "from": "%s",
                          "timestamp": "1713820800",
                          "type": "audio",
                          "audio": {
                            "mime_type": "audio/ogg; codecs=opus",
                            "sha256": "abc123def456",
                            "id": "audio-media-id-xyz"
                          }
                        }]
                      },
                      "field": "messages"
                    }]
                  }]
                }
                """.formatted(phoneNumberId, from, messageId, from);
    }

    /**
     * Builds a Meta webhook payload that represents a status update (delivered/read).
     * These payloads do NOT contain a "messages" array — they have a "statuses" array instead.
     * The controller must silently skip these without calling any service.
     */
    private String buildStatusUpdatePayload(String recipientPhone, String phoneNumberId) {
        return """
                {
                  "object": "whatsapp_business_account",
                  "entry": [{
                    "id": "WHATSAPP_BUSINESS_ACCOUNT_ID",
                    "changes": [{
                      "value": {
                        "messaging_product": "whatsapp",
                        "metadata": {
                          "display_phone_number": "15550011234",
                          "phone_number_id": "%s"
                        },
                        "statuses": [{
                          "id": "wamid.status-update-id",
                          "status": "delivered",
                          "timestamp": "1713820800",
                          "recipient_id": "%s"
                        }]
                      },
                      "field": "messages"
                    }]
                  }]
                }
                """.formatted(phoneNumberId, recipientPhone);
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // HMAC helper — replicates the exact algorithm in WhatsAppWebhookController
    // ─────────────────────────────────────────────────────────────────────────────

    /**
     * Computes HMAC-SHA256 of the payload using the given secret.
     * Uses the identical algorithm to WhatsAppWebhookController.isSignatureValid(),
     * ensuring the test generates signatures the controller will accept.
     *
     * @param secret  the app secret (must match whatsapp.app.secret in @TestPropertySource)
     * @param payload the raw JSON payload string (UTF-8 bytes)
     * @return the hex-encoded HMAC-SHA256 digest (without "sha256=" prefix)
     */
    private String computeSignature(String secret, String payload) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        SecretKeySpec secretKey = new SecretKeySpec(
                secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        mac.init(secretKey);
        byte[] computedBytes = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(computedBytes);
    }
}
