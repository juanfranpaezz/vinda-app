package com.vinda.vinda.controller.owner;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.loyalty.LoyaltyCardResponseDTO;
import com.vinda.vinda.model.dto.loyalty.LoyaltyProgramRequestDTO;
import com.vinda.vinda.model.dto.loyalty.LoyaltyProgramResponseDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.service.LoyaltyService;
import com.vinda.vinda.utils.SecurityUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Unit tests for {@link OwnerLoyaltyController}.
 *
 * Wave B5b#2 (2026-04-25): loyalty program ops are owner-controlled. Tenant resolution
 * delegated to SecurityUtils.getCurrentOwnerCompany — tested via stub. Card redemption
 * is the destructive op of interest (one-shot).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("OwnerLoyaltyController — program + cards")
class OwnerLoyaltyControllerTest {

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock private LoyaltyService loyaltyService;
    @Mock private SecurityUtils securityUtils;

    @InjectMocks private OwnerLoyaltyController controller;

    private Company companyA;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        companyA = Company.builder().id(10L).name("Test Co").build();
    }

    private Authentication ownerAuth() {
        return new UsernamePasswordAuthenticationToken("owner@test.com", "n/a");
    }

    @Test
    @DisplayName("GET /program — empresa con programa activo → 200 + DTO")
    void getProgram_existing_returns200() throws Exception {
        when(securityUtils.getCurrentOwnerCompany()).thenReturn(companyA);
        LoyaltyProgramResponseDTO dto = LoyaltyProgramResponseDTO.builder()
                .id(1L)
                .companyId(10L)
                .requiredStamps(10)
                .build();
        when(loyaltyService.getProgramByCompany(10L)).thenReturn(Optional.of(dto));

        mockMvc.perform(get("/api/owner/loyalty/program").principal(ownerAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.requiredStamps").value(10));
    }

    @Test
    @DisplayName("GET /program — empresa SIN programa → 204 No Content")
    void getProgram_notExisting_returns204() throws Exception {
        when(securityUtils.getCurrentOwnerCompany()).thenReturn(companyA);
        when(loyaltyService.getProgramByCompany(10L)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/owner/loyalty/program").principal(ownerAuth()))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("POST /program — owner crea programa con stampsRequired=10 → 200 + DTO")
    void upsertProgram_returns200() throws Exception {
        when(securityUtils.getCurrentOwnerCompany()).thenReturn(companyA);
        LoyaltyProgramResponseDTO dto = LoyaltyProgramResponseDTO.builder()
                .id(1L)
                .companyId(10L)
                .requiredStamps(10)
                .build();
        when(loyaltyService.upsertProgram(eq(companyA), any(LoyaltyProgramRequestDTO.class)))
                .thenReturn(dto);

        // Minimum valid request body — requiredStamps + rewardDescription + active are mandatory.
        LoyaltyProgramRequestDTO req = new LoyaltyProgramRequestDTO();
        req.setRequiredStamps(10);
        req.setRewardDescription("1 sesion gratis");
        req.setActive(true);

        mockMvc.perform(post("/api/owner/loyalty/program")
                        .principal(ownerAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requiredStamps").value(10));
    }

    @Test
    @DisplayName("GET /cards — owner lista tarjetas de su empresa → 200 + array")
    void getCards_returns200() throws Exception {
        when(securityUtils.getCurrentOwnerCompany()).thenReturn(companyA);
        LoyaltyCardResponseDTO card = LoyaltyCardResponseDTO.builder()
                .id(1L).clientName("Juan").currentStamps(5).build();
        when(loyaltyService.getCardsByCompany(10L)).thenReturn(List.of(card));

        mockMvc.perform(get("/api/owner/loyalty/cards").principal(ownerAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].clientName").value("Juan"));
    }

    @Test
    @DisplayName("POST /cards/{cardId}/redeem — owner canjea tarjeta completa → 200 + DTO")
    void redeemCard_returns200() throws Exception {
        when(securityUtils.getCurrentOwnerCompany()).thenReturn(companyA);
        LoyaltyCardResponseDTO redeemed = LoyaltyCardResponseDTO.builder()
                .id(99L).redeemed(true).build();
        when(loyaltyService.redeemCard(99L, 10L)).thenReturn(redeemed);

        mockMvc.perform(post("/api/owner/loyalty/cards/99/redeem").principal(ownerAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.redeemed").value(true));

        // Tenant guard: must pass the resolved companyId, NOT a path/query param the user can spoof.
        verify(loyaltyService, times(1)).redeemCard(99L, 10L);
    }
}
