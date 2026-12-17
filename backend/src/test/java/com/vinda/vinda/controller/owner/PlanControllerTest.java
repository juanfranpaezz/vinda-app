package com.vinda.vinda.controller.owner;

import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.plan.PlanLimitsDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.service.AccessControlService;
import com.vinda.vinda.service.CompanyService;
import com.vinda.vinda.service.PlanLimitService;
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
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link PlanController}.
 *
 * Wave B5b#2 (2026-04-25): plan limits endpoint reads subscription quota usage.
 * Critical: must enforce that the calling owner is in fact owner of the requested
 * companyId — otherwise plan/usage data leaks across tenants (R-04).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PlanController — plan limits + tenant access")
class PlanControllerTest {

    private MockMvc mockMvc;

    @Mock private PlanLimitService planLimitService;
    @Mock private CompanyService companyService;
    @Mock private UserAccountService userAccountService;
    @Mock private AccessControlService accessControlService;
    @Mock private SecurityUtils securityUtils;

    @InjectMocks private PlanController controller;

    private UserAccount ownerA;
    private Company companyA;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        ownerA = new UserAccount();
        ownerA.setId(1L);
        ownerA.setRole(com.vinda.vinda.model.enums.AccountRole.USER); // refactor 2026-04-27: USER global; OWNER intra-empresa via assignment

        companyA = Company.builder().id(10L).owner(ownerA).build();
    }

    @Test
    @DisplayName("GET /{companyId}/plan — owner válido → 200 + DTO con plan + uso")
    void getPlanLimits_ownerAccess_returns200() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(userAccountService.findById(1L)).thenReturn(ownerA);
        when(companyService.findById(10L)).thenReturn(companyA);
        // accessControlService.validateAnyRoleInCompany returns void on success — no stub needed for default.

        PlanLimitsDTO dto = PlanLimitsDTO.builder()
                .plan(SubscriptionPlan.ESENCIAL)
                .currentProfessionals(2)
                .maxProfessionals(3)
                .build();
        when(planLimitService.getPlanLimits(companyA)).thenReturn(dto);

        mockMvc.perform(get("/api/owner/companies/10/plan"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plan").value("ESENCIAL"))
                .andExpect(jsonPath("$.currentProfessionals").value(2));
    }

    @Test
    @DisplayName("GET /{companyId}/plan — owner ajeno (no es owner de companyId) → 403 Forbidden")
    void getPlanLimits_crossTenant_returns403() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(userAccountService.findById(1L)).thenReturn(ownerA);
        when(companyService.findById(99L)).thenReturn(Company.builder().id(99L).build());
        // accessControlService throws AccessDenied when user is not OWNER of the requested company.
        doThrow(new AccessDeniedException("No es owner"))
                .when(accessControlService)
                .validateAnyRoleInCompany(any(UserAccount.class), any(Company.class), any(UserRole.class));

        mockMvc.perform(get("/api/owner/companies/99/plan"))
                .andExpect(status().isForbidden());

        // Critical: plan data must NOT be queried/returned when access fails.
        verify(planLimitService, never()).getPlanLimits(any());
    }
}
