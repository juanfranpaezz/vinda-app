package com.vinda.vinda.controller.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.model.dto.auth.UnifiedRegisterRequestDTO;
import com.vinda.vinda.model.dto.auth.UnifiedRegisterResponseDTO;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.monitoring.BusinessMetricsService;
import com.vinda.vinda.service.UnifiedRegisterService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link UnifiedRegisterController}.
 *
 * Wave B5b#3 (2026-04-25): covers the unified registration intent routing — the most
 * critical auth path since it determines OWNER vs CLIENT funnel and drives the
 * post-signup screen. Key contract: "already exists" → 409, other validation → 400.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("UnifiedRegisterController — intent routing + error mapping")
class UnifiedRegisterControllerTest {

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock private UnifiedRegisterService unifiedRegisterService;
    @Mock private BusinessMetricsService businessMetricsService;

    @InjectMocks private UnifiedRegisterController controller;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();
    }

    private UnifiedRegisterRequestDTO validOwnerRequest() {
        return UnifiedRegisterRequestDTO.builder()
                .name("Laura Pérez")
                .email("laura@test.com")
                .password("Secret1234")
                .intendedRole("OWNER") // refactor 2026-04-27: intendedRole es String
                .acceptedTosVersion(1)
                .acceptedPrivacyVersion(1)
                .build();
    }

    @Test
    @DisplayName("POST /register-unified — OWNER intent → 201 + nextStep=VERIFY_EMAIL")
    void registerOwner_returns201() throws Exception {
        UnifiedRegisterResponseDTO resp = UnifiedRegisterResponseDTO.builder()
                .userId(1L)
                .email("laura@test.com")
                .intendedRole("OWNER") // refactor 2026-04-27: intendedRole es String
                .nextStep("VERIFY_EMAIL")
                .build();
        when(unifiedRegisterService.register(any())).thenReturn(resp);

        mockMvc.perform(post("/api/auth/register-unified")
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(validOwnerRequest())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nextStep").value("VERIFY_EMAIL"))
                .andExpect(jsonPath("$.intendedRole").value("OWNER"));

        // BusinessMetricsService must record registration — feeds analytics conversion dashboard.
        verify(businessMetricsService, times(1)).recordUserRegistration("OWNER");
    }

    @Test
    @DisplayName("POST /register-unified — email ya registrado → 400 BAD_REQUEST + nextStep=ALREADY_EXISTS")
    void registerDuplicateEmail_returns400() throws Exception {
        // W1-M-04 (2026-05-08 anti-enumeration): email duplicado → HTTP 400 (igual que otras
        // validaciones) para que un atacante no pueda distinguir emails registrados por el código
        // de respuesta. El frontend diferencia vía nextStep="ALREADY_EXISTS" en el body.
        // PENTEST-OFF-02 (OPEN): nextStep="ALREADY_EXISTS" sigue siendo un vector de enumeración
        // a nivel body. Fix completo requiere silenciar el body y mandar mail "si tu cuenta existe
        // te enviamos instrucciones". Pendiente IMPL aparte — NO resolver en este test.
        when(unifiedRegisterService.register(any()))
                .thenThrow(new InvalidEntityException("User already exists with that email"));

        mockMvc.perform(post("/api/auth/register-unified")
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(validOwnerRequest())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.nextStep").value("ALREADY_EXISTS"));

        // Metric MUST NOT be recorded for failed registrations.
        verify(businessMetricsService, never()).recordUserRegistration(any());
    }

    @Test
    @DisplayName("POST /register-unified — validation error (bad email) → 400 BAD REQUEST")
    void registerInvalidEmail_returns400() throws Exception {
        // Other InvalidEntityException (not "already exists") → 400 BAD REQUEST.
        when(unifiedRegisterService.register(any()))
                .thenThrow(new InvalidEntityException("plan not allowed for CLIENT role"));

        mockMvc.perform(post("/api/auth/register-unified")
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(validOwnerRequest())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.nextStep").value("ERROR"));
    }

    @Test
    @DisplayName("POST /register-unified — missing required fields → 422/400 before service call")
    void registerMissingName_returns4xx() throws Exception {
        // Bean validation (@NotBlank on name) fires before reaching the service.
        String body = "{\"email\":\"x@x.com\",\"password\":\"Secret1234\"," +
                "\"intendedRole\":\"OWNER\",\"acceptedTosVersion\":1,\"acceptedPrivacyVersion\":1}";

        mockMvc.perform(post("/api/auth/register-unified")
                        .contentType("application/json")
                        .content(body))
                .andExpect(status().is4xxClientError());

        // Service must never be invoked when bean validation fails.
        verify(unifiedRegisterService, never()).register(any());
    }
}
