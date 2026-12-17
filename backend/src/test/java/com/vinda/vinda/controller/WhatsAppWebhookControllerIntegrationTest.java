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
 * Integration tests for POST /api/whatsapp/webhook — focused on security boundary cases.
 *
 * This file covers three targeted scenarios against the full Spring context:
 *   IT-WA-1: Happy path — valid HMAC + text payload → 200 + AI called
 *   IT-WA-2: Invalid HMAC — tampered signature → 403 + no service calls
 *   IT-WA-3: Missing X-Hub-Signature-256 header entirely → 403 + no service calls
 *
 * Note: broader E2E scenarios (dedup, audio messages, status updates, routing) are covered
 * in WhatsAppWebhookE2EIntegrationTest. This file is focused specifically on the HMAC
 * validation boundary, which is the primary security gate for the webhook endpoint.
 *
 * Async handling: receiveMessage() returns 200 immediately; actual processing runs in
 * CompletableFuture.runAsync(). Service interaction assertions use Awaitility.
 *
 * @since 2026-04-23 (QA-11 AI integration tests)
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        // These values MUST match the constants below for the test HMAC to verify correctly
        "whatsapp.app.secret=integration-test-secret-99",
        "whatsapp.verify.token=integration-test-verify-token-99",
        // Demo mode routes all unresolved WABA numbers to a test company
        "whatsapp.demo.mode=true",
        "whatsapp.demo.company.id=9001"
})
@DisplayName("WhatsApp Webhook — Security Boundary Integration Tests")
class WhatsAppWebhookControllerIntegrationTest {

    private static final String WEBHOOK_URL = "/api/whatsapp/webhook";

    // Must match whatsapp.app.secret in @TestPropertySource — used to generate valid HMACs
    private static final String APP_SECRET = "integration-test-secret-99";

    private static final String SENDER_PHONE = "5491198765432";
    private static final String PHONE_NUMBER_ID = "test-phone-number-id-001";
    private static final Long COMPANY_ID = 9001L;
    private static final String SESSION_KEY = "wa:" + SENDER_PHONE;

    /**
     * Max seconds to wait for CompletableFuture.runAsync() to finish.
     * Services are mocked so they complete near-instantly; 3s gives generous headroom.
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
    void setUpDefaultStubs() {
        // Default routing stub — used by the happy path test.
        // Tests that assert "NOT called" do NOT rely on this stub.
        WhatsAppRoutingService.RoutingResult routingResult =
                new WhatsAppRoutingService.RoutingResult(COMPANY_ID, SESSION_KEY);
        when(whatsAppRoutingService.resolve(eq(SENDER_PHONE), eq(PHONE_NUMBER_ID)))
                .thenReturn(routingResult);

        // Default AI stub — returns a simple response for any chat call
        AIChatResponseDTO stubbedAiResponse = AIChatResponseDTO.builder()
                .response("¿En qué te puedo ayudar hoy?")
                .sessionId(SESSION_KEY)
                .toolsUsed(List.of())
                .build();
        when(vindaAIService.chat(eq(COMPANY_ID), eq(SESSION_KEY), anyString()))
                .thenReturn(stubbedAiResponse);
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // IT-WA-1: Happy path — valid HMAC → 200 + AI called + reply sent
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("IT-WA-1: Valid HMAC + text message → 200 + AI called + WhatsApp reply sent")
    void validHmac_textMessage_returns200_aiCalledAndReplySent() throws Exception {
        String messageText = "Hola, quiero saber los turnos disponibles";
        String payload = buildTextPayload("msg-it-wa-001", SENDER_PHONE, PHONE_NUMBER_ID, messageText);

        // HMAC must be computed over the exact same bytes the controller will receive
        String signature = "sha256=" + computeHmacSha256(APP_SECRET, payload);

        mockMvc.perform(post(WEBHOOK_URL)
                        .header("X-Hub-Signature-256", signature)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(content().string("EVENT_RECEIVED"));

        // Processing is async — use Awaitility instead of Thread.sleep
        await().atMost(ASYNC_AWAIT_SECONDS, TimeUnit.SECONDS).untilAsserted(() -> {
            verify(vindaAIService, times(1))
                    .chat(eq(COMPANY_ID), eq(SESSION_KEY), eq(messageText));
            verify(whatsAppMessageService, times(1))
                    .sendTextMessage(eq(SENDER_PHONE), eq("¿En qué te puedo ayudar hoy?"));
        });
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // IT-WA-2: Invalid HMAC — tampered signature → 403, no service calls
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("IT-WA-2: Invalid HMAC (tampered signature) → 403 Forbidden + no service calls")
    void invalidHmac_returns403_noServiceCallsMade() throws Exception {
        String payload = buildTextPayload("msg-it-wa-002", SENDER_PHONE, PHONE_NUMBER_ID, "Hola");

        // Deliberately forge a wrong signature (simulates attacker sending fake webhook)
        // 64 hex chars but computed against a wrong key — controller's constant-time compare will fail
        String forgerySignature = "sha256=0000000000000000000000000000000000000000000000000000000000000000";

        mockMvc.perform(post(WEBHOOK_URL)
                        .header("X-Hub-Signature-256", forgerySignature)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isForbidden());

        // HMAC validation is synchronous — 403 means no async work was scheduled.
        // Assert directly (not via Awaitility) to avoid unnecessary 3-second waits on passing tests.
        verify(vindaAIService, never()).chat(any(), any(), any());
        verify(whatsAppMessageService, never()).sendTextMessage(any(), any());
        verify(whatsAppRoutingService, never()).resolve(any(), any());
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // IT-WA-3: Missing X-Hub-Signature-256 header → 403, no service calls
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("IT-WA-3: Missing X-Hub-Signature-256 header → 403 Forbidden + no service calls")
    void missingSignatureHeader_returns403_noServiceCallsMade() throws Exception {
        // Omitting the header entirely tests the `signature == null` branch in isSignatureValid().
        // This covers the scenario where an attacker probes the endpoint without knowing Meta's format.
        String payload = buildTextPayload("msg-it-wa-003", SENDER_PHONE, PHONE_NUMBER_ID, "Quiero turno");

        mockMvc.perform(post(WEBHOOK_URL)
                        // Intentionally no X-Hub-Signature-256 header
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isForbidden());

        // Fail-closed confirmed: no downstream processing when header is absent
        verify(vindaAIService, never()).chat(any(), any(), any());
        verify(whatsAppMessageService, never()).sendTextMessage(any(), any());
        verify(whatsAppRoutingService, never()).resolve(any(), any());
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // Helpers
    // ─────────────────────────────────────────────────────────────────────────────

    /**
     * Builds a minimal but realistic Meta webhook payload for a text message.
     * Structure mirrors the Meta Cloud API format; only fields used by the controller are set.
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
     * Computes HMAC-SHA256 of a payload using the given secret.
     *
     * Must use identical algorithm to WhatsAppWebhookController.isSignatureValid()
     * so that signatures generated here pass the controller's validation.
     * Both use HmacSHA256 over UTF-8 bytes with HexFormat output.
     */
    private String computeHmacSha256(String secret, String payload) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        SecretKeySpec secretKey = new SecretKeySpec(
                secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        mac.init(secretKey);
        byte[] digest = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(digest);
    }
}
