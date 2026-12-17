package com.vinda.vinda.controller.publicapi;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.onboarding.TierPreviewRequestDTO;
import com.vinda.vinda.model.dto.onboarding.TierPreviewResponseDTO;
import com.vinda.vinda.service.BusinessOnboardingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests para {@link BusinessOnboardingController} (post-refactor 2026-05-06).
 *
 * <p>Refactor 2026-05-06 (flujo único de registro): este controller fue partido en dos.
 * Sólo permanece aquí el endpoint público {@code POST /tier-preview}. El endpoint
 * {@code /wizard} se movió a {@link com.vinda.vinda.controller.owner.OwnerBusinessOnboardingController}
 * (test propio en {@code OwnerBusinessOnboardingControllerTest}).
 *
 * <p>Cubre: contrato HTTP del tier-preview público (200/400), serialización JSON.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("BusinessOnboardingController (public tier-preview) — HTTP contract")
class BusinessOnboardingControllerTest {

    private MockMvc mockMvc;
    private final ObjectMapper mapper = new ObjectMapper();

    @Mock private BusinessOnboardingService businessOnboardingService;
    @InjectMocks private BusinessOnboardingController controller;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();
    }

    // ── /tier-preview ─────────────────────────────────────────────────────────

    @Test
    @DisplayName("POST /tier-preview — request válido → 200 con tier + isEnterprise")
    void tierPreview_validRequest_returns200() throws Exception {
        TierPreviewResponseDTO response = TierPreviewResponseDTO.builder()
                .tier("ESENCIAL")
                .enterprise(false)
                .build();
        when(businessOnboardingService.previewTier(any())).thenReturn(response);

        TierPreviewRequestDTO req = TierPreviewRequestDTO.builder()
                .sucursales(1)
                .salasPorSucursal(List.of(1))
                .profesionales(1)
                .planeaCrecer(false)
                .build();

        mockMvc.perform(post("/api/public/business-onboarding/tier-preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tier").value("ESENCIAL"))
                // DTO uses @JsonProperty("isEnterprise") — serialized name is "isEnterprise" not "enterprise"
                .andExpect(jsonPath("$.isEnterprise").value(false));
    }

    @Test
    @DisplayName("POST /tier-preview — > 30 profes → OFICINA + isEnterprise=true")
    void tierPreview_enterprise_returns200WithFlag() throws Exception {
        TierPreviewResponseDTO response = TierPreviewResponseDTO.builder()
                .tier("OFICINA")
                .enterprise(true)
                .build();
        when(businessOnboardingService.previewTier(any())).thenReturn(response);

        TierPreviewRequestDTO req = TierPreviewRequestDTO.builder()
                .sucursales(1)
                .salasPorSucursal(List.of(1))
                .profesionales(31)
                .planeaCrecer(false)
                .build();

        mockMvc.perform(post("/api/public/business-onboarding/tier-preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tier").value("OFICINA"))
                .andExpect(jsonPath("$.isEnterprise").value(true));
    }

    @Test
    @DisplayName("POST /tier-preview — sucursales < 1 → 400 (bean validation)")
    void tierPreview_invalidSucursales_returns400() throws Exception {
        TierPreviewRequestDTO req = TierPreviewRequestDTO.builder()
                .sucursales(0)
                .profesionales(1)
                .build();

        mockMvc.perform(post("/api/public/business-onboarding/tier-preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest());
    }
}
