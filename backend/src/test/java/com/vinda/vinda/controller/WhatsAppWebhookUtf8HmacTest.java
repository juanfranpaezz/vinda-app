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
 * UTF-8 HMAC integration tests for POST /api/whatsapp/webhook (WAB P1-3, 2026-04-23).
 *
 * Verifies that HMAC-SHA256 validation works correctly when the webhook payload contains
 * multi-byte UTF-8 characters: emojis (4-byte sequences), Spanish special chars (ñ, tildes),
 * and mixed ASCII+unicode text.
 *
 * Why this matters:
 *   Meta computes HMAC over raw UTF-8 bytes of the payload body. If either side (Meta or
 *   our controller) inadvertently uses a different encoding (e.g. Latin-1), the HMAC bytes
 *   differ and validation rejects legitimate messages from Spanish-speaking users.
 *
 *   The controller uses `payload.getBytes(StandardCharsets.UTF_8)` — this test proves that
 *   both the controller and the test helper agree on UTF-8 encoding, and that Spring MVC
 *   reads the request body without transcoding it (i.e. `@RequestBody String` gives raw UTF-8).
 *
 * Test cases:
 *   UTF8-1: Spanish characters (ñ, á, é, í, ó, ú) — common in Argentine user messages
 *   UTF8-2: Emoji characters (🎉, 🙏, 😊) — 4-byte UTF-8 sequences; highest risk of encoding bugs
 *   UTF8-3: Mixed ASCII + Spanish + emoji — realistic production message
 *   UTF8-4: Full JSON payload with unicode in every field — proves HMAC covers full body bytes
 *
 * @since 2026-04-23 (WAB P1-3 hardening)
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        // Secret deliberately contains non-ASCII to also test secret encoding (R-46: non-obvious)
        "whatsapp.app.secret=utf8-test-secret-ñoño-🔑",
        "whatsapp.verify.token=utf8-test-verify-token",
        "whatsapp.demo.mode=true",
        "whatsapp.demo.company.id=9002"
})
@DisplayName("WhatsApp Webhook — UTF-8 HMAC Integration Tests (WAB P1-3)")
class WhatsAppWebhookUtf8HmacTest {

    private static final String WEBHOOK_URL = "/api/whatsapp/webhook";

    // Must match whatsapp.app.secret in @TestPropertySource
    // Non-ASCII secret tests that the secret itself is handled as UTF-8 bytes (R-46)
    private static final String APP_SECRET = "utf8-test-secret-ñoño-🔑";

    private static final String SENDER_PHONE = "5491187654321";
    private static final String PHONE_NUMBER_ID = "utf8-test-phone-id-001";
    private static final Long COMPANY_ID = 9002L;
    private static final String SESSION_KEY = "wa:" + SENDER_PHONE;

    /**
     * Generous async wait — real Spring context startup can be slow in CI.
     * Services are mocked so actual processing completes near-instantly.
     */
    private static final long ASYNC_AWAIT_SECONDS = 5L;

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private VindaAIService vindaAIService;

    @MockBean
    private WhatsAppMessageService whatsAppMessageService;

    @MockBean
    private WhatsAppRoutingService whatsAppRoutingService;

    @BeforeEach
    void setUpDefaultStubs() {
        WhatsAppRoutingService.RoutingResult routingResult =
                new WhatsAppRoutingService.RoutingResult(COMPANY_ID, SESSION_KEY);
        when(whatsAppRoutingService.resolve(eq(SENDER_PHONE), eq(PHONE_NUMBER_ID)))
                .thenReturn(routingResult);

        AIChatResponseDTO stubbedAiResponse = AIChatResponseDTO.builder()
                .response("¡Perfecto! ¿En qué te puedo ayudar? 😊")
                .sessionId(SESSION_KEY)
                .toolsUsed(List.of())
                .build();
        when(vindaAIService.chat(eq(COMPANY_ID), eq(SESSION_KEY), anyString()))
                .thenReturn(stubbedAiResponse);
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // UTF8-1: Spanish special characters (ñ, á, é, í, ó, ú)
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UTF8-1: Payload with Spanish chars (ñ, tildes) — HMAC validates and AI is called")
    void spanishCharacters_hmacValidates_aiCalled() throws Exception {
        // Typical Argentine user message with common Spanish characters
        String messageText = "Hola, quisiera sacar un turno con María José para mañana";
        String payload = buildTextPayload("msg-utf8-1", SENDER_PHONE, PHONE_NUMBER_ID, messageText);

        // HMAC computed over UTF-8 bytes — matches exactly what controller does
        String signature = "sha256=" + computeHmacSha256(APP_SECRET, payload);

        mockMvc.perform(post(WEBHOOK_URL)
                        .header("X-Hub-Signature-256", signature)
                        // Content-Type charset=UTF-8 ensures Spring reads body as UTF-8
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload.getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().isOk())
                .andExpect(content().string("EVENT_RECEIVED"));

        // Verify AI was called with the original (unmangled) text
        await().atMost(ASYNC_AWAIT_SECONDS, TimeUnit.SECONDS).untilAsserted(() ->
                verify(vindaAIService, times(1)).chat(eq(COMPANY_ID), eq(SESSION_KEY), eq(messageText))
        );
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // UTF8-2: Emoji characters (4-byte UTF-8 sequences)
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UTF8-2: Payload with emojis (4-byte UTF-8 🎉🙏😊) — HMAC validates and AI is called")
    void emojiCharacters_hmacValidates_aiCalled() throws Exception {
        // 4-byte emoji sequences are the most common source of UTF-8 encoding bugs.
        // If either side counts bytes vs chars differently, HMAC will mismatch.
        String messageText = "Quiero un turno 🎉 gracias 🙏 me alegra mucho 😊";
        String payload = buildTextPayload("msg-utf8-2", SENDER_PHONE, PHONE_NUMBER_ID, messageText);

        String signature = "sha256=" + computeHmacSha256(APP_SECRET, payload);

        mockMvc.perform(post(WEBHOOK_URL)
                        .header("X-Hub-Signature-256", signature)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload.getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().isOk())
                .andExpect(content().string("EVENT_RECEIVED"));

        await().atMost(ASYNC_AWAIT_SECONDS, TimeUnit.SECONDS).untilAsserted(() ->
                verify(vindaAIService, times(1)).chat(eq(COMPANY_ID), eq(SESSION_KEY), eq(messageText))
        );
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // UTF8-3: Mixed ASCII + Spanish + emoji
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UTF8-3: Mixed ASCII + Spanish + emoji in single message — HMAC validates")
    void mixedCharacters_hmacValidates_aiCalled() throws Exception {
        // Realistic production message: mix of ASCII, accented chars, and emoji
        String messageText = "Buen día! Necesito un turno con Sebastián Núñez 🗓️ para el próximo lunes";
        String payload = buildTextPayload("msg-utf8-3", SENDER_PHONE, PHONE_NUMBER_ID, messageText);

        String signature = "sha256=" + computeHmacSha256(APP_SECRET, payload);

        mockMvc.perform(post(WEBHOOK_URL)
                        .header("X-Hub-Signature-256", signature)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload.getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().isOk())
                .andExpect(content().string("EVENT_RECEIVED"));

        await().atMost(ASYNC_AWAIT_SECONDS, TimeUnit.SECONDS).untilAsserted(() ->
                verify(vindaAIService, times(1)).chat(eq(COMPANY_ID), eq(SESSION_KEY), eq(messageText))
        );
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // UTF8-4: Unicode in payload structure fields (not just message text)
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UTF8-4: Unicode in full JSON payload body — HMAC covers all body bytes")
    void unicodeInFullPayload_hmacValidates() throws Exception {
        // This builds a payload where multiple fields contain unicode, proving
        // the HMAC covers the entire raw body bytes (not just the message field).
        String messageText = "ñoño";
        // Use a display_phone_number with unicode to test that the full body is hashed
        String rawPayload = """
                {
                  "object": "whatsapp_business_account",
                  "entry": [{
                    "id": "waba-id-ñ",
                    "changes": [{
                      "value": {
                        "messaging_product": "whatsapp",
                        "metadata": {
                          "display_phone_number": "NÚMERO-🔢",
                          "phone_number_id": "%s"
                        },
                        "messages": [{
                          "id": "msg-utf8-4",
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
                """.formatted(PHONE_NUMBER_ID, SENDER_PHONE, messageText);

        String signature = "sha256=" + computeHmacSha256(APP_SECRET, rawPayload);

        mockMvc.perform(post(WEBHOOK_URL)
                        .header("X-Hub-Signature-256", signature)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rawPayload.getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().isOk())
                .andExpect(content().string("EVENT_RECEIVED"));

        await().atMost(ASYNC_AWAIT_SECONDS, TimeUnit.SECONDS).untilAsserted(() ->
                verify(vindaAIService, times(1)).chat(eq(COMPANY_ID), eq(SESSION_KEY), eq(messageText))
        );
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // UTF8-5: Tampered UTF-8 payload — HMAC must reject (regression guard)
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UTF8-5: Tampered payload with unicode — HMAC rejects even with valid-looking unicode")
    void tamperedUnicodePayload_hmacRejects_403() throws Exception {
        // Build a valid payload and compute correct HMAC
        String originalText = "Hola buenas tardes 😊";
        String originalPayload = buildTextPayload("msg-utf8-5", SENDER_PHONE, PHONE_NUMBER_ID, originalText);
        String correctSignature = "sha256=" + computeHmacSha256(APP_SECRET, originalPayload);

        // Tamper by appending an extra character (common attack: extend JSON)
        // This also has a unicode char to ensure the HMAC check handles unicode in the tampered part
        String tamperedPayload = originalPayload.trim() + "ñ";

        mockMvc.perform(post(WEBHOOK_URL)
                        .header("X-Hub-Signature-256", correctSignature) // correct sig for ORIGINAL payload
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(tamperedPayload.getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().isForbidden());

        // No downstream calls on tampered payload
        verify(vindaAIService, never()).chat(any(), any(), any());
        verify(whatsAppRoutingService, never()).resolve(any(), any());
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // Helpers
    // ─────────────────────────────────────────────────────────────────────────────

    /**
     * Builds a minimal Meta webhook payload for a text message.
     *
     * Note: text body is embedded as a JSON string value. If the text contains characters
     * that need JSON escaping (backslash, double-quote), this helper would need escaping.
     * For the test cases here (Spanish chars + emoji), no JSON escaping is needed.
     */
    private String buildTextPayload(String messageId, String from, String phoneNumberId, String text) {
        return """
                {
                  "object": "whatsapp_business_account",
                  "entry": [{
                    "id": "test-waba-id",
                    "changes": [{
                      "value": {
                        "messaging_product": "whatsapp",
                        "metadata": {
                          "display_phone_number": "15550012345",
                          "phone_number_id": "%s"
                        },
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
                """.formatted(phoneNumberId, messageId, from, text);
    }

    /**
     * Computes HMAC-SHA256 using UTF-8 encoding on both secret and payload.
     *
     * Critical: MUST use identical algorithm to WhatsAppWebhookController.isSignatureValid():
     *   - HmacSHA256 algorithm
     *   - UTF-8 encoding for both key bytes AND payload bytes
     *   - HexFormat.of().formatHex() for hex output
     *
     * Any deviation in encoding here would cause test failures that are NOT real bugs
     * (false negatives) or mask real bugs (false positives). Both secret and payload
     * use UTF-8 to match exactly what Meta does on their side.
     */
    private String computeHmacSha256(String secret, String payload) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        // UTF-8 for secret: matches controller's appSecret.getBytes(StandardCharsets.UTF_8)
        SecretKeySpec secretKey = new SecretKeySpec(
                secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        mac.init(secretKey);
        // UTF-8 for payload: matches controller's payload.getBytes(StandardCharsets.UTF_8)
        byte[] digest = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(digest);
    }
}
