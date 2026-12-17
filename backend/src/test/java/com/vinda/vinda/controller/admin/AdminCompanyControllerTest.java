package com.vinda.vinda.controller.admin;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.exception.StepUpRequiredException;
import com.vinda.vinda.model.dto.admin.AdminChangePlanRequestDTO;
import com.vinda.vinda.model.dto.admin.AdminCompanyDetailDTO;
import com.vinda.vinda.model.dto.admin.AdminCompanyListItemDTO;
import com.vinda.vinda.model.dto.admin.AdminSuspendCompanyRequestDTO;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.service.ActionTokenService;
import com.vinda.vinda.service.AdminService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.utils.SecurityUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link AdminCompanyController}.
 *
 * Wave B5b#2 (2026-04-25): admin destructive operations (suspend/reactivate). The
 * step-up token (ActionToken) flow MUST gate suspendCompany — without a valid token,
 * the operation must throw StepUpRequiredException → 403. ADMIN-07.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AdminCompanyController — list + suspend (step-up gate)")
class AdminCompanyControllerTest {

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock private AdminService adminService;
    @Mock private SecurityUtils securityUtils;
    @Mock private UserAccountService userAccountService;
    @Mock private ActionTokenService actionTokenService;

    @InjectMocks private AdminCompanyController controller;

    private UserAccount admin;

    @BeforeEach
    void setUp() {
        // Pageable resolver MUST be wired manually in standaloneSetup — otherwise @PageableDefault
        // injection fails and Spring returns 422 (UNPROCESSABLE_ENTITY) on every list endpoint.
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(
                        new org.springframework.data.web.PageableHandlerMethodArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        admin = new UserAccount();
        admin.setId(1L);
        admin.setRole(com.vinda.vinda.model.enums.AccountRole.ADMIN);
    }

    @Test
    @DisplayName("GET / — admin lista empresas paginadas → 200 + Page DTO")
    void getCompanies_returns200() throws Exception {
        AdminCompanyListItemDTO item = AdminCompanyListItemDTO.builder()
                .id(1L).name("Test Co").build();
        Page<AdminCompanyListItemDTO> page = new PageImpl<>(List.of(item), org.springframework.data.domain.PageRequest.of(0, 20), 1);
        when(adminService.getCompanies(any(), any(), any(), any())).thenReturn(page);

        mockMvc.perform(get("/api/admin/companies"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(1))
                .andExpect(jsonPath("$.content[0].name").value("Test Co"));
    }

    @Test
    @DisplayName("PUT /{id}/suspend — sin headers X-Action-Token → 403 STEP_UP_REQUIRED")
    void suspendCompany_noToken_returns403() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(userAccountService.findById(1L)).thenReturn(admin);
        // requireValidToken throws StepUpRequiredException when token absent — controller must NOT proceed.
        doThrow(new StepUpRequiredException("SUSPEND_COMPANY"))
                .when(actionTokenService)
                .requireValidToken(eq(admin), eq(null), eq(null), eq("SUSPEND_COMPANY"));

        AdminSuspendCompanyRequestDTO req = new AdminSuspendCompanyRequestDTO();
        req.setReason("test");

        mockMvc.perform(put("/api/admin/companies/5/suspend")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden());

        // Critical: suspendCompany must NOT execute when step-up gate fails.
        verify(adminService, never()).suspendCompany(anyLong(), any(), any(), anyString());
    }

    @Test
    @DisplayName("PUT /{id}/suspend — con token válido en headers → 200 + DTO")
    void suspendCompany_withValidToken_returns200() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(userAccountService.findById(1L)).thenReturn(admin);
        // Valid token: requireValidToken returns void (no exception) → controller proceeds.
        AdminCompanyDetailDTO dto = new AdminCompanyDetailDTO();
        dto.setId(5L);
        when(adminService.suspendCompany(eq(5L), any(), eq(admin), anyString())).thenReturn(dto);

        AdminSuspendCompanyRequestDTO req = new AdminSuspendCompanyRequestDTO();
        req.setReason("Owner pidió suspensión");

        mockMvc.perform(put("/api/admin/companies/5/suspend")
                        .header("X-Action-Token-Id", "100")
                        .header("X-Action-Token", "raw-token-value")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(5));

        // Verify token validation was invoked with the parsed headers (proves wiring works).
        verify(actionTokenService, times(1))
                .requireValidToken(eq(admin), eq(100L), eq("raw-token-value"), eq("SUSPEND_COMPANY"));
    }

    @Test
    @DisplayName("PUT /{id}/plan — admin cambia plan → 200 + DTO")
    void changePlan_returns200() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(userAccountService.findById(1L)).thenReturn(admin);
        AdminCompanyDetailDTO dto = new AdminCompanyDetailDTO();
        dto.setId(5L);
        when(adminService.changePlan(eq(5L), any(AdminChangePlanRequestDTO.class), eq(admin), anyString()))
                .thenReturn(dto);

        AdminChangePlanRequestDTO req = new AdminChangePlanRequestDTO();
        req.setPlan(com.vinda.vinda.model.enums.SubscriptionPlan.ASISTENTE);

        mockMvc.perform(put("/api/admin/companies/5/plan")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk());
    }
}
