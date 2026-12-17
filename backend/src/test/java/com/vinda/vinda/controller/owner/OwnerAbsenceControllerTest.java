package com.vinda.vinda.controller.owner;

import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.absence.AbsenceResponseDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.service.ProfessionalAbsenceService;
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

import java.util.Collections;
import java.util.List;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link OwnerAbsenceController}.
 *
 * Wave B5b#2 (2026-04-25): owner-side absence management. Tenant resolution via
 * SecurityUtils.getCurrentOwnerCompany.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("OwnerAbsenceController — list + pending + detail")
class OwnerAbsenceControllerTest {

    private MockMvc mockMvc;

    @Mock private ProfessionalAbsenceService absenceService;
    @Mock private SecurityUtils securityUtils;
    @Mock private ProfessionalProfileRepository professionalProfileRepository;
    @Mock private ProfessionalCompanyAssignmentRepository assignmentRepository;

    @InjectMocks private OwnerAbsenceController controller;

    private UserAccount owner;
    private Company companyA;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        owner = UserAccount.builder().id(1L).build();
        companyA = Company.builder().id(10L).owner(owner).build();
    }

    private Authentication ownerAuth() {
        return new UsernamePasswordAuthenticationToken("owner@test.com", "n/a");
    }

    @Test
    @DisplayName("GET / — owner lista ausencias de su empresa → 200 + array")
    void listAbsences_returns200() throws Exception {
        when(securityUtils.getCurrentUserAccount()).thenReturn(owner);
        when(securityUtils.getCurrentOwnerCompany()).thenReturn(companyA);
        when(absenceService.listCompanyAbsences(companyA))
                .thenReturn(List.of(AbsenceResponseDTO.builder().id(1L).build()));

        mockMvc.perform(get("/api/owner/absences").principal(ownerAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1));
    }

    @Test
    @DisplayName("GET /pending — owner lista solicitudes pendientes → 200 + array")
    void listPending_returns200() throws Exception {
        when(securityUtils.getCurrentUserAccount()).thenReturn(owner);
        when(securityUtils.getCurrentOwnerCompany()).thenReturn(companyA);
        when(absenceService.listPendingRequests(companyA))
                .thenReturn(List.of(AbsenceResponseDTO.builder().id(2L).build()));

        mockMvc.perform(get("/api/owner/absences/pending").principal(ownerAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(2));
    }

    @Test
    @DisplayName("GET /{id} — owner pide detalle de ausencia → 200 + DTO + tenant guard")
    void getAbsence_returns200() throws Exception {
        when(securityUtils.getCurrentUserAccount()).thenReturn(owner);
        when(securityUtils.getCurrentOwnerCompany()).thenReturn(companyA);
        when(absenceService.getAbsenceForOwner(42L, companyA))
                .thenReturn(AbsenceResponseDTO.builder().id(42L).build());

        mockMvc.perform(get("/api/owner/absences/42").principal(ownerAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(42));

        // Critical: getAbsenceForOwner MUST receive the resolved company — service does R-04 check.
        verify(absenceService, times(1)).getAbsenceForOwner(42L, companyA);
    }
}
