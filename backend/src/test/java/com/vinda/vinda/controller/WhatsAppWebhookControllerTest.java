package com.vinda.vinda.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.model.dto.ai.AIChatResponseDTO;
import com.vinda.vinda.service.VindaAIService;
import com.vinda.vinda.service.WhatsAppMessageService;
import com.vinda.vinda.service.WhatsAppRoutingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.Executor;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for WhatsAppWebhookController — Opción B hackathon fixes.
 *
 * Covers:
 * CAMBIO 1: Non-text message handling — audio/image/etc. must receive a friendly text reply
 * CAMBIO 2: Message deduplication — same messageId processed only once (Meta retry safety)
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("WhatsAppWebhookController — Opción B: non-text reply + dedup")
class WhatsAppWebhookControllerTest {

    @Mock
    private VindaAIService vindaAIService;

    @Mock
    private WhatsAppMessageService whatsAppMessageService;

    @Mock
    private WhatsAppRoutingService whatsAppRoutingService;

    private WhatsAppWebhookController controller;
    private ObjectMapper objectMapper;

    private static final Long COMPANY_ID = 42L;
    private static final String SENDER_PHONE = "5491112345678";
    private static final String PHONE_NUMBER_ID = "123456789";

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        // WAB P1-1: constructor now requires a bounded Executor (waWebhookExecutor).
        // Use a synchronous (direct) executor so processWebhookPayload() runs on the calling thread —
        // no async indirection needed in unit tests, and assertions work without Awaitility.
        Executor syncExecutor = Runnable::run;
        controller = new WhatsAppWebhookController(
                vindaAIService, whatsAppMessageService, whatsAppRoutingService, objectMapper, syncExecutor);
        // Configure verify token and app secret so the controller can work
        ReflectionTestUtils.setField(controller, "verifyToken", "test-verify-token");
        ReflectionTestUtils.setField(controller, "appSecret", ""); // blank so HMAC check is bypassed in tests
    }

    /**
     * Helper: invoke processIncomingMessage via reflection (private method).
     */
    private void invokeProcessIncomingMessage(String messageJson) throws Exception {
        com.fasterxml.jackson.databind.JsonNode messageNode = objectMapper.readTree(messageJson);
        Method method = WhatsAppWebhookController.class
                .getDeclaredMethod("processIncomingMessage",
                        com.fasterxml.jackson.databind.JsonNode.class, String.class);
        method.setAccessible(true);
        method.invoke(controller, messageNode, PHONE_NUMBER_ID);
    }

    // ──────────────────────────────────────────────────────────────────────────
    // CAMBIO 1: Non-text message types must receive a friendly text reply
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("CAMBIO 1: Non-text message handling")
    class NonTextMessageTests {

        @Test
        @DisplayName("text message passes through to AI service (happy path unaffected)")
        void textMessage_passesToAI() throws Exception {
            // Given: routing resolves to company
            WhatsAppRoutingService.RoutingResult routing =
                    new WhatsAppRoutingService.RoutingResult(COMPANY_ID, "wa:" + SENDER_PHONE);
            when(whatsAppRoutingService.resolve(eq(SENDER_PHONE), any())).thenReturn(routing);
            when(vindaAIService.chat(eq(COMPANY_ID), eq("wa:" + SENDER_PHONE), eq("Hola"))).thenReturn(
                    AIChatResponseDTO.builder()
                            .response("Hola! ¿En qué te puedo ayudar?")
                            .sessionId("wa:" + SENDER_PHONE)
                            .toolsUsed(List.of())
                            .build()
            );

            String messageJson = """
                    {
                      "id": "msg-001",
                      "from": "%s",
                      "type": "text",
                      "text": { "body": "Hola" }
                    }
                    """.formatted(SENDER_PHONE);

            invokeProcessIncomingMessage(messageJson);

            // AI service must be called exactly once
            verify(vindaAIService, times(1)).chat(eq(COMPANY_ID), eq("wa:" + SENDER_PHONE), eq("Hola"));
            // The reply is sent via sendTextMessage
            verify(whatsAppMessageService, times(1)).sendTextMessage(eq(SENDER_PHONE), contains("Hola"));
        }

        @Test
        @DisplayName("audio message does NOT call AI — sends text-only notice to sender")
        void audioMessage_sendsFriendlyReply_noAICall() throws Exception {
            String messageJson = """
                    {
                      "id": "msg-audio-001",
                      "from": "%s",
                      "type": "audio",
                      "audio": { "id": "audio-abc123" }
                    }
                    """.formatted(SENDER_PHONE);

            invokeProcessIncomingMessage(messageJson);

            // AI must NOT be called for audio messages
            verify(vindaAIService, never()).chat(any(), any(), any());

            // A friendly text reply MUST be sent to the sender
            ArgumentCaptor<String> replyCaptor = ArgumentCaptor.forClass(String.class);
            verify(whatsAppMessageService, times(1)).sendTextMessage(eq(SENDER_PHONE), replyCaptor.capture());
            String reply = replyCaptor.getValue();
            assertNotNull(reply, "Reply must not be null for audio messages");
            assertFalse(reply.isBlank(), "Reply must not be blank for audio messages");
            // Should guide user to send text
            assertTrue(reply.toLowerCase().contains("texto") || reply.toLowerCase().contains("escribir"),
                    "Reply should ask user to write text. Got: " + reply);
        }

        @Test
        @DisplayName("image message does NOT call AI — sends text-only notice to sender")
        void imageMessage_sendsFriendlyReply_noAICall() throws Exception {
            String messageJson = """
                    {
                      "id": "msg-image-001",
                      "from": "%s",
                      "type": "image",
                      "image": { "id": "img-abc123", "caption": "" }
                    }
                    """.formatted(SENDER_PHONE);

            invokeProcessIncomingMessage(messageJson);

            // AI must NOT be called for image messages
            verify(vindaAIService, never()).chat(any(), any(), any());

            // A friendly text reply MUST be sent
            verify(whatsAppMessageService, times(1)).sendTextMessage(eq(SENDER_PHONE), argThat(
                    reply -> reply != null && !reply.isBlank()
            ));
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // CAMBIO 2: Message deduplication — same messageId must be processed once only
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("CAMBIO 2: Message deduplication")
    class DeduplicationTests {

        @Test
        @DisplayName("first message with new ID is processed normally")
        void firstMessage_isProcessed() throws Exception {
            // Given: routing resolves to company
            WhatsAppRoutingService.RoutingResult routing =
                    new WhatsAppRoutingService.RoutingResult(COMPANY_ID, "wa:" + SENDER_PHONE);
            when(whatsAppRoutingService.resolve(eq(SENDER_PHONE), any())).thenReturn(routing);
            when(vindaAIService.chat(any(), any(), any())).thenReturn(
                    AIChatResponseDTO.builder()
                            .response("Respuesta del AI")
                            .sessionId("wa:" + SENDER_PHONE)
                            .toolsUsed(List.of())
                            .build()
            );

            String messageJson = """
                    {
                      "id": "unique-msg-id-789",
                      "from": "%s",
                      "type": "text",
                      "text": { "body": "Quiero un turno" }
                    }
                    """.formatted(SENDER_PHONE);

            invokeProcessIncomingMessage(messageJson);

            // First call → AI is invoked
            verify(vindaAIService, times(1)).chat(any(), any(), any());
        }

        @Test
        @DisplayName("duplicate messageId (Meta retry) is ignored — AI called exactly once")
        void duplicateMessageId_isIgnored() throws Exception {
            // Given: routing resolves to company
            WhatsAppRoutingService.RoutingResult routing =
                    new WhatsAppRoutingService.RoutingResult(COMPANY_ID, "wa:" + SENDER_PHONE);
            when(whatsAppRoutingService.resolve(eq(SENDER_PHONE), any())).thenReturn(routing);
            when(vindaAIService.chat(any(), any(), any())).thenReturn(
                    AIChatResponseDTO.builder()
                            .response("Respuesta del AI")
                            .sessionId("wa:" + SENDER_PHONE)
                            .toolsUsed(List.of())
                            .build()
            );

            String messageJson = """
                    {
                      "id": "retry-msg-id-42",
                      "from": "%s",
                      "type": "text",
                      "text": { "body": "Quiero un turno" }
                    }
                    """.formatted(SENDER_PHONE);

            // Simulate Meta sending the same webhook twice (retry scenario)
            invokeProcessIncomingMessage(messageJson);
            invokeProcessIncomingMessage(messageJson); // same messageId = retry

            // AI must be called ONLY ONCE despite two invocations of processIncomingMessage
            verify(vindaAIService, times(1)).chat(any(), any(), any());
            // And the reply is sent only once
            verify(whatsAppMessageService, times(1)).sendTextMessage(eq(SENDER_PHONE), any());
        }
    }
}
