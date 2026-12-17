package com.vinda.vinda.controller.owner;

import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.service.OwnerReportExportService;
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
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;
import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link OwnerReportsController}.
 *
 * Wave B5b#3 (2026-04-25): export endpoint. Critical: cross-tenant guard verifies
 * the company ID belongs to the authenticated owner before generating any data.
 * Unsupported report types and formats return 400 before any export logic runs.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("OwnerReportsController — cross-tenant guard + CSV export + bad request handling")
class OwnerReportsControllerTest {

    private MockMvc mockMvc;

    @Mock private OwnerReportExportService ownerReportExportService;
    @Mock private UserCompanyContextService userCompanyContextService;
    @Mock private UserAccountService userAccountService;
    @Mock private SecurityUtils securityUtils;

    @InjectMocks private OwnerReportsController controller;

    private Company ownedCompany;
    private UserAccount owner;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        ownedCompany = Company.builder().id(10L).name("Studio A").build();
        owner = UserAccount.builder().id(1L).email("owner@test.com").build();
    }

    private Authentication ownerAuth() {
        return new UsernamePasswordAuthenticationToken("owner@test.com", "n/a");
    }

    private void stubOwnerAccess() {
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(userAccountService.findById(1L)).thenReturn(owner);
        when(userCompanyContextService.getCompaniesByRole(owner, UserRole.OWNER))
                .thenReturn(List.of(ownedCompany));
    }

    @Test
    @DisplayName("GET /export — valid appointments CSV request → 200 + CSV content type")
    void export_validRequest_returnsCSV() throws Exception {
        stubOwnerAccess();
        byte[] csv = "date,professional\n2026-05-01,Laura".getBytes();
        when(ownerReportExportService.buildAppointmentsCsv(eq(10L), any(), any(), isNull(), isNull()))
                .thenReturn(csv);

        mockMvc.perform(get("/api/owner/companies/10/reports/export")
                        .param("type", "appointments")
                        .param("format", "csv")
                        .param("startDate", "2026-05-01")
                        .param("endDate", "2026-05-31")
                        .principal(ownerAuth()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition",
                        org.hamcrest.Matchers.containsString("attachment")));

        verify(ownerReportExportService, times(1))
                .buildAppointmentsCsv(eq(10L), any(), any(), isNull(), isNull());
    }

    @Test
    @DisplayName("GET /export — unsupported type → 400 BAD REQUEST before export runs")
    void export_unsupportedType_returns400() throws Exception {
        stubOwnerAccess();

        mockMvc.perform(get("/api/owner/companies/10/reports/export")
                        .param("type", "invoices")  // not supported
                        .param("format", "csv")
                        .param("startDate", "2026-05-01")
                        .param("endDate", "2026-05-31")
                        .principal(ownerAuth()))
                .andExpect(status().isBadRequest());

        verify(ownerReportExportService, never()).buildAppointmentsCsv(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("GET /export — unsupported format → 400 BAD REQUEST")
    void export_unsupportedFormat_returns400() throws Exception {
        stubOwnerAccess();

        mockMvc.perform(get("/api/owner/companies/10/reports/export")
                        .param("type", "appointments")
                        .param("format", "xlsx")  // not supported
                        .param("startDate", "2026-05-01")
                        .param("endDate", "2026-05-31")
                        .principal(ownerAuth()))
                .andExpect(status().isBadRequest());

        verify(ownerReportExportService, never()).buildAppointmentsCsv(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("GET /export — company belongs to ANOTHER owner → AccessDeniedException → 403")
    void export_crossTenant_returns403() throws Exception {
        // Owner only has access to company 10; requesting company 99 → AccessDeniedException.
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(userAccountService.findById(1L)).thenReturn(owner);
        when(userCompanyContextService.getCompaniesByRole(owner, UserRole.OWNER))
                .thenReturn(List.of(ownedCompany)); // only company 10, not 99

        mockMvc.perform(get("/api/owner/companies/99/reports/export")
                        .param("type", "appointments")
                        .param("format", "csv")
                        .param("startDate", "2026-05-01")
                        .param("endDate", "2026-05-31")
                        .principal(ownerAuth()))
                .andExpect(status().isForbidden());

        // Export service MUST NOT be invoked for a different tenant's company.
        verify(ownerReportExportService, never()).buildAppointmentsCsv(any(), any(), any(), any(), any());
    }
}
