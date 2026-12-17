package com.vinda.vinda.controller.owner;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.dynamicslots.DynamicSlotsConfigDTO;
import com.vinda.vinda.model.dto.dynamicslots.EnableDynamicSlotsRequestDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.service.DynamicSlotsService;
import com.vinda.vinda.utils.SecurityUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link OwnerDynamicSlotsController}.
 *
 * Wave B5b#3 (2026-04-25): critical gate is `confirmed=true` required to enable
 * dynamic slots — prevents accidental activation (which would cause slot regeneration
 * for all future appointments of that professional).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("OwnerDynamicSlotsController — config + confirmation gate")
class OwnerDynamicSlotsControllerTest {

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock private DynamicSlotsService dynamicSlotsService;
    @Mock private SecurityUtils securityUtils;

    @InjectMocks private OwnerDynamicSlotsController controller;

    private Company company;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        company = Company.builder().id(10L).name("Test Co").build();
    }

    private Authentication ownerAuth() {
        return new UsernamePasswordAuthenticationToken("owner@test.com", "n/a");
    }

    @Test
    @DisplayName("GET /{professionalId} — returns dynamic slots config → 200")
    void getConfig_returns200() throws Exception {
        when(securityUtils.getCurrentOwnerCompany()).thenReturn(company);
        DynamicSlotsConfigDTO dto = DynamicSlotsConfigDTO.builder()
                .assignmentId(5L)
                .professionalId(3L)
                .isDynamicSlots(false)
                .bufferMinutesBetweenAppointments(0)
                .build();
        when(dynamicSlotsService.getConfig(3L, 10L)).thenReturn(dto);

        mockMvc.perform(get("/api/owner/dynamic-slots/3").principal(ownerAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.professionalId").value(3))
                .andExpect(jsonPath("$.isDynamicSlots").value(false));
    }

    @Test
    @DisplayName("POST /{professionalId}/enable — confirmed=true → 200 + service.enable called")
    void enable_confirmedTrue_returns200() throws Exception {
        when(securityUtils.getCurrentOwnerCompany()).thenReturn(company);
        DynamicSlotsConfigDTO dto = DynamicSlotsConfigDTO.builder()
                .professionalId(3L)
                .isDynamicSlots(true)
                .bufferMinutesBetweenAppointments(10)
                .build();
        when(dynamicSlotsService.enable(3L, 10L, 10)).thenReturn(dto);

        EnableDynamicSlotsRequestDTO req = new EnableDynamicSlotsRequestDTO(10, true);

        mockMvc.perform(post("/api/owner/dynamic-slots/3/enable")
                        .principal(ownerAuth())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isDynamicSlots").value(true));

        verify(dynamicSlotsService, times(1)).enable(3L, 10L, 10);
    }

    @Test
    @DisplayName("POST /{professionalId}/enable — confirmed=false → IllegalArgumentException → 4xx (confirmation gate)")
    void enable_confirmedFalse_rejected() throws Exception {
        // confirmed=false MUST be rejected — slot regeneration must be explicit.
        when(securityUtils.getCurrentOwnerCompany()).thenReturn(company);

        EnableDynamicSlotsRequestDTO req = new EnableDynamicSlotsRequestDTO(10, false);

        mockMvc.perform(post("/api/owner/dynamic-slots/3/enable")
                        .principal(ownerAuth())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().is4xxClientError());

        // Service must never activate dynamic slots without confirmation.
        verify(dynamicSlotsService, never()).enable(anyLong(), anyLong(), any());
    }
}
