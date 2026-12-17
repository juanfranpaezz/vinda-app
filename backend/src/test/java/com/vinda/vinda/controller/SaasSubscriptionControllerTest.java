package com.vinda.vinda.controller;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.service.MpPreapprovalService;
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

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for SaasSubscriptionController — verifies IDOR fix BV3-001/002.
 *
 * Core invariant under test: companyId is NEVER taken from the HTTP request
 * (body or query param). Both card-session and card-callback must resolve it
 * exclusively from the authenticated JWT user via SecurityUtils + UserCompanyContextService.
 *
 * Tests mirror the pattern in OwnerBillingControllerTest#givenAuthenticatedOwnerWithCompany.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("SaasSubscriptionController — IDOR fix BV3-001/002: companyId resolved from JWT")
class SaasSubscriptionControllerTest {

    private MockMvc mockMvc;

    @Mock private MpPreapprovalService mpPreapprovalService;
    @Mock private UserAccountService userAccountService;
    @Mock private UserCompanyContextService userCompanyContextService;
    @Mock private CompanyRepository companyRepository;
    @Mock private SecurityUtils securityUtils;

    @InjectMocks private SaasSubscriptionController controller;

    private UserAccount ownerAccount;
    private Company company;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        ownerAccount = new UserAccount();
        ownerAccount.setId(1L);
        ownerAccount.setRole(com.vinda.vinda.model.enums.AccountRole.USER); // refactor 2026-04-27: USER global; OWNER intra-empresa via assignment

        company = Company.builder()
                .id(10L)
                .owner(ownerAccount)
                .build();
    }

    /**
     * Wires the JWT-resolution chain for the given company.
     * This is the ONLY source of companyId that the controller must consult —
     * never the HTTP request body or query params.
     */
    private void givenAuthenticatedOwnerWithCompany(Company c) {
        when(securityUtils.getCurrentUserId()).thenReturn(ownerAccount.getId());
        when(userAccountService.findById(ownerAccount.getId())).thenReturn(ownerAccount);
        when(userCompanyContextService.getCompaniesByRole(ownerAccount, UserRole.OWNER))
                .thenReturn(List.of(c));
    }

    // ==================== card-session (BV3-001) ====================

    @Test
    @DisplayName("POST /card-session — companyId resolved from JWT, mpPreapprovalService called with JWT company")
    void createCardSession_usesJwtCompanyId_notRequestBody() throws Exception {
        // BV3-001: verify the service is invoked with the companyId from JWT (10L),
        // NOT with any value an attacker might inject in the request body.
        givenAuthenticatedOwnerWithCompany(company);
        when(mpPreapprovalService.createCardTokenSession(10L)).thenReturn("https://mp.example.com/card");

        mockMvc.perform(post("/api/saas/subscription/card-session"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cardSessionUrl").value("https://mp.example.com/card"));

        // Critical assertion: service must be called with companyId from JWT (10L only).
        verify(mpPreapprovalService, times(1)).createCardTokenSession(eq(10L));
        // SecurityUtils must be consulted — proves the JWT resolution chain ran.
        verify(securityUtils, times(1)).getCurrentUserId();
    }

    @Test
    @DisplayName("POST /card-session — no authenticated user → 404 (EntityNotFoundException)")
    void createCardSession_noAuthenticatedUser_returns404() throws Exception {
        // Defends against a broken JWT filter that passes a null userId.
        when(securityUtils.getCurrentUserId()).thenReturn(null);

        mockMvc.perform(post("/api/saas/subscription/card-session"))
                .andExpect(status().isNotFound());

        verify(mpPreapprovalService, never()).createCardTokenSession(any());
    }

    @Test
    @DisplayName("POST /card-session — owner has no company → 404 (EntityNotFoundException)")
    void createCardSession_ownerHasNoCompany_returns404() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(ownerAccount.getId());
        when(userAccountService.findById(ownerAccount.getId())).thenReturn(ownerAccount);
        when(userCompanyContextService.getCompaniesByRole(ownerAccount, UserRole.OWNER))
                .thenReturn(Collections.emptyList());

        mockMvc.perform(post("/api/saas/subscription/card-session"))
                .andExpect(status().isNotFound());

        verify(mpPreapprovalService, never()).createCardTokenSession(any());
    }

    // ==================== card-callback (BV3-002) ====================

    @Test
    @DisplayName("POST /card-callback — companyId resolved from JWT, mpPreapprovalService called with JWT company")
    void saveCardToken_usesJwtCompanyId_notQueryParam() throws Exception {
        // BV3-002: verify the service is invoked with companyId from JWT (10L),
        // NOT with any companyId value an attacker might inject as a query param.
        givenAuthenticatedOwnerWithCompany(company);
        doNothing().when(mpPreapprovalService).saveTokenFromMpCallback(eq(10L), eq("tok_test_123"));

        mockMvc.perform(post("/api/saas/subscription/card-callback")
                        .param("mpToken", "tok_test_123"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Tarjeta guardada correctamente."));

        // Critical assertion: service must be called with companyId from JWT (10L) + the mpToken.
        verify(mpPreapprovalService, times(1)).saveTokenFromMpCallback(eq(10L), eq("tok_test_123"));
        // SecurityUtils must be consulted — proves the JWT resolution chain ran.
        verify(securityUtils, times(1)).getCurrentUserId();
    }

    @Test
    @DisplayName("POST /card-callback — no authenticated user → 404")
    void saveCardToken_noAuthenticatedUser_returns404() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(null);

        mockMvc.perform(post("/api/saas/subscription/card-callback")
                        .param("mpToken", "tok_test_123"))
                .andExpect(status().isNotFound());

        verify(mpPreapprovalService, never()).saveTokenFromMpCallback(any(), any());
    }
}
