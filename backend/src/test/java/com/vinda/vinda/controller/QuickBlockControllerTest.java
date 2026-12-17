package com.vinda.vinda.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.vinda.vinda.controller.professional.QuickBlockController;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.absence.QuickBlockRequestDTO;
import com.vinda.vinda.model.dto.absence.QuickBlockResponseDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalCompanyAssignment;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.service.QuickBlockService;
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

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("QuickBlockController — F2-3")
class QuickBlockControllerTest {

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @Mock private QuickBlockService quickBlockService;
    @Mock private SecurityUtils securityUtils;
    @Mock private ProfessionalProfileRepository professionalProfileRepository;
    @Mock private ProfessionalCompanyAssignmentRepository assignmentRepository;

    @InjectMocks private QuickBlockController controller;

    private ProfessionalProfile professional;
    private Company company;
    private LocalDate futureDate;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        org.mockito.Mockito.mock(Environment.class)))
                .build();

        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());

        UserAccount profUser = UserAccount.builder().id(1L).email("prof@test.com").fullName("Dr. Test").build();
        professional = ProfessionalProfile.builder().id(10L).fullName("Dr. Test").userAccount(profUser).build();
        company = Company.builder().id(100L).name("Test Company").build();
        futureDate = LocalDate.now().plusDays(3);
    }

    private void mockAuthentication() {
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(professionalProfileRepository.findByUserAccountId(1L))
                .thenReturn(Optional.of(professional));

        ProfessionalCompanyAssignment assignment = ProfessionalCompanyAssignment.builder()
                .professional(professional)
                .company(company)
                .isActive(true)
                .build();
        when(assignmentRepository.findByProfessionalAndIsActiveTrue(professional))
                .thenReturn(List.of(assignment));
    }

    @Test
    @DisplayName("POST /api/professional/schedule/blocks — 200 OK")
    void createBlockReturns200() throws Exception {
        mockAuthentication();

        QuickBlockResponseDTO response = QuickBlockResponseDTO.builder()
                .id(1L)
                .date(futureDate)
                .startTime(LocalTime.of(10, 0))
                .endTime(LocalTime.of(12, 0))
                .reason("Reunión")
                .professionalId(10L)
                .companyId(100L)
                .build();

        when(quickBlockService.createBlock(eq(professional), eq(company), any(QuickBlockRequestDTO.class)))
                .thenReturn(response);

        QuickBlockRequestDTO request = QuickBlockRequestDTO.builder()
                .date(futureDate)
                .startTime(LocalTime.of(10, 0))
                .endTime(LocalTime.of(12, 0))
                .reason("Reunión")
                .build();

        mockMvc.perform(post("/api/professional/schedule/blocks")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.reason").value("Reunión"))
                .andExpect(jsonPath("$.professionalId").value(10))
                .andExpect(jsonPath("$.companyId").value(100));
    }

    @Test
    @DisplayName("POST /api/professional/schedule/blocks — 400 cuando servicio lanza IllegalArgumentException")
    void createBlockReturns400OnConflict() throws Exception {
        mockAuthentication();

        when(quickBlockService.createBlock(eq(professional), eq(company), any(QuickBlockRequestDTO.class)))
                .thenThrow(new IllegalArgumentException("Existe un turno confirmado en ese horario."));

        QuickBlockRequestDTO request = QuickBlockRequestDTO.builder()
                .date(futureDate)
                .startTime(LocalTime.of(10, 0))
                .endTime(LocalTime.of(12, 0))
                .build();

        mockMvc.perform(post("/api/professional/schedule/blocks")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("DELETE /api/professional/schedule/blocks/{id} — 204 No Content")
    void cancelBlockReturns204() throws Exception {
        mockAuthentication();

        doNothing().when(quickBlockService).cancelBlock(1L, professional, company);

        mockMvc.perform(delete("/api/professional/schedule/blocks/1"))
                .andExpect(status().isNoContent());

        verify(quickBlockService).cancelBlock(1L, professional, company);
    }

    @Test
    @DisplayName("DELETE /api/professional/schedule/blocks/{id} — 404 cuando no existe")
    void cancelBlockReturns404WhenNotFound() throws Exception {
        mockAuthentication();

        doThrow(new EntityNotFoundException("Bloqueo no encontrado"))
                .when(quickBlockService).cancelBlock(999L, professional, company);

        mockMvc.perform(delete("/api/professional/schedule/blocks/999"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("GET /api/professional/schedule/blocks — 200 con lista")
    void listBlocksReturns200() throws Exception {
        mockAuthentication();

        QuickBlockResponseDTO block = QuickBlockResponseDTO.builder()
                .id(1L)
                .date(futureDate)
                .startTime(LocalTime.of(10, 0))
                .endTime(LocalTime.of(12, 0))
                .professionalId(10L)
                .companyId(100L)
                .build();

        when(quickBlockService.listBlocks(professional, company))
                .thenReturn(List.of(block));

        mockMvc.perform(get("/api/professional/schedule/blocks"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].professionalId").value(10));
    }
}
