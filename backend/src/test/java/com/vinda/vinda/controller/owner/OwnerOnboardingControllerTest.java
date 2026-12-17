package com.vinda.vinda.controller.owner;

import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.onboarding.OnboardingStatusDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.service.OnboardingService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.utils.SecurityUtils;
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
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link OwnerOnboardingController}.
 *
 * Wave B5b#2 (2026-04-25): onboarding status — read-only flags. Multi-tenant guard:
 * the SAME pattern as OwnerStatsController/OwnerClientsController. Verifying the
 * cross-tenant 403 here protects the new-business signup flow.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("OwnerOnboardingController — read status + tenant guard")
class OwnerOnboardingControllerTest {

    private MockMvc mockMvc;

    @Mock private OnboardingService onboardingService;
    @Mock private UserCompanyContextService userCompanyContextService;
    @Mock private UserAccountService userAccountService;
    @Mock private SecurityUtils securityUtils;

    @InjectMocks private OwnerOnboardingController controller;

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
    @DisplayName("GET / — owner pide onboarding status de su empresa → 200 + DTO")
    void getOnboardingStatus_returns200() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(userAccountService.findById(1L)).thenReturn(ownerA);
        when(userCompanyContextService.getCompaniesByRole(ownerA, UserRole.OWNER))
                .thenReturn(List.of(companyA));
        OnboardingStatusDTO dto = OnboardingStatusDTO.builder()
                .companyCreated(true).branchCreated(true).serviceCreated(false)
                .professionalAdded(false).scheduleConfigured(false).firstSlotCreated(false)
                .build();
        when(onboardingService.getStatus(companyA)).thenReturn(dto);

        mockMvc.perform(get("/api/owner/companies/10/onboarding-status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.companyCreated").value(true))
                .andExpect(jsonPath("$.branchCreated").value(true))
                .andExpect(jsonPath("$.serviceCreated").value(false));
    }

    @Test
    @DisplayName("GET / — companyId AJENO (no es owner) → 403 Forbidden, sin llamar al service")
    void getOnboardingStatus_crossTenant_returns403() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(userAccountService.findById(1L)).thenReturn(ownerA);
        // Owner has access to companyA — controller short-circuits OUT of supervisor check
        // because the OWNER list is non-empty. No supervisor stub needed.
        when(userCompanyContextService.getCompaniesByRole(ownerA, UserRole.OWNER))
                .thenReturn(List.of(companyA));

        mockMvc.perform(get("/api/owner/companies/99/onboarding-status"))
                .andExpect(status().isForbidden());

        // Critical: must not query onboarding state for unauthorized companies.
        verify(onboardingService, never()).getStatus(any());
    }
}
