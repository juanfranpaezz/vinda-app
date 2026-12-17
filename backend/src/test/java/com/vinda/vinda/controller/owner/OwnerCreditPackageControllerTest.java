package com.vinda.vinda.controller.owner;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.mapper.CreditMapper;
import com.vinda.vinda.model.dto.credit.CreateCreditPackageRequestDTO;
import com.vinda.vinda.model.dto.credit.CreditPackageResponseDTO;
import com.vinda.vinda.model.dto.credit.CreditPackageServiceItemDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.CreditPackage;
import com.vinda.vinda.service.CreditPackageManagementService;
import com.vinda.vinda.service.CreditService;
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

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link OwnerCreditPackageController}.
 *
 * Wave B5b#2 (2026-04-25): credit packages are owner CRUD with cross-tenant guard
 * via validatePackageBelongsToCompany. Critical: a package from company B accessed by
 * owner A must throw — tested via the validate path.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("OwnerCreditPackageController — CRUD + tenant validation")
class OwnerCreditPackageControllerTest {

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock private CreditPackageManagementService creditPackageManagementService;
    @Mock private CreditService creditService;
    @Mock private CreditMapper creditMapper;
    @Mock private SecurityUtils securityUtils;

    @InjectMocks private OwnerCreditPackageController controller;

    private Company companyA;
    private Company companyB;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        companyA = Company.builder().id(10L).name("A").build();
        companyB = Company.builder().id(20L).name("B").build();
    }

    private Authentication ownerAuth() {
        return new UsernamePasswordAuthenticationToken("owner@test.com", "n/a");
    }

    @Test
    @DisplayName("GET / — owner lista packages activos de su empresa → 200 + array")
    void getPackages_returns200() throws Exception {
        when(securityUtils.getCurrentOwnerCompany()).thenReturn(companyA);
        CreditPackage pkg = CreditPackage.builder().id(1L).company(companyA).name("Pack 10").build();
        when(creditPackageManagementService.getActivePackages(10L)).thenReturn(List.of(pkg));
        when(creditMapper.toDTO(pkg)).thenReturn(CreditPackageResponseDTO.builder()
                .id(1L).companyId(10L).name("Pack 10").build());

        mockMvc.perform(get("/api/owner/credit-packages").principal(ownerAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].name").value("Pack 10"));
    }

    @Test
    @DisplayName("GET /{id} — package pertenece a OTRA empresa → 422 IllegalState (tenant guard)")
    void getPackage_crossTenant_returns422() throws Exception {
        when(securityUtils.getCurrentOwnerCompany()).thenReturn(companyA);
        // Package belongs to companyB (id=20), but owner only has access to companyA (id=10).
        CreditPackage foreignPkg = CreditPackage.builder().id(99L).company(companyB).build();
        when(creditPackageManagementService.getById(99L)).thenReturn(foreignPkg);

        // The controller throws IllegalStateException → GlobalExceptionHandler maps to 422.
        // Acceptable: prevents data leak. A future refactor could promote this to 403/404.
        mockMvc.perform(get("/api/owner/credit-packages/99").principal(ownerAuth()))
                .andExpect(status().isUnprocessableEntity());

        // Critical: mapper MUST NOT be called — never serialize foreign-tenant data.
        verify(creditMapper, never()).toDTO(any(CreditPackage.class));
    }

    @Test
    @DisplayName("POST / — owner crea package con servicio cubierto → 201 + DTO")
    void createPackage_returns201() throws Exception {
        when(securityUtils.getCurrentOwnerCompany()).thenReturn(companyA);
        CreditPackage created = CreditPackage.builder().id(99L).company(companyA).name("Nuevo").build();
        when(creditPackageManagementService.createPackage(eq(companyA), any(CreateCreditPackageRequestDTO.class)))
                .thenReturn(created);
        when(creditMapper.toDTO(created)).thenReturn(CreditPackageResponseDTO.builder()
                .id(99L).companyId(10L).name("Nuevo").build());

        CreateCreditPackageRequestDTO req = new CreateCreditPackageRequestDTO(
                "Nuevo", "Desc", 10, BigDecimal.valueOf(50000), "ARS", 90,
                List.of(CreditPackageServiceItemDTO.builder().serviceId(1L).creditCost(1).build()));

        mockMvc.perform(post("/api/owner/credit-packages")
                        .principal(ownerAuth())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(99));
    }

    @Test
    @DisplayName("DELETE /{id} — owner desactiva package propio → 204 + service.deactivate llamado")
    void deactivatePackage_returns204() throws Exception {
        when(securityUtils.getCurrentOwnerCompany()).thenReturn(companyA);
        CreditPackage pkg = CreditPackage.builder().id(7L).company(companyA).build();
        when(creditPackageManagementService.getById(7L)).thenReturn(pkg);

        mockMvc.perform(delete("/api/owner/credit-packages/7").principal(ownerAuth()))
                .andExpect(status().isNoContent());

        verify(creditPackageManagementService, times(1)).deactivatePackage(7L);
    }

    @Test
    @DisplayName("POST / — body inválido (sin name, sin services) → 400 Bad Request")
    void createPackage_invalidBody_returns400() throws Exception {
        // Validation runs before resolveCompany — securityUtils not stubbed intentionally.
        mockMvc.perform(post("/api/owner/credit-packages")
                        .principal(ownerAuth())
                        .contentType("application/json")
                        .content("{\"totalCredits\":5}"))
                .andExpect(status().isBadRequest());

        verify(creditPackageManagementService, never()).createPackage(any(), any());
    }
}
