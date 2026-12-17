package com.vinda.vinda.controller;

import com.vinda.vinda.service.VindaAIService;
import com.vinda.vinda.service.WhatsAppMessageService;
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
import java.util.concurrent.TimeUnit;

import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * P0 Production mode test for the WhatsApp webhook: fail-secure silent discard.
 *
 * Requirement (Audit W22 §G P0-2, §C failure mode 3):
 *   When whatsapp.demo.mode=false AND a POST arrives for an unknown WABA phone_number_id
 *   (one that maps to no Company row in DB), the webhook MUST:
 *     1. Return HTTP 200 to Meta — prevents Meta retry storm (36h window).
 *     2. Call VindaAIService.chat() ZERO times — no AI processing for unknown tenant.
 *     3. Call WhatsAppMessageService.sendTextMessage() ZERO times — no outbound message.
 *
 * This is the "fail-secure silent" posture: unknown tenants are silently discarded,
 * not routed to a fallback company (which would be a critical cross-tenant data leak).
 *
 * Contrast with demo mode (whatsapp.demo.mode=true): unknown WABA → demoCompanyId fallback.
 * That path is intentional only for hackathon/demo environments, never for production.
 *
 * What is real vs mocked here:
 *   - WhatsAppWebhookController: REAL (full Spring context)
 *   - WhatsAppRoutingService: REAL — it reads the H2 DB and returns null for unknown IDs
 *     in production mode. Not mocked so we prove the real routing logic is fail-secure.
 *   - VindaAIService: @MockBean — captures invocations; we assert 0 calls.
 *   - WhatsAppMessageService: @MockBean — captures invocations; we assert 0 calls.
 *   - CompanyRepository H2: real but empty for these test payloads (no Company seeded
 *     with "prod-test-unknown-waba-777"), so findByWabaPhoneNumberIdAndIsActiveTrue() returns empty.
 *
 * @since 2026-04-23 (P0 audit W22 — demoMode=false fail-secure verification)
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "whatsapp.app.secret=prod-mode-test-secret-xyz",
        "whatsapp.verify.token=prod-mode-test-verify-token",
        // CRITICAL: demo mode OFF = production posture.
        // Unknown WABA IDs MUST be rejected (null returned by WhatsAppRoutingService),
        // never routed to a fallback company.
        "whatsapp.demo.mode=false",
        // demoCompanyId is irrelevant with demo.mode=false, but set to 0 to catch
        // any accidental fallback routing (0 would not match any real company)
        "whatsapp.demo.company.id=0"
})
@DisplayName("WhatsApp Webhook — P0 Production Mode Fail-Secure Tests")
class WhatsAppWebhookProductionModeTest {

    private static final String WEBHOOK_URL = "/api/whatsapp/webhook";
    private static final String APP_SECRET = "prod-mode-test-secret-xyz";

    // A WABA phone_number_id with no matching Company row in H2 test DB
    private static final String UNKNOWN_WABA_ID = "prod-test-unknown-waba-777";
    private static final String SENDER_PHONE = "5499988776655";

    /**
     * Wait time for async processing to either complete or (correctly) NOT happen.
     * Using Awaitility with a grace period to confirm 0 calls without false negatives.
     */
    private static final long ASYNC_GRACE_SECONDS = 2L;
    private static final long ASYNC_MAX_SECONDS = 3L;

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private VindaAIService vindaAIService;

    @MockBean
    private WhatsAppMessageService whatsAppMessageService;

    // ─────────────────────────────────────────────────────────────────────────────
    // PROD-1: Unknown WABA ID + demoMode=false → 200 (no Meta retry) + 0 AI calls
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("PROD-1: Unknown WABA ID + demoMode=false → 200 to Meta + 0 AI calls + 0 send calls")
    void unknownWabaId_productionMode_returns200_zeroAiCalls_zeroSendCalls() throws Exception {
        String msgId = "prod-msg-unknown-" + System.nanoTime();
        String payload = buildTextPayload(msgId, SENDER_PHONE, UNKNOWN_WABA_ID,
                "Quiero reservar un turno con un negocio que no existe en VINDA");
        String signature = "sha256=" + computeHmacSha256(APP_SECRET, payload);

        // Step 1: webhook must return 200 — prevents Meta from retrying for 36 hours
        mockMvc.perform(post(WEBHOOK_URL)
                        .header("X-Hub-Signature-256", signature)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(content().string("EVENT_RECEIVED"));

        // Step 2: wait for async processing to complete (or confirm it was a no-op).
        // The async thread runs synchronously in tests because the controller spawns
        // CompletableFuture.runAsync() which completes before we assert.
        // We use during().atMost() to assert 0 calls both immediately AND after the
        // grace period — ruling out any delayed invocations.
        await().during(ASYNC_GRACE_SECONDS, TimeUnit.SECONDS)
                .atMost(ASYNC_MAX_SECONDS, TimeUnit.SECONDS)
                .untilAsserted(() -> {
                    // CORE ASSERTION 1: AI MUST NOT be called for unknown tenants.
                    // If chat() is called here, it means WhatsAppRoutingService fell back
                    // to demo company despite demoMode=false — critical production bug.
                    verify(vindaAIService, never()).chat(any(), any(), any());

                    // CORE ASSERTION 2: No outbound WhatsApp message sent.
                    // An unknown sender must receive no response — sending one would
                    // reveal that the VINDA system received their message (privacy leak).
                    verify(whatsAppMessageService, never()).sendTextMessage(any(), any());
                });
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // PROD-2: Invalid HMAC + production mode → 403, still 0 AI calls (defense depth)
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("PROD-2: Invalid HMAC in production mode → 403 + 0 AI calls (HMAC gate before routing)")
    void invalidHmac_productionMode_returns403_zeroAiCalls() throws Exception {
        String payload = buildTextPayload("prod-msg-hmac-" + System.nanoTime(), SENDER_PHONE,
                UNKNOWN_WABA_ID, "Intento de bypass");
        // Wrong signature — simulates forged webhook from non-Meta source
        String badSignature = "sha256=0000000000000000000000000000000000000000000000000000000000000000";

        mockMvc.perform(post(WEBHOOK_URL)
                        .header("X-Hub-Signature-256", badSignature)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isForbidden());

        // HMAC rejection is synchronous — no async work spawned. Assert directly.
        // (Not using Awaitility: blocking for full grace period on a fast test wastes CI time)
        verify(vindaAIService, never()).chat(any(), any(), any());
        verify(whatsAppMessageService, never()).sendTextMessage(any(), any());
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // PROD-3: Unknown non-blank WABA ID via second distinct payload → 200 + 0 AI calls
    //         Documents that multiple different unknown WABA IDs all get discarded.
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("PROD-3: Second unknown WABA ID (different value) + demoMode=false → 200 + 0 AI calls")
    void secondUnknownWabaId_productionMode_returns200_zeroAiCalls() throws Exception {
        // A different unknown WABA ID from PROD-1 — confirms the discard is not specific to one value.
        // WhatsAppRoutingService.resolve(): non-blank WABA ID → DB lookup → empty Optional
        // → demoMode=false → return null → controller discards message.
        String anotherUnknownWabaId = "prod-test-unknown-waba-888";
        String msgId = "prod-msg-second-unknown-" + System.nanoTime();
        String payload = buildTextPayload(msgId, "5491122334455", anotherUnknownWabaId,
                "Mensaje a otro tenant inexistente");
        String signature = "sha256=" + computeHmacSha256(APP_SECRET, payload);

        mockMvc.perform(post(WEBHOOK_URL)
                        .header("X-Hub-Signature-256", signature)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(content().string("EVENT_RECEIVED"));

        await().during(ASYNC_GRACE_SECONDS, TimeUnit.SECONDS)
                .atMost(ASYNC_MAX_SECONDS, TimeUnit.SECONDS)
                .untilAsserted(() -> {
                    verify(vindaAIService, never()).chat(any(), any(), any());
                    verify(whatsAppMessageService, never()).sendTextMessage(any(), any());
                });
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // Helpers
    // ─────────────────────────────────────────────────────────────────────────────

    /**
     * Builds a Meta-format text message webhook payload.
     *
     * @param messageId     unique Meta message ID
     * @param from          sender phone in E.164 format
     * @param phoneNumberId WABA phone number ID from metadata (routing key)
     * @param text          message body text
     */
    private String buildTextPayload(String messageId, String from, String phoneNumberId, String text) {
        return """
                {
                  "object": "whatsapp_business_account",
                  "entry": [{
                    "id": "PROD-TEST-WABA-ACCOUNT-ID",
                    "changes": [{
                      "value": {
                        "messaging_product": "whatsapp",
                        "metadata": {
                          "display_phone_number": "15550088888",
                          "phone_number_id": "%s"
                        },
                        "contacts": [{
                          "profile": { "name": "Prod Test User" },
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
     * Computes HMAC-SHA256 identical to WhatsAppWebhookController.isSignatureValid().
     * Both use HmacSHA256 over UTF-8 payload bytes; HexFormat.of().formatHex() encoding.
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
