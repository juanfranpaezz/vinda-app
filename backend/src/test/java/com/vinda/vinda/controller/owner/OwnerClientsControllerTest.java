package com.vinda.vinda.controller.owner;

import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.ClientBlockRepository;
import com.vinda.vinda.repository.ClientCreditPackageRepository;
import com.vinda.vinda.repository.ClientMembershipRepository;
import com.vinda.vinda.repository.ClientStrikeRepository;
import com.vinda.vinda.service.ClientNoteService;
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
import org.springframework.data.domain.PageRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link OwnerClientsController}.
 *
 * Wave B5b#2 (2026-04-25): owner-facing CRM client list. Cross-tenant guard via
 * resolveAndValidate — calling with another company's id MUST throw AccessDenied
 * before any client data is queried (R-04).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("OwnerClientsController — clients list + tenant guard")
class OwnerClientsControllerTest {

    private MockMvc mockMvc;

    @Mock private AppointmentRepository appointmentRepository;
    @Mock private ClientMembershipRepository clientMembershipRepository;
    @Mock private ClientCreditPackageRepository clientCreditPackageRepository;
    @Mock private ClientStrikeRepository clientStrikeRepository;
    @Mock private ClientBlockRepository clientBlockRepository;
    @Mock private ClientNoteService clientNoteService;
    @Mock private UserCompanyContextService userCompanyContextService;
    @Mock private UserAccountService userAccountService;
    @Mock private SecurityUtils securityUtils;

    @InjectMocks private OwnerClientsController controller;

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
    @DisplayName("GET / — owner pide clients de su empresa → 200 + array vacío (sin appointments)")
    void getClients_returns200() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(userAccountService.findById(1L)).thenReturn(ownerA);
        when(userCompanyContextService.getCompaniesByRole(ownerA, UserRole.OWNER))
                .thenReturn(List.of(companyA));
        // Empty result — no clients in DB. Verifies the wiring + CAP guard logic.
        when(appointmentRepository.findClientSummariesByCompanyPaged(eq(10L), any(PageRequest.class)))
                .thenReturn(Collections.emptyList());

        mockMvc.perform(get("/api/owner/companies/10/clients"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("GET / — owner pide clients de OTRA empresa → 403 AccessDenied, sin query DB")
    void getClients_crossTenant_returns403() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(userAccountService.findById(1L)).thenReturn(ownerA);
        // Owner has companyA only. Asking for companyId=99 must throw — never query that data.
        when(userCompanyContextService.getCompaniesByRole(ownerA, UserRole.OWNER))
                .thenReturn(List.of(companyA));

        mockMvc.perform(get("/api/owner/companies/99/clients"))
                .andExpect(status().isForbidden());

        // Critical: NO query against another tenant's data. PII protection.
        verify(appointmentRepository, never()).findClientSummariesByCompanyPaged(any(), any());
    }

    @Test
    @DisplayName("GET / — usuario no autenticado (userId null) → 422 IllegalState")
    void getClients_noUserId_returns422() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(null);

        // GlobalExceptionHandler maps IllegalStateException ("Usuario no autenticado") → 422.
        mockMvc.perform(get("/api/owner/companies/10/clients"))
                .andExpect(status().isUnprocessableEntity());
    }
}
