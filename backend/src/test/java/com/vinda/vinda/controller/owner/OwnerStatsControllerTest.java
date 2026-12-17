package com.vinda.vinda.controller.owner;

import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.stats.StatsSummaryDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.StatsPeriod;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.service.CompanyStatsService;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Unit tests for {@link OwnerStatsController}.
 *
 * Wave B5b#2 (2026-04-25): owner-facing analytics endpoints. Critical multi-tenant
 * boundary — must reject queries for companies the user does not own (R-04).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("OwnerStatsController — analytics + tenant isolation")
class OwnerStatsControllerTest {

    private MockMvc mockMvc;

    @Mock private CompanyStatsService statsService;
    @Mock private UserCompanyContextService userCompanyContextService;
    @Mock private UserAccountService userAccountService;
    @Mock private SecurityUtils securityUtils;

    @InjectMocks private OwnerStatsController controller;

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
        // Refactor 2026-04-27: AccountRole global; OWNER es UserRoleAssignment intra-empresa.
        ownerA.setRole(com.vinda.vinda.model.enums.AccountRole.USER);

        companyA = Company.builder().id(10L).owner(ownerA).build();
    }

    private void givenOwnerOfCompanyA() {
        // Use lenient stubs because the SUPERVISOR list is queried via Stream.concat — Mockito's
        // strict stubbing would flag it as unused on tests that fail before reaching the second call.
        org.mockito.Mockito.lenient().when(securityUtils.getCurrentUserId()).thenReturn(1L);
        org.mockito.Mockito.lenient().when(userAccountService.findById(1L)).thenReturn(ownerA);
        org.mockito.Mockito.lenient().when(userCompanyContextService.getCompaniesByRole(ownerA, UserRole.OWNER))
                .thenReturn(List.of(companyA));
        org.mockito.Mockito.lenient().when(userCompanyContextService.getCompaniesByRole(ownerA, UserRole.SUPERVISOR))
                .thenReturn(Collections.emptyList());
    }

    @Test
    @DisplayName("GET /summary — owner pide stats de su empresa → 200 + DTO")
    void getSummary_ownerAccess_returns200() throws Exception {
        givenOwnerOfCompanyA();
        StatsSummaryDTO dto = StatsSummaryDTO.builder()
                .completedCount(42L)
                .totalScheduled(50L)
                .build();
        when(statsService.getSummary(eq(10L), any(StatsPeriod.class), any())).thenReturn(dto);

        mockMvc.perform(get("/api/owner/companies/10/stats/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completedCount").value(42))
                .andExpect(jsonPath("$.totalScheduled").value(50));
    }

    @Test
    @DisplayName("GET /summary — owner pide stats de empresa AJENA → 403 (R-04 cross-tenant)")
    void getSummary_crossTenant_returns403() throws Exception {
        givenOwnerOfCompanyA();
        // Asking for companyId=99 — owner only has access to companyId=10.

        mockMvc.perform(get("/api/owner/companies/99/stats/summary"))
                .andExpect(status().isForbidden());

        // Critical: stats service MUST NOT be called when access fails — prevents data leak.
        verify(statsService, never()).getSummary(any(), any(), any());
    }

    @Test
    @DisplayName("GET /summary — usuario no autenticado (userId null) → 422 IllegalState (business rule)")
    void getSummary_noUserId_returns422() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(null);

        // GlobalExceptionHandler maps IllegalStateException → 422 UNPROCESSABLE_ENTITY.
        // Anti-regression: makes future refactors of error mapping visible.
        mockMvc.perform(get("/api/owner/companies/10/stats/summary"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("GET /has-future-slots — owner válido → 200 + boolean true")
    void hasFutureSlots_returns200WithBoolean() throws Exception {
        givenOwnerOfCompanyA();
        when(statsService.hasFutureSlots(10L)).thenReturn(true);

        mockMvc.perform(get("/api/owner/companies/10/stats/has-future-slots"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").value(true));
    }

    @Test
    @DisplayName("GET /pending-approvals-count — owner válido → 200 + count numérico")
    void getPendingApprovalsCount_returns200() throws Exception {
        givenOwnerOfCompanyA();
        when(statsService.countPendingApprovals(10L)).thenReturn(7L);

        mockMvc.perform(get("/api/owner/companies/10/stats/pending-approvals-count"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").value(7));
    }
}
