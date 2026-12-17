package com.vinda.vinda.controller.owner;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.appointment.GenerateAppointmentsDTO;
import com.vinda.vinda.model.dto.appointment.GenerateAppointmentsResponseDTO;
import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.Room;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.model.enums.Weekday;
import com.vinda.vinda.multitenancy.TenantFilterManager;
import com.vinda.vinda.repository.RoomRepository;
import com.vinda.vinda.service.AccessControlService;
import com.vinda.vinda.service.AppointmentGenerationService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.WaitlistService;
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
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link AppointmentGenerationController}.
 *
 * Wave B5b#2 (2026-04-25): bulk slot generation. Tenant guard goes via the room→branch→company
 * chain — a malicious user trying to generate slots in another company's room must be rejected
 * BEFORE any slots are created (R-04).
 *
 * Q-O3=C (2026-05-22): SUPERVISOR tiene los mismos accesos que OWNER. Tests incluyen
 * verificación de acceso SUPERVISOR en endpoints críticos.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AppointmentGenerationController — bulk slot generation + room ownership")
class AppointmentGenerationControllerTest {

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @Mock private AppointmentGenerationService appointmentGenerationService;
    @Mock private WaitlistService waitlistService;
    @Mock private AccessControlService accessControlService;
    @Mock private SecurityUtils securityUtils;
    @Mock private UserAccountService userAccountService;
    @Mock private RoomRepository roomRepository;
    @Mock private TenantFilterManager tenantFilterManager;

    @InjectMocks private AppointmentGenerationController controller;

    private UserAccount ownerA;
    private Company companyA;
    private Room roomInCompanyA;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());

        ownerA = new UserAccount();
        ownerA.setId(1L);

        companyA = Company.builder().id(10L).owner(ownerA).build();
        Branch branch = Branch.builder().id(100L).company(companyA).build();
        roomInCompanyA = Room.builder().id(50L).branch(branch).build();
    }

    @Test
    @DisplayName("POST /generate — owner válido + room propio → 200 + response con totalCreated")
    void generate_happyPath_returns200() throws Exception {
        when(roomRepository.findById(50L)).thenReturn(Optional.of(roomInCompanyA));
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(userAccountService.findById(1L)).thenReturn(ownerA);
        // Q-O3=C: controller llama validateAnyRoleInCompany; returns void (no lanza) on success.

        GenerateAppointmentsResponseDTO resp = GenerateAppointmentsResponseDTO.builder()
                .totalAppointmentsCreated(15)
                .batchId("batch-abc-123")
                .build();
        when(appointmentGenerationService.generateAppointments(eq(50L), any(GenerateAppointmentsDTO.class)))
                .thenReturn(resp);

        GenerateAppointmentsDTO req = GenerateAppointmentsDTO.builder()
                .professionalIds(List.of(1L))
                .daysOfWeek(List.of(Weekday.MONDAY))
                .startTime(LocalTime.of(9, 0))
                .endTime(LocalTime.of(13, 0))
                .slotDurationMinutes(30)
                .validFrom(LocalDate.now().plusDays(1))
                .validUntil(LocalDate.now().plusDays(7))
                .build();

        mockMvc.perform(post("/api/owner/rooms/50/appointments/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAppointmentsCreated").value(15))
                .andExpect(jsonPath("$.batchId").value("batch-abc-123"));

        // Tenant filter MUST be enabled with the resolved companyId before generation.
        verify(tenantFilterManager, times(1)).enableFilter(10L);
        // Waitlist notification fires when slots created (>0) — verifies the notification gate.
        verify(waitlistService, times(1)).notifyWaitlistAfterGeneration(50L);
    }

    @Test
    @DisplayName("POST /generate — room no encontrado → 404 EntityNotFound, sin generación")
    void generate_roomNotFound_returns404() throws Exception {
        when(roomRepository.findById(999L)).thenReturn(Optional.empty());

        GenerateAppointmentsDTO req = GenerateAppointmentsDTO.builder()
                .daysOfWeek(List.of(Weekday.MONDAY))
                .startTime(LocalTime.of(9, 0))
                .endTime(LocalTime.of(10, 0))
                .slotDurationMinutes(30)
                .validFrom(LocalDate.now().plusDays(1))
                .validUntil(LocalDate.now().plusDays(2))
                .build();

        mockMvc.perform(post("/api/owner/rooms/999/appointments/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isNotFound());

        verify(appointmentGenerationService, never()).generateAppointments(anyLong(), any());
    }

    @Test
    @DisplayName("POST /generate — room de OTRA empresa → 403, NO se generan slots cross-tenant")
    void generate_crossTenantRoom_returns403() throws Exception {
        when(roomRepository.findById(50L)).thenReturn(Optional.of(roomInCompanyA));
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(userAccountService.findById(1L)).thenReturn(ownerA);
        // Q-O3=C: controller llama validateAnyRoleInCompany (no validateOwnership).
        // Varargs matcher necesario para el tercer parámetro (UserRole...).
        doThrow(new AccessDeniedException("No es owner ni supervisor de esta empresa"))
                .when(accessControlService).validateAnyRoleInCompany(
                        eq(ownerA), eq(companyA), any(UserRole[].class));

        GenerateAppointmentsDTO req = GenerateAppointmentsDTO.builder()
                .daysOfWeek(List.of(Weekday.MONDAY))
                .startTime(LocalTime.of(9, 0))
                .endTime(LocalTime.of(10, 0))
                .slotDurationMinutes(30)
                .validFrom(LocalDate.now().plusDays(1))
                .validUntil(LocalDate.now().plusDays(2))
                .build();

        mockMvc.perform(post("/api/owner/rooms/50/appointments/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden());

        // Critical: ownership check failure MUST short-circuit before slot generation.
        verify(appointmentGenerationService, never()).generateAppointments(anyLong(), any());
        verify(tenantFilterManager, never()).enableFilter(anyLong());
    }

    // =========================================================================
    // Q-O3=C (2026-05-22): SUPERVISOR access tests
    // =========================================================================

    @Test
    @DisplayName("Q-O3=C: POST /generate — SUPERVISOR válido → 200 (mismos permisos que OWNER)")
    void generate_supervisorRole_returns200() throws Exception {
        // SUPERVISOR user
        UserAccount supervisorUser = new UserAccount();
        supervisorUser.setId(2L);

        when(roomRepository.findById(50L)).thenReturn(Optional.of(roomInCompanyA));
        when(securityUtils.getCurrentUserId()).thenReturn(2L);
        when(userAccountService.findById(2L)).thenReturn(supervisorUser);
        // validateAnyRoleInCompany returns void (no lanza) — SUPERVISOR es aceptado
        doNothing().when(accessControlService).validateAnyRoleInCompany(
                eq(supervisorUser), eq(companyA), any(UserRole[].class));

        GenerateAppointmentsResponseDTO resp = GenerateAppointmentsResponseDTO.builder()
                .totalAppointmentsCreated(5)
                .batchId("batch-supervisor-001")
                .build();
        when(appointmentGenerationService.generateAppointments(eq(50L), any(GenerateAppointmentsDTO.class)))
                .thenReturn(resp);

        GenerateAppointmentsDTO req = GenerateAppointmentsDTO.builder()
                .professionalIds(List.of(1L))
                .daysOfWeek(List.of(Weekday.TUESDAY))
                .startTime(LocalTime.of(10, 0))
                .endTime(LocalTime.of(12, 0))
                .slotDurationMinutes(30)
                .validFrom(LocalDate.now().plusDays(1))
                .validUntil(LocalDate.now().plusDays(7))
                .build();

        mockMvc.perform(post("/api/owner/rooms/50/appointments/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAppointmentsCreated").value(5));

        verify(tenantFilterManager, times(1)).enableFilter(10L);
    }

    @Test
    @DisplayName("Q-O3=C: DELETE /batch — SUPERVISOR válido → 200 (mismos permisos que OWNER)")
    void deleteBatch_supervisorRole_returns200() throws Exception {
        UserAccount supervisorUser = new UserAccount();
        supervisorUser.setId(2L);

        when(roomRepository.findById(50L)).thenReturn(Optional.of(roomInCompanyA));
        when(securityUtils.getCurrentUserId()).thenReturn(2L);
        when(userAccountService.findById(2L)).thenReturn(supervisorUser);
        doNothing().when(accessControlService).validateAnyRoleInCompany(
                eq(supervisorUser), eq(companyA), any(UserRole[].class));
        when(appointmentGenerationService.deleteAppointmentsByBatch(50L, "batch-sup-del")).thenReturn(3);

        mockMvc.perform(delete("/api/owner/rooms/50/appointments/batch/batch-sup-del"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("3")));
    }

    @Test
    @DisplayName("Q-O3=C: SUPERVISOR de OTRA empresa → 403 cross-tenant invariante")
    void generate_supervisorCrossTenant_returns403() throws Exception {
        // SUPERVISOR de empresa B intentando acceder room de empresa A
        UserAccount supervisorB = new UserAccount();
        supervisorB.setId(3L);

        when(roomRepository.findById(50L)).thenReturn(Optional.of(roomInCompanyA));
        when(securityUtils.getCurrentUserId()).thenReturn(3L);
        when(userAccountService.findById(3L)).thenReturn(supervisorB);
        // validateAnyRoleInCompany lanza para usuario sin rol en companyA
        doThrow(new AccessDeniedException("SUPERVISOR de empresa diferente — acceso denegado"))
                .when(accessControlService).validateAnyRoleInCompany(
                        eq(supervisorB), eq(companyA), any(UserRole[].class));

        GenerateAppointmentsDTO req = GenerateAppointmentsDTO.builder()
                .daysOfWeek(List.of(Weekday.MONDAY))
                .startTime(LocalTime.of(9, 0))
                .endTime(LocalTime.of(10, 0))
                .slotDurationMinutes(30)
                .validFrom(LocalDate.now().plusDays(1))
                .validUntil(LocalDate.now().plusDays(2))
                .build();

        mockMvc.perform(post("/api/owner/rooms/50/appointments/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden());

        // R-04 cross-tenant invariante: nunca llegar al service
        verify(appointmentGenerationService, never()).generateAppointments(anyLong(), any());
        verify(tenantFilterManager, never()).enableFilter(anyLong());
    }

    @Test
    @DisplayName("DELETE /batch/{batchId} — owner borra lote → 200 + mensaje con count")
    void deleteBatch_returns200() throws Exception {
        when(roomRepository.findById(50L)).thenReturn(Optional.of(roomInCompanyA));
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(userAccountService.findById(1L)).thenReturn(ownerA);
        when(appointmentGenerationService.deleteAppointmentsByBatch(50L, "batch-xyz")).thenReturn(7);

        mockMvc.perform(delete("/api/owner/rooms/50/appointments/batch/batch-xyz"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("7")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("batch-xyz")));
    }
}
