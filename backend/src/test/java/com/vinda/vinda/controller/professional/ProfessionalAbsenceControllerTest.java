package com.vinda.vinda.controller.professional;

import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.absence.AbsenceResponseDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalCompanyAssignment;
import com.vinda.vinda.model.entity.ProfessionalProfile;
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
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link ProfessionalAbsenceController}.
 *
 * Wave B5b#2 (2026-04-25): professional absence requests. Critical guard: profesional
 * sin assignments → IllegalState 422 (would otherwise NPE). Cross-company guard via
 * companyId filter on assignments.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ProfessionalAbsenceController — request + cancel + cross-company guard")
class ProfessionalAbsenceControllerTest {

    private MockMvc mockMvc;

    @Mock private ProfessionalAbsenceService absenceService;
    @Mock private SecurityUtils securityUtils;
    @Mock private ProfessionalProfileRepository professionalProfileRepository;
    @Mock private ProfessionalCompanyAssignmentRepository assignmentRepository;

    @InjectMocks private ProfessionalAbsenceController controller;

    private ProfessionalProfile professional;
    private Company companyA;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        UserAccount profUser = UserAccount.builder().id(1L).email("prof@test.com").build();
        professional = ProfessionalProfile.builder()
                .id(10L).fullName("Dr. Test").userAccount(profUser).build();
        companyA = Company.builder().id(100L).name("Test Co").build();
    }

    private void mockAuthenticatedProfessional() {
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(professionalProfileRepository.findByUserAccountId(1L))
                .thenReturn(Optional.of(professional));
    }

    @Test
    @DisplayName("GET / — profesional autenticado lista sus ausencias → 200 + array")
    void listAbsences_returns200() throws Exception {
        mockAuthenticatedProfessional();
        AbsenceResponseDTO dto = AbsenceResponseDTO.builder().id(1L).build();
        when(absenceService.listAbsences(professional)).thenReturn(List.of(dto));

        mockMvc.perform(get("/api/professional/absences"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1));
    }

    @Test
    @DisplayName("GET / — usuario sin profesional profile → 404 EntityNotFound")
    void listAbsences_noProfile_returns404() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(professionalProfileRepository.findByUserAccountId(1L)).thenReturn(Optional.empty());

        // Critical: missing professional profile must NOT silently succeed —
        // forces frontend to handle the case explicitly (404).
        mockMvc.perform(get("/api/professional/absences"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("GET / — usuario no autenticado → 422 IllegalState")
    void listAbsences_noUserId_returns422() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(null);

        mockMvc.perform(get("/api/professional/absences"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("DELETE /{id} — profesional cancela su ausencia → 200 + DTO")
    void cancelAbsence_returns200() throws Exception {
        mockAuthenticatedProfessional();
        AbsenceResponseDTO dto = AbsenceResponseDTO.builder().id(42L).build();
        when(absenceService.cancelAbsence(42L, professional)).thenReturn(dto);

        mockMvc.perform(delete("/api/professional/absences/42"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(42));

        // Critical: cancelAbsence must receive the AUTHENTICATED professional —
        // prevents prof A from cancelling prof B's absence.
        verify(absenceService, times(1)).cancelAbsence(42L, professional);
    }

    @Test
    @DisplayName("POST / — profesional sin assignments activos → 422 IllegalState (sin requestAbsence)")
    void requestAbsence_noAssignments_returns422() throws Exception {
        mockAuthenticatedProfessional();
        when(assignmentRepository.findByProfessionalAndIsActiveTrue(professional))
                .thenReturn(Collections.emptyList());

        mockMvc.perform(post("/api/professional/absences")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"startDate\":\"2026-05-01\",\"endDate\":\"2026-05-05\",\"reason\":\"Vacaciones\"}"))
                .andExpect(status().isUnprocessableEntity());

        // Without assignments, never invoke service — would corrupt data with null company.
        verify(absenceService, never()).requestAbsence(any(), any(), any(), any());
    }

    @Test
    @DisplayName("POST / — companyId que NO pertenece al profesional → 400 IllegalArgument")
    void requestAbsence_crossCompany_returns400() throws Exception {
        mockAuthenticatedProfessional();
        // Professional has assignment in companyA (id=100). Request asks for companyId=999.
        ProfessionalCompanyAssignment assignment = ProfessionalCompanyAssignment.builder()
                .professional(professional).company(companyA).isActive(true).build();
        when(assignmentRepository.findByProfessionalAndIsActiveTrue(professional))
                .thenReturn(List.of(assignment));

        mockMvc.perform(post("/api/professional/absences")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"companyId\":999,\"startDate\":\"2026-05-01\",\"endDate\":\"2026-05-05\",\"reason\":\"x\"}"))
                .andExpect(status().isBadRequest());

        // Critical: cross-company absence creation MUST fail. R-04.
        verify(absenceService, never()).requestAbsence(any(), any(), any(), any());
    }
}
