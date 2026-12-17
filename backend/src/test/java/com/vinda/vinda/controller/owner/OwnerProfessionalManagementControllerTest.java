package com.vinda.vinda.controller.owner;

import com.vinda.vinda.dto.ProfessionalListItemDTO;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import org.springframework.security.access.AccessDeniedException;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.multitenancy.TenantFilterManager;
import com.vinda.vinda.service.AccessControlService;
import com.vinda.vinda.service.CompanyService;
import com.vinda.vinda.service.ProfessionalCompanyAssignmentService;
import com.vinda.vinda.service.ProfessionalProfileService;
import com.vinda.vinda.service.ScheduleManagementService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.utils.SecurityUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.core.env.Environment;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;
import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link OwnerProfessionalManagementController}.
 *
 * Wave B5b#3 (2026-04-25): owner manages professionals assigned to their company.
 * Critical contract: all endpoints run validateAnyRoleInCompany BEFORE calling
 * service methods — a cross-tenant owner must be blocked before any data is fetched.
 * Deactivate endpoint additionally guards against deactivating the company owner (owner
 * cannot remove themselves via this API).
 */
@ExtendWith(MockitoExtension.class)
// LENIENT: setUp stubs some interactions (getCurrentUserEmail) not used in every test
// (e.g. canManageDirectly only calls getCurrentUserId, not getCurrentUserEmail).
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("OwnerProfessionalManagementController — professional management + tenant guard")
class OwnerProfessionalManagementControllerTest {

    private MockMvc mockMvc;

    @Mock private ScheduleManagementService scheduleManagementService;
    @Mock private ProfessionalProfileService professionalProfileService;
    @Mock private CompanyService companyService;
    @Mock private UserAccountService userAccountService;
    @Mock private ProfessionalCompanyAssignmentService assignmentService;
    @Mock private AccessControlService accessControlService;
    @Mock private SecurityUtils securityUtils;
    @Mock private TenantFilterManager tenantFilterManager;

    @InjectMocks private OwnerProfessionalManagementController controller;

    private Company company;
    private UserAccount ownerAccount;
    private ProfessionalProfile professional;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        company = Company.builder().id(10L).name("Studio").build();
        ownerAccount = UserAccount.builder().id(1L).email("owner@test.com").build();
        professional = ProfessionalProfile.builder()
                .id(3L)
                .userAccount(UserAccount.builder().id(5L).build())
                .build();

        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(securityUtils.getCurrentUserEmail()).thenReturn("owner@test.com");
        when(userAccountService.findById(1L)).thenReturn(ownerAccount);
        when(companyService.findById(10L)).thenReturn(company);
        // accessControlService.validateAnyRoleInCompany → does nothing (no throw) by default.
    }

    private Authentication ownerAuth() {
        return new UsernamePasswordAuthenticationToken("owner@test.com", "n/a");
    }

    @Test
    @DisplayName("GET / — owner lists professionals in their company → 200 + list")
    void getCompanyProfessionals_returns200() throws Exception {
        ProfessionalListItemDTO item = ProfessionalListItemDTO.builder()
                .id(3L).fullName("Ana Gómez").build();
        when(scheduleManagementService.getCompanyProfessionals(10L)).thenReturn(List.of(item));

        mockMvc.perform(get("/api/owner/professionals")
                        .param("companyId", "10")
                        .principal(ownerAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(3))
                .andExpect(jsonPath("$[0].fullName").value("Ana Gómez"));

        // Access control must run before service call (R-04 multi-tenant).
        verify(accessControlService, times(1))
                .validateAnyRoleInCompany(ownerAccount, company, UserRole.OWNER, UserRole.SUPERVISOR);
    }

    @Test
    @DisplayName("GET / — cross-tenant owner (different company) → 403 before data fetched")
    void getCompanyProfessionals_crossTenant_blocked() throws Exception {
        // AccessControlService throws UnauthorizedException → GlobalExceptionHandler → 403.
        // AccessDeniedException → GlobalExceptionHandler → 403 FORBIDDEN.
        doThrow(new AccessDeniedException("No tenés permiso para esta empresa"))
                .when(accessControlService).validateAnyRoleInCompany(any(), any(), any(), any());

        mockMvc.perform(get("/api/owner/professionals")
                        .param("companyId", "10")
                        .principal(ownerAuth()))
                .andExpect(status().isForbidden());

        // Service must NEVER be invoked if access check fails.
        verify(scheduleManagementService, never()).getCompanyProfessionals(anyLong());
        verify(tenantFilterManager, never()).enableFilter(anyLong());
    }

    @Test
    @DisplayName("GET /{professionalId}/can-manage-directly — returns boolean → 200")
    void canManageDirectly_returns200() throws Exception {
        when(professionalProfileService.findById(3L)).thenReturn(professional);
        when(scheduleManagementService.canManageScheduleDirectly(professional, company))
                .thenReturn(true);

        mockMvc.perform(get("/api/owner/professionals/3/can-manage-directly")
                        .param("companyId", "10")
                        .principal(ownerAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").value(true));
    }
}
