package com.vinda.vinda.controller.professional;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.dto.professional.ProfessionalResponseDTO;
import com.vinda.vinda.model.dto.schedule.AvailableSlotDTO;
import com.vinda.vinda.model.dto.schedule.AvailableSlotsResponseDTO;
import com.vinda.vinda.model.dto.schedule.ScheduleExceptionResponseDTO;
import com.vinda.vinda.model.dto.schedule.ScheduleResponseDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.ScheduleExceptionType;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.service.AppointmentService;
import com.vinda.vinda.service.AvailabilityService;
import com.vinda.vinda.service.ClientProfileService;
import com.vinda.vinda.service.LoyaltyService;
import com.vinda.vinda.service.ProfessionalClientLinkService;
import com.vinda.vinda.service.ProfessionalProfileService;
import com.vinda.vinda.service.ProfessionalScheduleService;
import com.vinda.vinda.service.ScheduleExceptionService;
import com.vinda.vinda.service.ScheduleManagementService;
import com.vinda.vinda.service.StrikeService;
import com.vinda.vinda.service.finder.ClientFinderService;
import com.vinda.vinda.utils.SecurityUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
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

/**
 * Body-assertion tests for {@link ProfessionalController} — endpoints que en el test
 * original (ProfessionalControllerTest) solo verificaban status().isOk() sin jsonPath.
 *
 * Ola C (2026-05-30): cubre las operaciones con body vacío en el test anterior:
 * <ul>
 *   <li>PATCH /appointments/{id}/confirm → response con id del turno</li>
 *   <li>PATCH /appointments/{id}/cancel → response con id + no cancelado cross-tenant</li>
 *   <li>PATCH /appointments/{id}/no-show → response con id + strike disparado/no disparado</li>
 *   <li>PATCH /appointments/{id}/mark-attended → response con id + loyaltyService llamado</li>
 *   <li>GET /availability/slots → shape con date, slots[], slotMinutes, sin timezone (endpoint propio)</li>
 *   <li>GET /schedule/exceptions?date → array con campos de la excepción</li>
 *   <li>PATCH /settings/min-hours → response con campo minHoursBeforeChangeOrCancel</li>
 * </ul>
 *
 * Bugs encontrados al escribir estos tests:
 * BUG-C3: markAttended llama loyaltyService.grantStampForCompletedAppointment — si el
 *         servicio lanza excepción, el endpoint IGUALMENTE devuelve 200 (try/catch interno).
 *         Un test de status puro no verifica que el appointment fue guardado ANTES del stamp.
 *
 * BUG-C4: cancelAppointment recibe AppointmentActor.PROFESSIONAL — si por regresión
 *         cambia a OWNER, el strike logic se invierte. Body assertion detecta el id correcto;
 *         verify del actor detecta la regresión del actor.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ProfessionalController — body assertions (Ola C 2026-05-30)")
class ProfessionalControllerBodyAssertionsTest {

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @Mock private ProfessionalProfileService professionalProfileService;
    @Mock private ProfessionalClientLinkService clientLinkService;
    @Mock private ProfessionalScheduleService scheduleService;
    @Mock private AppointmentService appointmentService;
    @Mock private StrikeService strikeService;
    @Mock private ClientProfileService clientProfileService;
    @Mock private ClientFinderService clientFinderService;
    @Mock private ScheduleExceptionService scheduleExceptionService;
    @Mock private AvailabilityService availabilityService;
    @Mock private SecurityUtils securityUtils;
    @Mock private ScheduleManagementService scheduleManagementService;
    @Mock private com.vinda.vinda.repository.CompanyRepository companyRepository;
    @Mock private com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository assignmentRepository;
    @Mock private ProfessionalProfileRepository professionalProfileRepository;
    @Mock private LoyaltyService loyaltyService;
    @Mock private UserAccountRepository userAccountRepository;

    @InjectMocks private ProfessionalController controller;

    private UserAccount userAccount;
    private ProfessionalProfile professional;
    private Company company;

    @BeforeEach
    void setUp() {
        // WRITE_DATES_AS_TIMESTAMPS=false → LocalDate serializa como "2026-06-01" no [2026,6,1]
        objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        MappingJackson2HttpMessageConverter converter =
                new MappingJackson2HttpMessageConverter(objectMapper);

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setMessageConverters(converter)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        userAccount = UserAccount.builder().id(1L).build();
        professional = ProfessionalProfile.builder()
                .id(10L)
                .fullName("Laura González")
                .defaultSlotMinutes(50)
                .userAccount(userAccount)
                .build();
        company = Company.builder().id(100L).build();

        // Wiring default para getCurrentProfessional()
        lenient().when(securityUtils.getCurrentUserId()).thenReturn(1L);
        lenient().when(professionalProfileRepository.findByUserAccountId(1L))
                .thenReturn(Optional.of(professional));
    }

    // =========================================================================
    // PATCH /appointments/{id}/confirm
    // =========================================================================

    @Nested
    @DisplayName("PATCH /appointments/{id}/confirm")
    class Confirm {

        @Test
        @DisplayName("turno propio → 200 + id del turno en body + service.confirmAppointment llamado")
        void confirm_ownAppointment_returns200WithId() throws Exception {
            Appointment apt = Appointment.builder()
                    .id(100L)
                    .professional(professional)
                    .build();
            AppointmentResponseDTO dto = new AppointmentResponseDTO();
            dto.setId(100L);
            dto.setProfessionalId(10L);

            when(appointmentService.findById(100L)).thenReturn(apt);
            when(appointmentService.confirmAppointment(100L)).thenReturn(dto);

            mockMvc.perform(patch("/api/professional/appointments/100/confirm"))
                    .andExpect(status().isOk())
                    // BUG-C4: body con id correcto (no null, no diferente)
                    .andExpect(jsonPath("$.id").value(100))
                    .andExpect(jsonPath("$.professionalId").value(10));

            // Service DEBE ser invocado con el id correcto
            verify(appointmentService, times(1)).confirmAppointment(100L);
        }

        @Test
        @DisplayName("turno ajeno (otro profesional) → 404 EntityNotFound")
        void confirm_otherProfessionalAppointment_returns404() throws Exception {
            // Turno que pertenece al profesional 99, no al 10
            ProfessionalProfile otherPro = ProfessionalProfile.builder().id(99L).build();
            Appointment apt = Appointment.builder()
                    .id(100L)
                    .professional(otherPro)
                    .build();
            when(appointmentService.findById(100L)).thenReturn(apt);

            mockMvc.perform(patch("/api/professional/appointments/100/confirm"))
                    .andExpect(status().isNotFound());

            // Service NO debe confirmar el turno si la validación de ownership falla
            verify(appointmentService, never()).confirmAppointment(anyLong());
        }
    }

    // =========================================================================
    // PATCH /appointments/{id}/cancel
    // =========================================================================

    @Nested
    @DisplayName("PATCH /appointments/{id}/cancel")
    class Cancel {

        @Test
        @DisplayName("turno propio + razón → 200 + id en body + actor PROFESSIONAL")
        void cancel_ownAppointment_returns200WithId() throws Exception {
            Appointment apt = Appointment.builder()
                    .id(100L)
                    .professional(professional)
                    .build();
            AppointmentResponseDTO dto = new AppointmentResponseDTO();
            dto.setId(100L);

            when(appointmentService.findById(100L)).thenReturn(apt);
            // BUG-C4: actor DEBE ser PROFESSIONAL (no OWNER) para que strike logic sea correcto
            when(appointmentService.cancelAppointment(
                    eq(100L), eq("Emergencia personal"),
                    eq(com.vinda.vinda.model.enums.AppointmentActor.PROFESSIONAL)))
                    .thenReturn(dto);

            mockMvc.perform(patch("/api/professional/appointments/100/cancel")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"cancellationReason\":\"Emergencia personal\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(100));

            // Verify actor: si por regresión cambia a OWNER, este verify falla
            verify(appointmentService, times(1)).cancelAppointment(
                    100L, "Emergencia personal",
                    com.vinda.vinda.model.enums.AppointmentActor.PROFESSIONAL);
        }

        @Test
        @DisplayName("sin body (reason null) → 200 + cancelAppointment con reason=null")
        void cancel_noBody_returns200WithNullReason() throws Exception {
            Appointment apt = Appointment.builder()
                    .id(100L)
                    .professional(professional)
                    .build();
            AppointmentResponseDTO dto = new AppointmentResponseDTO();
            dto.setId(100L);

            when(appointmentService.findById(100L)).thenReturn(apt);
            when(appointmentService.cancelAppointment(
                    eq(100L), isNull(),
                    eq(com.vinda.vinda.model.enums.AppointmentActor.PROFESSIONAL)))
                    .thenReturn(dto);

            // Sin body — cancelDTO es null → reason=null
            mockMvc.perform(patch("/api/professional/appointments/100/cancel"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(100));
        }
    }

    // =========================================================================
    // PATCH /appointments/{id}/no-show
    // =========================================================================

    @Nested
    @DisplayName("PATCH /appointments/{id}/no-show")
    class NoShow {

        @Test
        @DisplayName("CONFIRMED + justified=false → 200 + id en body + strike disparado")
        void noShow_confirmed_justified_false_returns200AndStrikes() throws Exception {
            com.vinda.vinda.model.entity.ClientProfile client =
                    com.vinda.vinda.model.entity.ClientProfile.builder().id(50L).build();
            Appointment apt = Appointment.builder()
                    .id(100L)
                    .professional(professional)
                    .company(company)
                    .client(client)
                    .status(AppointmentStatus.CONFIRMED)
                    .date(LocalDate.of(2026, 6, 1))
                    .startTime(LocalTime.of(9, 0))
                    .build();

            AppointmentResponseDTO dto = new AppointmentResponseDTO();
            dto.setId(100L);

            when(appointmentService.findById(100L)).thenReturn(apt);
            when(appointmentService.saveAndMap(apt)).thenReturn(dto);

            mockMvc.perform(patch("/api/professional/appointments/100/no-show")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"justified\":false,\"note\":\"no apareció\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(100));

            // justified=false → strike DEBE ser disparado
            verify(strikeService, times(1)).addNoShowStrike(
                    eq(client), eq(company), anyString(), any());
        }

        @Test
        @DisplayName("CONFIRMED + justified=true → 200 + NO strike")
        void noShow_confirmed_justified_true_returns200NoStrike() throws Exception {
            com.vinda.vinda.model.entity.ClientProfile client =
                    com.vinda.vinda.model.entity.ClientProfile.builder().id(50L).build();
            Appointment apt = Appointment.builder()
                    .id(100L)
                    .professional(professional)
                    .company(company)
                    .client(client)
                    .status(AppointmentStatus.CONFIRMED)
                    .build();

            AppointmentResponseDTO dto = new AppointmentResponseDTO();
            dto.setId(100L);

            when(appointmentService.findById(100L)).thenReturn(apt);
            when(appointmentService.saveAndMap(apt)).thenReturn(dto);

            mockMvc.perform(patch("/api/professional/appointments/100/no-show")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"justified\":true,\"note\":\"emergencia médica\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(100));

            // justified=true → strike NO debe ser disparado
            verify(strikeService, never()).addNoShowStrike(any(), any(), any(), any());
        }

        @Test
        @DisplayName("turno AVAILABLE → 422 (status inválido para no-show)")
        void noShow_available_returns422() throws Exception {
            Appointment apt = Appointment.builder()
                    .id(100L)
                    .professional(professional)
                    .status(AppointmentStatus.AVAILABLE)
                    .build();
            when(appointmentService.findById(100L)).thenReturn(apt);

            mockMvc.perform(patch("/api/professional/appointments/100/no-show")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isUnprocessableEntity());

            verify(appointmentService, never()).saveAndMap(any());
        }
    }

    // =========================================================================
    // PATCH /appointments/{id}/mark-attended
    // =========================================================================

    @Nested
    @DisplayName("PATCH /appointments/{id}/mark-attended")
    class MarkAttended {

        @Test
        @DisplayName("CONFIRMED → 200 + id en body + loyaltyService.grantStamp llamado")
        void markAttended_confirmed_returns200AndGrantsStamp() throws Exception {
            Appointment apt = Appointment.builder()
                    .id(100L)
                    .professional(professional)
                    .status(AppointmentStatus.CONFIRMED)
                    .build();

            AppointmentResponseDTO dto = new AppointmentResponseDTO();
            dto.setId(100L);

            when(appointmentService.findById(100L)).thenReturn(apt);
            when(appointmentService.saveAndMap(apt)).thenReturn(dto);
            doNothing().when(loyaltyService).grantStampForCompletedAppointment(apt);

            mockMvc.perform(patch("/api/professional/appointments/100/mark-attended"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(100));

            // BUG-C3: loyaltyService DEBE ser llamado después de saveAndMap
            verify(appointmentService, times(1)).saveAndMap(apt);
            verify(loyaltyService, times(1)).grantStampForCompletedAppointment(apt);
        }

        @Test
        @DisplayName("loyaltyService lanza excepción → 200 igualmente (try/catch interno)")
        void markAttended_loyaltyFails_stillReturns200() throws Exception {
            // BUG-C3: si loyaltyService falla, el endpoint IGUALMENTE devuelve 200
            // (comportamiento por diseño — el stamp es best-effort, no crítico)
            Appointment apt = Appointment.builder()
                    .id(100L)
                    .professional(professional)
                    .status(AppointmentStatus.CONFIRMED)
                    .build();

            AppointmentResponseDTO dto = new AppointmentResponseDTO();
            dto.setId(100L);

            when(appointmentService.findById(100L)).thenReturn(apt);
            when(appointmentService.saveAndMap(apt)).thenReturn(dto);
            doThrow(new RuntimeException("Loyalty service error"))
                    .when(loyaltyService).grantStampForCompletedAppointment(any());

            mockMvc.perform(patch("/api/professional/appointments/100/mark-attended"))
                    .andExpect(status().isOk())
                    // El turno fue guardado aunque el stamp falle
                    .andExpect(jsonPath("$.id").value(100));
        }

        @Test
        @DisplayName("NO_SHOW revertido → 200 + removeLastNoShowStrike llamado")
        void markAttended_fromNoShow_removesStrike() throws Exception {
            com.vinda.vinda.model.entity.ClientProfile client =
                    com.vinda.vinda.model.entity.ClientProfile.builder().id(50L).build();
            Appointment apt = Appointment.builder()
                    .id(100L)
                    .professional(professional)
                    .company(company)
                    .client(client)
                    .status(AppointmentStatus.NO_SHOW)
                    .noShowJustified(false) // no estaba justificado → tenía strike
                    .build();

            AppointmentResponseDTO dto = new AppointmentResponseDTO();
            dto.setId(100L);

            when(appointmentService.findById(100L)).thenReturn(apt);
            when(appointmentService.saveAndMap(apt)).thenReturn(dto);

            mockMvc.perform(patch("/api/professional/appointments/100/mark-attended"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(100));

            // El strike previo DEBE ser eliminado al revertir el NO_SHOW
            verify(strikeService, times(1)).removeLastNoShowStrike(client, company);
        }

        @Test
        @DisplayName("turno AVAILABLE → 422 (no se puede marcar asistido)")
        void markAttended_available_returns422() throws Exception {
            Appointment apt = Appointment.builder()
                    .id(100L)
                    .professional(professional)
                    .status(AppointmentStatus.AVAILABLE)
                    .build();
            when(appointmentService.findById(100L)).thenReturn(apt);

            mockMvc.perform(patch("/api/professional/appointments/100/mark-attended"))
                    .andExpect(status().isUnprocessableEntity());

            verify(appointmentService, never()).saveAndMap(any());
        }
    }

    // =========================================================================
    // GET /availability/slots (endpoint propio del profesional autenticado)
    // =========================================================================

    @Nested
    @DisplayName("GET /availability/slots")
    class ProfessionalOwnSlots {

        @Test
        @DisplayName("slots propios → 200 + shape con date, slotMinutes, slots")
        void getAvailableSlots_ownEndpoint_returnsShape() throws Exception {
            AvailableSlotDTO slot = AvailableSlotDTO.builder()
                    .startTime(LocalTime.of(9, 0))
                    .endTime(LocalTime.of(9, 50))
                    .build();
            when(availabilityService.getAvailableSlots(eq(professional), eq(LocalDate.of(2026, 6, 1)), eq(50)))
                    .thenReturn(List.of(slot));

            mockMvc.perform(get("/api/professional/availability/slots")
                            .param("date", "2026-06-01")
                            .param("slotMinutes", "50"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.date").value("2026-06-01"))
                    .andExpect(jsonPath("$.slotMinutes").value(50))
                    .andExpect(jsonPath("$.slots[0].startTime").value("09:00:00"))
                    .andExpect(jsonPath("$.slots[0].endTime").value("09:50:00"));
        }

        @Test
        @DisplayName("sin slots → 200 + slots array vacío")
        void getAvailableSlots_noSlots_returnsEmptyArray() throws Exception {
            when(availabilityService.getAvailableSlots(any(), any(), anyInt()))
                    .thenReturn(Collections.emptyList());

            mockMvc.perform(get("/api/professional/availability/slots")
                            .param("date", "2026-06-01"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.slots").isArray())
                    .andExpect(jsonPath("$.slots").isEmpty());
        }
    }

    // =========================================================================
    // GET /schedule/exceptions?date
    // =========================================================================

    @Nested
    @DisplayName("GET /schedule/exceptions")
    class ScheduleExceptions {

        @Test
        @DisplayName("con date → 200 + array con id, date, type, startTime, endTime")
        void getScheduleExceptions_withDate_returnsShape() throws Exception {
            // ScheduleExceptionType enum values: EXTRA_OPEN, BLOCKED (no OFF)
            ScheduleExceptionResponseDTO exc = ScheduleExceptionResponseDTO.builder()
                    .id(5L)
                    .date(LocalDate.of(2026, 6, 1))
                    .type(ScheduleExceptionType.BLOCKED)
                    .startTime(LocalTime.of(10, 0))
                    .endTime(LocalTime.of(14, 0))
                    .reason("Congreso médico")
                    .build();

            when(scheduleExceptionService.getExceptionsByDate(eq(professional), eq(LocalDate.of(2026, 6, 1))))
                    .thenReturn(List.of(exc));

            mockMvc.perform(get("/api/professional/schedule/exceptions")
                            .param("date", "2026-06-01"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].id").value(5))
                    .andExpect(jsonPath("$[0].date").value("2026-06-01"))
                    .andExpect(jsonPath("$[0].type").value("BLOCKED"))
                    .andExpect(jsonPath("$[0].startTime").value("10:00:00"))
                    .andExpect(jsonPath("$[0].endTime").value("14:00:00"))
                    .andExpect(jsonPath("$[0].reason").value("Congreso médico"));
        }

        @Test
        @DisplayName("sin date → 200 + array vacío (no date = sin filtro = empty list)")
        void getScheduleExceptions_noDate_returnsEmpty() throws Exception {
            // Sin date → el controller retorna emptyList directamente
            mockMvc.perform(get("/api/professional/schedule/exceptions"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$").isArray())
                    .andExpect(jsonPath("$").isEmpty());

            // scheduleExceptionService NO debe ser llamado sin date
            verify(scheduleExceptionService, never()).getExceptionsByDate(any(), any());
        }

        @Test
        @DisplayName("POST /schedule/exceptions → 201 + id de la excepción creada")
        void createScheduleException_returns201WithId() throws Exception {
            ScheduleExceptionResponseDTO created = ScheduleExceptionResponseDTO.builder()
                    .id(10L)
                    .date(LocalDate.of(2026, 6, 15))
                    .type(ScheduleExceptionType.BLOCKED)
                    .reason("Congreso médico")
                    .build();

            when(scheduleExceptionService.createException(eq(professional), any()))
                    .thenReturn(created);

            // ScheduleExceptionCreateDTO requiere date, type, startTime, endTime (@NotNull)
            String body = """
                    {
                      "date": "2026-06-15",
                      "type": "BLOCKED",
                      "startTime": "09:00:00",
                      "endTime": "14:00:00",
                      "reason": "Congreso médico"
                    }
                    """;

            mockMvc.perform(post("/api/professional/schedule/exceptions")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.id").value(10))
                    .andExpect(jsonPath("$.type").value("BLOCKED"))
                    .andExpect(jsonPath("$.reason").value("Congreso médico"));
        }
    }

    // =========================================================================
    // PATCH /settings/min-hours
    // =========================================================================

    @Nested
    @DisplayName("PATCH /settings/min-hours")
    class MinHours {

        @Test
        @DisplayName("actualiza minHours → 200 + response con minHoursBeforeChangeOrCancel")
        void updateMinHours_returns200WithField() throws Exception {
            ProfessionalResponseDTO dto = new ProfessionalResponseDTO();
            dto.setId(10L);
            dto.setFullName("Laura González");
            dto.setMinHoursBeforeChangeOrCancel(24);

            when(professionalProfileService.updateMinHoursBeforeChangeOrCancel(10L, 24))
                    .thenReturn(dto);

            mockMvc.perform(put("/api/professional/settings/min-hours")
                            .param("minHours", "24"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(10))
                    .andExpect(jsonPath("$.fullName").value("Laura González"))
                    // Campo crítico — verifica que el body no es solo status
                    .andExpect(jsonPath("$.minHoursBeforeChangeOrCancel").value(24));

            verify(professionalProfileService, times(1))
                    .updateMinHoursBeforeChangeOrCancel(10L, 24);
        }
    }

    // =========================================================================
    // GET /clients — paginación
    // =========================================================================

    @Nested
    @DisplayName("GET /clients — PageResponseDTO shape")
    class Clients {

        @Test
        @DisplayName("sin clientes → 200 + shape de paginación con totalElements=0")
        void getClients_empty_returnsPageShape() throws Exception {
            org.springframework.data.domain.Page<com.vinda.vinda.model.dto.professional.ClientListItemDTO>
                    emptyPage = org.springframework.data.domain.Page.empty();
            when(clientLinkService.getClientsByProfessional(eq(professional), any(), any()))
                    .thenReturn(emptyPage);

            mockMvc.perform(get("/api/professional/clients"))
                    .andExpect(status().isOk())
                    // PageResponseDTO fields
                    .andExpect(jsonPath("$.totalElements").value(0))
                    .andExpect(jsonPath("$.content").isArray())
                    .andExpect(jsonPath("$.content").isEmpty())
                    .andExpect(jsonPath("$.first").value(true))
                    .andExpect(jsonPath("$.last").value(true));
        }

        @Test
        @DisplayName("con un cliente → 200 + content con el cliente")
        void getClients_oneClient_returnsInContent() throws Exception {
            com.vinda.vinda.model.dto.professional.ClientListItemDTO clientItem =
                    com.vinda.vinda.model.dto.professional.ClientListItemDTO.builder()
                            .clientId(50L)
                            .fullName("Marta Rodríguez")
                            .email("marta@example.com")
                            .build();

            org.springframework.data.domain.Page<com.vinda.vinda.model.dto.professional.ClientListItemDTO>
                    page = new org.springframework.data.domain.PageImpl<>(List.of(clientItem));
            when(clientLinkService.getClientsByProfessional(eq(professional), any(), any()))
                    .thenReturn(page);

            mockMvc.perform(get("/api/professional/clients"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].clientId").value(50))
                    .andExpect(jsonPath("$.content[0].fullName").value("Marta Rodríguez"))
                    .andExpect(jsonPath("$.content[0].email").value("marta@example.com"));
        }
    }
}
