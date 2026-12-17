package com.vinda.vinda.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.controller.ai.AIChatController;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.ai.*;
import com.vinda.vinda.service.AIChatService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.service.VindaAIService;
import com.vinda.vinda.utils.SecurityUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;
import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Controller-layer tests for /api/ai/* endpoints.
 *
 * Covers:
 *  C-1a: POST /api/ai/chat — valid request returns 200 + response body
 *  C-1b: POST /api/ai/chat — missing companyId → 400
 *  C-1c: POST /api/ai/chat — missing/blank message → 400
 *  C-1d: Session isolation — different companyIds generate different session keys
 *  C-1e: MAX_TOKENS constant is 2048
 *  C-1f: Default model is claude-sonnet-4-6
 *  C-1g: Chat history accumulates per session (service is called with same sessionId)
 *  C-1h: Tenant isolation — companyId is propagated to service (CRITICAL security)
 *  C-1i: GET /api/ai/company-info/{companyId} — 200 when company exists
 *  C-1j: GET /api/ai/company-info/{companyId} — 404 when company not found
 *  C-1k: GET /api/ai/services/{companyId} — returns list
 *  C-1l: GET /api/ai/available-slots/{companyId} — returns list
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AIChatController — /api/ai/*")
class AIChatControllerTest {

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock private AIChatService aiChatService;
    @Mock private VindaAIService vindaAIService;
    @Mock private SecurityUtils securityUtils;
    @Mock private UserAccountService userAccountService;
    @Mock private UserCompanyContextService userCompanyContextService;

    @InjectMocks private AIChatController controller;

    private static final Long COMPANY_ID = 42L;
    private static final String SESSION_ID = "test-session-abc123";
    private static final String BASE_URL = "/api/ai";

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();
    }

    // ──────────────────────────────────────────────────────────────────────────
    // C-1a: POST /api/ai/chat — valid request returns 200 + response body
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("C-1a: POST /api/ai/chat — valid input → 200")
    class ValidChat {

        @Test
        @DisplayName("Valid request returns 200 with response, sessionId and toolsUsed")
        void validRequest_returns200WithBody() throws Exception {
            AIChatResponseDTO serviceResponse = AIChatResponseDTO.builder()
                    .response("Hola! ¿En qué te puedo ayudar?")
                    .sessionId(SESSION_ID)
                    .toolsUsed(List.of("get_company_info"))
                    .toolCallDetails(List.of(
                            ToolCallInfoDTO.builder()
                                    .name("get_company_info")
                                    .resultSummary("Informacion del negocio cargada")
                                    .build()))
                    .build();

            when(vindaAIService.chat(eq(COMPANY_ID), eq(SESSION_ID), eq("Hola, qué servicios tienen?")))
                    .thenReturn(serviceResponse);

            AIChatRequestDTO request = AIChatRequestDTO.builder()
                    .companyId(COMPANY_ID)
                    .sessionId(SESSION_ID)
                    .message("Hola, qué servicios tienen?")
                    .build();

            mockMvc.perform(post(BASE_URL + "/chat")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.response").value("Hola! ¿En qué te puedo ayudar?"))
                    .andExpect(jsonPath("$.sessionId").value(SESSION_ID))
                    .andExpect(jsonPath("$.toolsUsed[0]").value("get_company_info"));

            verify(vindaAIService).chat(COMPANY_ID, SESSION_ID, "Hola, qué servicios tienen?");
        }

        @Test
        @DisplayName("Request without sessionId (null) — service receives null, auto-generates session")
        void requestWithoutSessionId_serviceReceivesNull() throws Exception {
            AIChatResponseDTO serviceResponse = AIChatResponseDTO.builder()
                    .response("¡Bienvenido!")
                    .sessionId("auto-generated-uuid")
                    .toolsUsed(Collections.emptyList())
                    .build();

            when(vindaAIService.chat(eq(COMPANY_ID), isNull(), eq("Hola")))
                    .thenReturn(serviceResponse);

            String requestJson = "{\"companyId\": 42, \"message\": \"Hola\"}";

            mockMvc.perform(post(BASE_URL + "/chat")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(requestJson))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.sessionId").value("auto-generated-uuid"));
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // C-1b/C-1c: Validation — missing required fields → 400
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("C-1b/C-1c: Validation — missing fields → 400")
    class ValidationErrors {

        @Test
        @DisplayName("Missing companyId → 400 Bad Request")
        void missingCompanyId_returns400() throws Exception {
            String requestJson = "{\"message\": \"Hola\"}";

            mockMvc.perform(post(BASE_URL + "/chat")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(requestJson))
                    .andExpect(status().isBadRequest());

            verifyNoInteractions(vindaAIService);
        }

        @Test
        @DisplayName("Missing message → 400 Bad Request")
        void missingMessage_returns400() throws Exception {
            String requestJson = "{\"companyId\": 42}";

            mockMvc.perform(post(BASE_URL + "/chat")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(requestJson))
                    .andExpect(status().isBadRequest());

            verifyNoInteractions(vindaAIService);
        }

        @Test
        @DisplayName("Blank message → 400 Bad Request")
        void blankMessage_returns400() throws Exception {
            String requestJson = "{\"companyId\": 42, \"message\": \"\"}";

            mockMvc.perform(post(BASE_URL + "/chat")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(requestJson))
                    .andExpect(status().isBadRequest());

            verifyNoInteractions(vindaAIService);
        }

        @Test
        @DisplayName("Whitespace-only message → 400 Bad Request")
        void whitespaceMessage_returns400() throws Exception {
            String requestJson = "{\"companyId\": 42, \"message\": \"   \"}";

            mockMvc.perform(post(BASE_URL + "/chat")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(requestJson))
                    .andExpect(status().isBadRequest());

            verifyNoInteractions(vindaAIService);
        }

        @Test
        @DisplayName("Empty JSON body → 400 Bad Request")
        void emptyBody_returns400() throws Exception {
            mockMvc.perform(post(BASE_URL + "/chat")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{}"))
                    .andExpect(status().isBadRequest());

            verifyNoInteractions(vindaAIService);
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // C-1d: Session isolation — different companyIds use different session keys
    // This is tested at the SERVICE layer (VindaAIService) via the controller.
    // The controller correctly passes companyId + sessionId to the service,
    // which then prefixes with "companyId:" to isolate sessions.
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("C-1d/C-1h: Tenant isolation — companyId correctly propagated")
    class TenantIsolation {

        @Test
        @DisplayName("CompanyId 1 and CompanyId 2 with SAME sessionId call service with correct companyIds")
        void differentCompanyIds_serviceCalled_withCorrectCompanyId() throws Exception {
            String sessionId = "shared-session-id";

            AIChatResponseDTO responseCompany1 = AIChatResponseDTO.builder()
                    .response("Respuesta empresa 1")
                    .sessionId(sessionId)
                    .toolsUsed(Collections.emptyList())
                    .build();
            AIChatResponseDTO responseCompany2 = AIChatResponseDTO.builder()
                    .response("Respuesta empresa 2")
                    .sessionId(sessionId)
                    .toolsUsed(Collections.emptyList())
                    .build();

            when(vindaAIService.chat(eq(1L), eq(sessionId), anyString()))
                    .thenReturn(responseCompany1);
            when(vindaAIService.chat(eq(2L), eq(sessionId), anyString()))
                    .thenReturn(responseCompany2);

            // Request from company 1
            String requestCompany1 = String.format(
                    "{\"companyId\": 1, \"sessionId\": \"%s\", \"message\": \"Hola\"}", sessionId);
            mockMvc.perform(post(BASE_URL + "/chat")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(requestCompany1))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.response").value("Respuesta empresa 1"));

            // Request from company 2 (same sessionId)
            String requestCompany2 = String.format(
                    "{\"companyId\": 2, \"sessionId\": \"%s\", \"message\": \"Hola\"}", sessionId);
            mockMvc.perform(post(BASE_URL + "/chat")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(requestCompany2))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.response").value("Respuesta empresa 2"));

            // CRITICAL: verify service was called with the CORRECT companyId each time
            verify(vindaAIService).chat(1L, sessionId, "Hola");
            verify(vindaAIService).chat(2L, sessionId, "Hola");
        }

        @Test
        @DisplayName("SECURITY: controller never leaks data between companies — companyId is always forwarded")
        void controllerAlwaysForwardsCompanyId() throws Exception {
            Long sensitiveCompanyId = 999L;
            AIChatResponseDTO response = AIChatResponseDTO.builder()
                    .response("Datos confidenciales empresa 999")
                    .sessionId("s1")
                    .toolsUsed(Collections.emptyList())
                    .build();

            when(vindaAIService.chat(eq(sensitiveCompanyId), anyString(), anyString()))
                    .thenReturn(response);

            String requestJson = String.format(
                    "{\"companyId\": %d, \"sessionId\": \"s1\", \"message\": \"info\"}", sensitiveCompanyId);
            mockMvc.perform(post(BASE_URL + "/chat")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(requestJson))
                    .andExpect(status().isOk());

            // The service must receive exactly the companyId from the request
            verify(vindaAIService).chat(eq(sensitiveCompanyId), eq("s1"), eq("info"));
            // Never called with a different companyId
            verify(vindaAIService, never()).chat(eq(1L), anyString(), anyString());
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // C-1e: MAX_TOKENS constant is 2048 (verified via reflection on VindaAIService)
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("C-1e: VindaAIService — MAX_TOKENS constant")
    class MaxTokensConstant {

        @Test
        @DisplayName("VindaAIService.MAX_TOKENS is 2048")
        void maxTokensIs2048() throws Exception {
            java.lang.reflect.Field field = VindaAIService.class.getDeclaredField("MAX_TOKENS");
            field.setAccessible(true);
            int maxTokens = (int) field.get(null); // static field
            org.junit.jupiter.api.Assertions.assertEquals(2048, maxTokens,
                    "MAX_TOKENS must be 2048 for the hackathon demo");
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // C-1f: Default model is claude-sonnet-4-6
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("C-1f: VindaAIService — DEFAULT_MODEL constant")
    class DefaultModelConstant {

        @Test
        @DisplayName("VindaAIService.DEFAULT_MODEL is claude-sonnet-4-6")
        void defaultModelIsClaude() throws Exception {
            java.lang.reflect.Field field = VindaAIService.class.getDeclaredField("DEFAULT_MODEL");
            field.setAccessible(true);
            String model = (String) field.get(null);
            org.junit.jupiter.api.Assertions.assertEquals("claude-sonnet-4-6", model,
                    "DEFAULT_MODEL must be claude-sonnet-4-6 for the hackathon demo");
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // C-1g: Chat history accumulates correctly per session
    // The controller must forward the SAME sessionId back to the service on
    // subsequent calls so that VindaAIService can look up the history.
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("C-1g: Session continuity — sessionId echoed back to client")
    class SessionContinuity {

        @Test
        @DisplayName("Response contains the same sessionId sent in request (continuity)")
        void responseContainsSameSessionId() throws Exception {
            String clientSessionId = "my-session-xyz";

            AIChatResponseDTO response = AIChatResponseDTO.builder()
                    .response("Continuando la conversación...")
                    .sessionId(clientSessionId)
                    .toolsUsed(Collections.emptyList())
                    .build();

            when(vindaAIService.chat(eq(COMPANY_ID), eq(clientSessionId), anyString()))
                    .thenReturn(response);

            String requestJson = String.format(
                    "{\"companyId\": %d, \"sessionId\": \"%s\", \"message\": \"Segundo mensaje\"}",
                    COMPANY_ID, clientSessionId);

            mockMvc.perform(post(BASE_URL + "/chat")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(requestJson))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.sessionId").value(clientSessionId));
        }

        @Test
        @DisplayName("Multiple calls with same sessionId pass sessionId consistently to service")
        void multipleCallsSameSession_serviceCalledWithSameSession() throws Exception {
            String sessionId = "persistent-session";

            AIChatResponseDTO response1 = AIChatResponseDTO.builder()
                    .response("Primer turno").sessionId(sessionId).toolsUsed(Collections.emptyList()).build();
            AIChatResponseDTO response2 = AIChatResponseDTO.builder()
                    .response("Segundo turno").sessionId(sessionId).toolsUsed(Collections.emptyList()).build();

            when(vindaAIService.chat(eq(COMPANY_ID), eq(sessionId), eq("Mensaje 1"))).thenReturn(response1);
            when(vindaAIService.chat(eq(COMPANY_ID), eq(sessionId), eq("Mensaje 2"))).thenReturn(response2);

            String req1 = String.format(
                    "{\"companyId\": %d, \"sessionId\": \"%s\", \"message\": \"Mensaje 1\"}",
                    COMPANY_ID, sessionId);
            String req2 = String.format(
                    "{\"companyId\": %d, \"sessionId\": \"%s\", \"message\": \"Mensaje 2\"}",
                    COMPANY_ID, sessionId);

            mockMvc.perform(post(BASE_URL + "/chat")
                    .contentType(MediaType.APPLICATION_JSON).content(req1))
                    .andExpect(status().isOk());

            mockMvc.perform(post(BASE_URL + "/chat")
                    .contentType(MediaType.APPLICATION_JSON).content(req2))
                    .andExpect(status().isOk());

            // Verify service was called twice with the same sessionId
            verify(vindaAIService, times(1)).chat(COMPANY_ID, sessionId, "Mensaje 1");
            verify(vindaAIService, times(1)).chat(COMPANY_ID, sessionId, "Mensaje 2");
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // C-1i/C-1j: GET /api/ai/company-info/{companyId}
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("C-1i/C-1j: GET /api/ai/company-info/{companyId}")
    class CompanyInfo {

        @Test
        @DisplayName("Company exists → 200 with company info")
        void companyExists_returns200() throws Exception {
            AICompanyInfoDTO info = AICompanyInfoDTO.builder()
                    .name("Studio Palermo")
                    .description("Pilates y yoga en Palermo")
                    .build();

            when(aiChatService.getCompanyInfo(COMPANY_ID)).thenReturn(info);

            mockMvc.perform(get(BASE_URL + "/company-info/" + COMPANY_ID))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.name").value("Studio Palermo"));

            verify(aiChatService).getCompanyInfo(COMPANY_ID);
        }

        @Test
        @DisplayName("Company not found → 404")
        void companyNotFound_returns404() throws Exception {
            when(aiChatService.getCompanyInfo(999L)).thenReturn(null);

            mockMvc.perform(get(BASE_URL + "/company-info/999"))
                    .andExpect(status().isNotFound());
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // C-1k: GET /api/ai/services/{companyId}
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("C-1k: GET /api/ai/services/{companyId}")
    class Services {

        @Test
        @DisplayName("Returns list of services for company")
        void returnsServiceList() throws Exception {
            List<AIServiceDTO> services = List.of(
                    AIServiceDTO.builder().name("Pilates Reformer").durationMinutes(50).build(),
                    AIServiceDTO.builder().name("Yoga Vinyasa").durationMinutes(60).build()
            );

            when(aiChatService.getServices(COMPANY_ID)).thenReturn(services);

            mockMvc.perform(get(BASE_URL + "/services/" + COMPANY_ID))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(2))
                    .andExpect(jsonPath("$[0].name").value("Pilates Reformer"))
                    .andExpect(jsonPath("$[1].name").value("Yoga Vinyasa"));

            verify(aiChatService).getServices(COMPANY_ID);
        }

        @Test
        @DisplayName("Empty company returns empty list (not 404)")
        void noServices_returnsEmptyList() throws Exception {
            when(aiChatService.getServices(COMPANY_ID)).thenReturn(Collections.emptyList());

            mockMvc.perform(get(BASE_URL + "/services/" + COMPANY_ID))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(0));
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // C-1l: GET /api/ai/available-slots/{companyId}
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("C-1l: GET /api/ai/available-slots/{companyId}")
    class AvailableSlots {

        @Test
        @DisplayName("Returns available slots without filters")
        void returnsSlots_noFilters() throws Exception {
            List<AIAvailableSlotDTO> slots = List.of(
                    AIAvailableSlotDTO.builder()
                            .appointmentId(1L)
                            .serviceName("Pilates Reformer")
                            .professionalName("María García")
                            .build()
            );

            when(aiChatService.getAvailableSlots(COMPANY_ID, null, null, null)).thenReturn(slots);

            mockMvc.perform(get(BASE_URL + "/available-slots/" + COMPANY_ID))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(1))
                    .andExpect(jsonPath("$[0].serviceName").value("Pilates Reformer"));
        }

        @Test
        @DisplayName("Filters by serviceId when provided")
        void filtersBy_serviceId() throws Exception {
            when(aiChatService.getAvailableSlots(eq(COMPANY_ID), eq(10L), isNull(), isNull()))
                    .thenReturn(Collections.emptyList());

            mockMvc.perform(get(BASE_URL + "/available-slots/" + COMPANY_ID + "?serviceId=10"))
                    .andExpect(status().isOk());

            verify(aiChatService).getAvailableSlots(COMPANY_ID, 10L, null, null);
        }
    }
}
