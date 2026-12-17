package com.vinda.vinda.controller.publicapi;

import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.mapper.CreditMapper;
import com.vinda.vinda.model.dto.company.CompanyPublicDTO;
import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.service.BranchService;
import com.vinda.vinda.service.CompanyFAQPresetService;
import com.vinda.vinda.service.CompanyPublicService;
import com.vinda.vinda.service.CreditPackageManagementService;
import com.vinda.vinda.service.HolidayService;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link PublicCompanyController}.
 *
 * Wave B5b#2 (2026-04-25): public-facing company directory. Critical anti-DOS guard:
 * page size MUST be capped at 50 — without this an attacker could request ?size=10000
 * and exfiltrate the entire active company directory in one shot. (P-1 SEC)
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PublicCompanyController — directory + page-size cap")
class PublicCompanyControllerTest {

    private MockMvc mockMvc;

    @Mock private CompanyPublicService companyPublicService;
    @Mock private BranchService branchService;
    @Mock private CompanyRepository companyRepository;
    @Mock private HolidayService holidayService;
    @Mock private CreditPackageManagementService creditPackageManagementService;
    @Mock private CreditMapper creditMapper;
    @Mock private CompanyFAQPresetService companyFAQPresetService;

    @InjectMocks private PublicCompanyController controller;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();
    }

    @Test
    @DisplayName("GET / — sin filtros, default page=0 size=20 → 200 + Page DTO")
    void getAllPublicCompanies_returns200() throws Exception {
        CompanyPublicDTO dto = CompanyPublicDTO.builder().id(1L).name("Test Co").build();
        when(companyPublicService.getAllPublicCompanies(any(), any(), eq(0), eq(20)))
                .thenReturn(new PageImpl<>(List.of(dto), org.springframework.data.domain.PageRequest.of(0, 20), 1));

        mockMvc.perform(get("/api/public/companies"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].name").value("Test Co"));
    }

    @Test
    @DisplayName("GET /?size=10000 — anti-DOS: size capeado a 50 (P-1 SEC)")
    void getAllPublicCompanies_oversizedPage_cappedTo50() throws Exception {
        when(companyPublicService.getAllPublicCompanies(any(), any(), eq(0), eq(50)))
                .thenReturn(new PageImpl<>(List.of(), org.springframework.data.domain.PageRequest.of(0, 20), 0));

        mockMvc.perform(get("/api/public/companies").param("size", "10000"))
                .andExpect(status().isOk());

        // Service MUST be called with size=50, not 10000 — anti-directory-dump guard.
        verify(companyPublicService, times(1)).getAllPublicCompanies(any(), any(), eq(0), eq(50));
    }

    @Test
    @DisplayName("GET /?search=foo&location=bsas → 200 + filtros pasados al service")
    void getAllPublicCompanies_withFilters_passedThrough() throws Exception {
        when(companyPublicService.getAllPublicCompanies(eq("foo"), eq("bsas"), eq(0), eq(20)))
                .thenReturn(new PageImpl<>(List.of(), org.springframework.data.domain.PageRequest.of(0, 20), 0));

        mockMvc.perform(get("/api/public/companies").param("search", "foo").param("location", "bsas"))
                .andExpect(status().isOk());

        verify(companyPublicService, times(1)).getAllPublicCompanies("foo", "bsas", 0, 20);
    }

    @Test
    @DisplayName("GET /{id}/branches — incluye meetingUrl en cada BranchPublicDTO (bug fix 2026-05-29)")
    void getCompanyBranches_includesMeetingUrl() throws Exception {
        // Paridad con PublicBranchController: el endpoint cliente-entra-por-empresa también
        // debe exponer meetingUrl para que el flujo "buscar empresa → elegir sucursal" no
        // caiga al empty state "El profesional todavía no cargó el link" si el link existe.
        Company company = Company.builder().id(10L).name("Laura").isActive(true).build();
        Branch virtualBranch = Branch.builder()
                .id(100L)
                .name("Sesiones Online")
                .isVirtual(true)
                .meetingUrl("https://meet.google.com/abc-defg-hij")
                .isActive(true)
                .company(company)
                .build();
        when(companyRepository.findById(10L)).thenReturn(Optional.of(company));
        when(branchService.findActiveByCompany(company)).thenReturn(List.of(virtualBranch));

        mockMvc.perform(get("/api/public/companies/10/branches"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(100))
                .andExpect(jsonPath("$[0].meetingUrl").value("https://meet.google.com/abc-defg-hij"))
                .andExpect(jsonPath("$[0].isVirtual").value(true));
    }
}
