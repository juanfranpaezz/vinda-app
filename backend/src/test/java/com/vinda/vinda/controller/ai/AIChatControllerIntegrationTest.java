package com.vinda.vinda.controller.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.model.dto.ai.AIChatRequestDTO;
import com.vinda.vinda.model.dto.ai.AIChatResponseDTO;
import com.vinda.vinda.service.VindaAIService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Integration tests for POST /api/ai/chat — full Spring context, real Security filter chain.
 *
 * Why @SpringBootTest (not @WebMvcTest)?
 *   SecurityConfig and the security filter chain (SessionCookieGateFilter) are only loaded
 *   in a full context. @WebMvcTest bypasses these, producing false-green tests.
 *
 * Security filter chain for POST /api/ai/chat (post Nivel A cleanup 2026-05-08):
 *   1. SessionCookieGateFilter — requires VSESSID cookie (or valid JWT).
 *      Tests supply the cookie directly (.cookie(new Cookie("VSESSID", "test-session-id"))).
 *      SessionCookieGateFilter only checks presence + non-blank, not value validity.
 *   2. WidgetHmacFilter REMOVED — Cleanup zombie widget Nivel A, CEO directive 2026-05-06+2026-05-08.
 *      Tests no longer compute or pass X-VINDA-Widget-Signature header.
 *
 * VindaAIService is @MockBean to avoid real Anthropic HTTP calls.
 *
 * Test coverage:
 *   IT-AI-1: Happy path — valid VSESSID cookie + valid request → 200 with response body
 *   IT-AI-2: Service error path — VindaAIService throws RuntimeException → 500
 *   IT-AI-3: Rate-limit path — VindaAIService returns per-session rate-limit message → 200
 *
 * @since 2026-04-23 (QA-11 AI integration tests)
 * @updated 2026-05-08 (Cleanup zombie widget Nivel A — removed HMAC @TestPropertySource, WIDGET_SECRET,
 *          computeWidgetSignature helper, and X-VINDA-Widget-Signature headers from all tests)
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
// @TestPropertySource for vinda.widget.hmac.secret removed — no WidgetHmacFilter bean in context anymore.
// Cleanup zombie widget Nivel A, CEO directive 2026-05-06+2026-05-08 (Q2=NO permanent).
@DisplayName("AIChatController — Integration Tests")
class AIChatControllerIntegrationTest {

    private static final String CHAT_URL = "/api/ai/chat";
    private static final Long COMPANY_ID = 1L;
    private static final String SESSION_ID = "550e8400-e29b-41d4-a716-446655440000";

    // SessionCookieGateFilter checks presence + non-blank only — any UUID-like value works in tests
    private static final String TEST_VSESSID = "test-vsessid-ai-integration-00001";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    // VindaAIService calls Anthropic externally — always @MockBean in integration tests
    @MockBean
    private VindaAIService vindaAIService;

    // ─────────────────────────────────────────────────────────────────────────────
    // IT-AI-1: Happy path
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("IT-AI-1: Valid VSESSID cookie + valid request → 200 with response body")
    void validChatRequest_returns200WithResponseBody() throws Exception {
        AIChatResponseDTO stubbedResponse = AIChatResponseDTO.builder()
                .response("Hola! Puedo ayudarte a reservar un turno.")
                .sessionId(SESSION_ID)
                .toolsUsed(List.of())
                .build();

        when(vindaAIService.chat(eq(COMPANY_ID), eq(SESSION_ID), eq("Hola quiero un turno")))
                .thenReturn(stubbedResponse);

        AIChatRequestDTO request = AIChatRequestDTO.builder()
                .companyId(COMPANY_ID)
                .sessionId(SESSION_ID)
                .message("Hola quiero un turno")
                .build();
        String requestBody = objectMapper.writeValueAsString(request);

        // SessionCookieGateFilter: VSESSID must be present and non-blank (value not validated beyond that).
        // No X-VINDA-Widget-Signature needed — WidgetHmacFilter removed (Nivel A cleanup 2026-05-08).
        mockMvc.perform(post(CHAT_URL)
                        .cookie(new Cookie("VSESSID", TEST_VSESSID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.response").value("Hola! Puedo ayudarte a reservar un turno."))
                .andExpect(jsonPath("$.sessionId").value(SESSION_ID))
                .andExpect(jsonPath("$.toolsUsed").isArray());

        // Verify the service received the correct tenant context — multi-tenant isolation (R-04)
        verify(vindaAIService, times(1)).chat(eq(COMPANY_ID), eq(SESSION_ID), eq("Hola quiero un turno"));
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // IT-AI-2: Service error path — RuntimeException from VindaAIService
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("IT-AI-2: VindaAIService throws RuntimeException → 500 Internal Server Error")
    void serviceThrowsException_returns500() throws Exception {
        // Simulate an unrecoverable error from the AI service layer (e.g., unexpected NPE or DB
        // failure inside buildSystemPrompt). The @CircuitBreaker fallback handles Anthropic API
        // errors via chatFallback(); this test covers unchecked exceptions that bypass that path.
        when(vindaAIService.chat(any(), any(), any()))
                .thenThrow(new RuntimeException("Unexpected AI service failure"));

        AIChatRequestDTO request = AIChatRequestDTO.builder()
                .companyId(COMPANY_ID)
                .sessionId(SESSION_ID)
                .message("Quiero reservar un turno")
                .build();
        String requestBody = objectMapper.writeValueAsString(request);

        mockMvc.perform(post(CHAT_URL)
                        .cookie(new Cookie("VSESSID", TEST_VSESSID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isInternalServerError());

        verify(vindaAIService, times(1)).chat(any(), any(), any());
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // IT-AI-3: Rate-limit path — VindaAIService returns per-session rate-limit message
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("IT-AI-3: VindaAIService returns rate-limit message → 200 with limit body")
    void rateLimitedSession_returns200WithRateLimitMessage() throws Exception {
        // VindaAIService enforces per-session rate limits internally (MAX_CALLS_PER_SESSION_PER_HOUR=20).
        // When exceeded, it returns a 200 with a user-facing Spanish message — it does NOT throw.
        // The controller must pass this 200 through unchanged (rate-limit logic lives in the service).
        AIChatResponseDTO rateLimitResponse = AIChatResponseDTO.builder()
                .response("Has alcanzado el límite de mensajes por hora. Por favor intentá de nuevo más tarde.")
                .sessionId(SESSION_ID)
                .toolsUsed(List.of())
                .build();

        when(vindaAIService.chat(any(), any(), any())).thenReturn(rateLimitResponse);

        AIChatRequestDTO request = AIChatRequestDTO.builder()
                .companyId(COMPANY_ID)
                .sessionId(SESSION_ID)
                .message("Nuevo mensaje tras limite")
                .build();
        String requestBody = objectMapper.writeValueAsString(request);

        mockMvc.perform(post(CHAT_URL)
                        .cookie(new Cookie("VSESSID", TEST_VSESSID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isOk())
                // Rate-limit message must reach the client unchanged
                .andExpect(jsonPath("$.response")
                        .value("Has alcanzado el límite de mensajes por hora. Por favor intentá de nuevo más tarde."))
                .andExpect(jsonPath("$.toolsUsed").isArray());

        verify(vindaAIService, times(1)).chat(any(), any(), any());
    }
}
