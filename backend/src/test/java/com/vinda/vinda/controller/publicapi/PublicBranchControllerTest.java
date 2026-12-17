package com.vinda.vinda.controller.publicapi;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.Service;
import com.vinda.vinda.service.BranchService;
import com.vinda.vinda.service.ServiceService;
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

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link PublicBranchController}.
 *
 * Wave B5b#3 (2026-04-25): public endpoint — no auth required. Critical: inactive branches
 * must return 404 to prevent booking flow from accessing closed locations. Services endpoint
 * must filter via getActiveServices (company-scoped, not branch-scoped — branch just provides
 * the company reference).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PublicBranchController — booking flow public API")
class PublicBranchControllerTest {

    private MockMvc mockMvc;

    @Mock private BranchService branchService;
    @Mock private ServiceService serviceService;

    @InjectMocks private PublicBranchController controller;

    private Company company;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        company = Company.builder().id(10L).name("Studio X").build();
    }

    private Branch activeBranch() {
        return Branch.builder()
                .id(1L)
                .name("Sucursal Centro")
                .address("Av. Corrientes 123")
                .country("AR")
                .state("CABA")
                .city("Buenos Aires")
                .isVirtual(false)
                .timezone("America/Argentina/Buenos_Aires")
                .company(company)
                // isActive defaults to true via @Builder.Default
                .build();
    }

    @Test
    @DisplayName("GET /{branchId} — active branch → 200 + branch DTO")
    void getBranchById_activeBranch_returns200() throws Exception {
        when(branchService.findById(1L)).thenReturn(activeBranch());

        mockMvc.perform(get("/api/branches/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.name").value("Sucursal Centro"))
                .andExpect(jsonPath("$.company.id").value(10));
    }

    @Test
    @DisplayName("GET /{branchId} — inactive branch → 404 (prevents booking dead location)")
    void getBranchById_inactiveBranch_returns404() throws Exception {
        // Inactive branch must return 404 so clients don't attempt to book there.
        Branch inactive = Branch.builder()
                .id(2L).name("Cerrada").isActive(false).company(company).build();
        when(branchService.findById(2L)).thenReturn(inactive);

        mockMvc.perform(get("/api/branches/2"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("GET /{branchId} — branch not found → propagates 404")
    void getBranchById_notFound_propagates404() throws Exception {
        when(branchService.findById(99L))
                .thenThrow(new EntityNotFoundException("Branch", 99L));

        mockMvc.perform(get("/api/branches/99"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("GET /{branchId} — virtual branch returns meetingUrl in DTO (BUG FIX 2026-05-29)")
    void getBranchById_virtualBranch_exposesMeetingUrl() throws Exception {
        // Regression test: el cartel "El profesional todavía no cargó el link" aparecía
        // aun con meetingUrl configurado porque el DTO omitía el campo. Verifica que el
        // endpoint público (consumido por BookingConfirmation.VirtualSessionCard) exponga
        // tanto isVirtual como meetingUrl cuando la sucursal es virtual.
        Branch virtual = Branch.builder()
                .id(4L)
                .name("Sala Juan")
                .isVirtual(true)
                .meetingUrl("https://meet.google.com/abc-defg-hij")
                .timezone("America/Argentina/Buenos_Aires")
                .company(company)
                .build();
        when(branchService.findById(4L)).thenReturn(virtual);

        mockMvc.perform(get("/api/branches/4"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isVirtual").value(true))
                .andExpect(jsonPath("$.meetingUrl").value("https://meet.google.com/abc-defg-hij"));
    }

    @Test
    @DisplayName("GET /{branchId}/services — active branch with services → 200 + services list")
    void getBranchServices_returns200() throws Exception {
        when(branchService.findById(1L)).thenReturn(activeBranch());
        // Service ya no tiene price/currency flat; usa ServicePrice 1:N (Q8=B 2026-05-10).
        // El test sólo valida que el endpoint devuelva id+name — no es necesario setear precios.
        Service svc = Service.builder().id(5L).name("Corte").durationMinutes(30).build();
        when(serviceService.getActiveServices(company)).thenReturn(List.of(svc));

        mockMvc.perform(get("/api/branches/1/services"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(5))
                .andExpect(jsonPath("$[0].name").value("Corte"));
    }

    @Test
    @DisplayName("GET /{branchId}/services — inactive branch → 404")
    void getBranchServices_inactiveBranch_returns404() throws Exception {
        Branch inactive = Branch.builder()
                .id(3L).name("Inactiva").isActive(false).company(company).build();
        when(branchService.findById(3L)).thenReturn(inactive);

        mockMvc.perform(get("/api/branches/3/services"))
                .andExpect(status().isNotFound());

        // Services query must never run for an inactive branch.
        verify(serviceService, never()).getActiveServices(any());
    }
}
