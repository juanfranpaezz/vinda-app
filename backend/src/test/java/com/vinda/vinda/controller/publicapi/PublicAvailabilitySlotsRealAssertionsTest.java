package com.vinda.vinda.controller.publicapi;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.schedule.AvailableSlotDTO;
import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.dto.availability.BookPublicSlotDTO;
import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.Room;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.BranchRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.repository.ProfessionalRoomAssignmentRepository;
import com.vinda.vinda.repository.StrikePolicyRepository;
import com.vinda.vinda.service.AppointmentService;
import com.vinda.vinda.service.AvailabilityService;
import com.vinda.vinda.service.ClientProfileResolver;
import com.vinda.vinda.service.FamilyMemberService;
import com.vinda.vinda.service.ProfessionalProfileService;
import com.vinda.vinda.service.UserAccountService;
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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collections;
import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Real-assertion tests for {@link PublicAvailabilityController} — slots + available appointments.
 *
 * Ola C (2026-05-30): los tests anteriores de InitialCards ya tenían body assertions.
 * Este archivo cubre los 2 endpoints críticos restantes que no tenían tests con jsonPath:
 * - GET /{professionalId}/availability/slots → shape: date, slots[], timezone, slotMinutes
 * - GET /{professionalId}/appointments/available → shape: appointmentId, professional, branch, room,
 *   capacity, modality, startAt/endAt, emergencyConfig
 * - POST /appointments/book → 200/403/404 por distintos caminos de auth
 *
 * Bugs documentados al escribir estos tests:
 * BUG-C1: El campo "timezone" es parte del shape de /slots (Multi-TZ V1.0).
 *         Un test que solo verificaba isOk() no habría detectado si timezone se perdiera.
 *
 * BUG-C2: El campo "availableCapacity" = maxCapacity - currentParticipants (cálculo inline en el controller).
 *         Un test de status no detecta si la resta se invirtiera o devolviera null.
 *
 * Nota técnica: standaloneSetup requiere ObjectMapper con WRITE_DATES_AS_TIMESTAMPS=false
 * para serializar LocalDate/LocalTime como strings ISO. Sin eso devuelve arrays [2026,6,1].
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PublicAvailabilityController — slots + available appointments (body assertions)")
class PublicAvailabilitySlotsRealAssertionsTest {

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @Mock private AvailabilityService availabilityService;
    @Mock private ProfessionalProfileService professionalProfileService;
    @Mock private ProfessionalProfileRepository professionalProfileRepository;
    @Mock private CompanyRepository companyRepository;
    @Mock private BranchRepository branchRepository;
    @Mock private ProfessionalCompanyAssignmentRepository professionalCompanyAssignmentRepository;
    @Mock private ProfessionalRoomAssignmentRepository professionalRoomAssignmentRepository;
    @Mock private AppointmentRepository appointmentRepository;
    @Mock private AppointmentService appointmentService;
    @Mock private ClientProfileResolver clientProfileResolver;
    @Mock private SecurityUtils securityUtils;
    @Mock private UserAccountService userAccountService;
    @Mock private StrikePolicyRepository strikePolicyRepository;
    @Mock private FamilyMemberService familyMemberService;

    @InjectMocks private PublicAvailabilityController controller;

    // Entidades compartidas — inicializadas en setUp() para que todos los @Nested las vean
    private ProfessionalProfile professional;
    private Company company;
    private Branch branch;
    private Room room;

    @BeforeEach
    void setUp() {
        // IMPORTANTE: WRITE_DATES_AS_TIMESTAMPS=false serializa LocalDate/LocalTime como string ISO.
        // Sin esta flag, standaloneSetup serializa LocalDate como [2026,6,1] en lugar de "2026-06-01".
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

        UserAccount userAccount = UserAccount.builder().id(1L).build();
        professional = ProfessionalProfile.builder()
                .id(10L)
                .fullName("Laura González")
                .timezone("America/Argentina/Buenos_Aires")
                .defaultSlotMinutes(50)
                .userAccount(userAccount)
                .build();

        company = Company.builder()
                .id(10L)
                .name("Laura Psicología")
                .allowEmergencyBooking(true)
                .emergencySurcharge(new BigDecimal("500.00"))
                .emergencyAutoApprove(false)
                .build();

        branch = Branch.builder()
                .id(100L)
                .name("Sala Fran")
                .address("Zoom")
                .timezone("America/Argentina/Buenos_Aires")
                .company(company)
                .isVirtual(true)
                .build();

        room = Room.builder()
                .id(50L)
                .name("Sala principal")
                .branch(branch)
                .build();
    }

    // Helper: construye un Appointment con los campos que el controller mapea al DTO.
    // Nota: durationMinutes es un helper calculado en Appointment (no campo builder) — getDurationMinutes()
    // devuelve service.durationMinutes si hay service, o (endTime - startTime) como fallback.
    // No se puede pasar al builder directamente.
    private com.vinda.vinda.model.entity.Appointment buildAppointment(Long id) {
        // Appointment usa date+startTime+endTime separados (no startAt como campo persistido).
        // getStartAt() y getEndAt() son helpers @Transient que combinan date+time.
        return com.vinda.vinda.model.entity.Appointment.builder()
                .id(id)
                .professional(professional)
                .branch(branch)
                .room(room)
                .company(company)
                .date(LocalDate.of(2026, 6, 1))
                .startTime(LocalTime.of(9, 0))
                .endTime(LocalTime.of(9, 50))
                .maxCapacity(1)
                .currentParticipants(0)
                .modality(com.vinda.vinda.model.enums.AppointmentModality.VIRTUAL)
                .build();
    }

    // =========================================================================
    // GET /{professionalId}/availability/slots
    // =========================================================================

    @Nested
    @DisplayName("GET /{id}/availability/slots")
    class AvailabilitySlots {

        @Test
        @DisplayName("happy path → 200 + shape completo: date, timezone, slotMinutes, slots[startTime]")
        void getAvailableSlots_happyPath_returnsFullShape() throws Exception {
            when(professionalProfileService.findById(10L)).thenReturn(professional);

            // Slot de 09:00 a 09:50 (50 minutos = Laura V1.0 default)
            AvailableSlotDTO slot = AvailableSlotDTO.builder()
                    .startTime(LocalTime.of(9, 0))
                    .endTime(LocalTime.of(9, 50))
                    .build();
            when(availabilityService.getAvailableSlots(eq(professional), eq(LocalDate.of(2026, 6, 1)), eq(50)))
                    .thenReturn(List.of(slot));

            mockMvc.perform(get("/api/professionals/10/availability/slots")
                            .param("date", "2026-06-01")
                            .param("slotMinutes", "50"))
                    .andExpect(status().isOk())
                    // BUG-C1: timezone DEBE estar presente (Multi-TZ V1.0)
                    .andExpect(jsonPath("$.timezone").value("America/Argentina/Buenos_Aires"))
                    // slotMinutes en la response debe reflejar el parámetro solicitado
                    .andExpect(jsonPath("$.slotMinutes").value(50))
                    // date del response como string ISO (no como array)
                    .andExpect(jsonPath("$.date").value("2026-06-01"))
                    // slot del array — startTime/endTime como string ISO
                    .andExpect(jsonPath("$.slots[0].startTime").value("09:00:00"))
                    .andExpect(jsonPath("$.slots[0].endTime").value("09:50:00"));
        }

        @Test
        @DisplayName("sin slots disponibles → 200 + slots array vacío (no null)")
        void getAvailableSlots_noSlotsAvailable_returnsEmptyArray() throws Exception {
            when(professionalProfileService.findById(10L)).thenReturn(professional);
            when(availabilityService.getAvailableSlots(any(), any(), anyInt()))
                    .thenReturn(Collections.emptyList());

            mockMvc.perform(get("/api/professionals/10/availability/slots")
                            .param("date", "2026-06-01")
                            .param("slotMinutes", "50"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.slots").isArray())
                    .andExpect(jsonPath("$.slots").isEmpty())
                    // timezone sigue presente incluso sin slots
                    .andExpect(jsonPath("$.timezone").value("America/Argentina/Buenos_Aires"));
        }

        @Test
        @DisplayName("profesional sin timezone → fallback America/Argentina/Buenos_Aires en response")
        void getAvailableSlots_professionalWithoutTimezone_fallsBackToAR() throws Exception {
            ProfessionalProfile noTzPro = ProfessionalProfile.builder()
                    .id(11L)
                    .fullName("Sin TZ")
                    .timezone(null) // null → FALLBACK_ZONE
                    .defaultSlotMinutes(45)
                    .userAccount(UserAccount.builder().id(2L).build())
                    .build();

            when(professionalProfileService.findById(11L)).thenReturn(noTzPro);
            when(availabilityService.getAvailableSlots(eq(noTzPro), any(), anyInt()))
                    .thenReturn(Collections.emptyList());

            mockMvc.perform(get("/api/professionals/11/availability/slots")
                            .param("date", "2026-06-01")
                            .param("slotMinutes", "45"))
                    .andExpect(status().isOk())
                    // FALLBACK_ZONE = "America/Argentina/Buenos_Aires" (TimezoneUtils)
                    .andExpect(jsonPath("$.timezone").value("America/Argentina/Buenos_Aires"));
        }

        @Test
        @DisplayName("profesional no encontrado → 404")
        void getAvailableSlots_professionalNotFound_returns404() throws Exception {
            when(professionalProfileService.findById(999L))
                    .thenThrow(new EntityNotFoundException("ProfessionalProfile", 999L));

            mockMvc.perform(get("/api/professionals/999/availability/slots")
                            .param("date", "2026-06-01"))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("múltiples slots → array con todos, orden preservado")
        void getAvailableSlots_multipleSlots_allReturnedInOrder() throws Exception {
            when(professionalProfileService.findById(10L)).thenReturn(professional);

            List<AvailableSlotDTO> slots = List.of(
                    AvailableSlotDTO.builder().startTime(LocalTime.of(9, 0)).endTime(LocalTime.of(9, 50)).build(),
                    AvailableSlotDTO.builder().startTime(LocalTime.of(10, 0)).endTime(LocalTime.of(10, 50)).build(),
                    AvailableSlotDTO.builder().startTime(LocalTime.of(11, 0)).endTime(LocalTime.of(11, 50)).build()
            );
            when(availabilityService.getAvailableSlots(any(), any(), anyInt())).thenReturn(slots);

            mockMvc.perform(get("/api/professionals/10/availability/slots")
                            .param("date", "2026-06-01")
                            .param("slotMinutes", "50"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.slots.length()").value(3))
                    .andExpect(jsonPath("$.slots[0].startTime").value("09:00:00"))
                    .andExpect(jsonPath("$.slots[1].startTime").value("10:00:00"))
                    .andExpect(jsonPath("$.slots[2].startTime").value("11:00:00"));
        }
    }

    // =========================================================================
    // GET /{professionalId}/appointments/available
    // =========================================================================

    @Nested
    @DisplayName("GET /{id}/appointments/available")
    class AvailableAppointments {

        @Test
        @DisplayName("happy path → 200 + shape completo: ids, profesional, branch, capacity, timezone, emergency")
        void getAvailableAppointments_happyPath_returnsFullShape() throws Exception {
            when(professionalProfileService.findById(10L)).thenReturn(professional);
            when(appointmentRepository.findAvailableByProfessionalAndDateRange(
                    eq(10L), any(LocalDate.class), any(LocalDate.class)))
                    .thenReturn(List.of(buildAppointment(200L)));
            // StrikePolicy sin política → minHoursBeforeCancel null
            when(strikePolicyRepository.findByCompany(company))
                    .thenReturn(java.util.Optional.empty());

            mockMvc.perform(get("/api/professionals/10/appointments/available")
                            .param("startDate", "2026-06-01")
                            .param("endDate", "2026-06-30"))
                    .andExpect(status().isOk())
                    // BUG-C2: appointmentId, no null
                    .andExpect(jsonPath("$[0].appointmentId").value(200))
                    // professional
                    .andExpect(jsonPath("$[0].professionalId").value(10))
                    .andExpect(jsonPath("$[0].professionalName").value("Laura González"))
                    // branch
                    .andExpect(jsonPath("$[0].branchId").value(100))
                    .andExpect(jsonPath("$[0].branchName").value("Sala Fran"))
                    // Multi-TZ: branchTimezone presente
                    .andExpect(jsonPath("$[0].branchTimezone").value("America/Argentina/Buenos_Aires"))
                    // room
                    .andExpect(jsonPath("$[0].roomId").value(50))
                    .andExpect(jsonPath("$[0].roomName").value("Sala principal"))
                    // capacity: BUG-C2 — maxCapacity - currentParticipants = 1 - 0 = 1
                    .andExpect(jsonPath("$[0].availableCapacity").value(1))
                    .andExpect(jsonPath("$[0].maxCapacity").value(1))
                    // modality
                    .andExpect(jsonPath("$[0].modality").value("VIRTUAL"))
                    // durationMinutes
                    .andExpect(jsonPath("$[0].durationMinutes").value(50))
                    // startAt/endAt — Appointment.getStartAt() combina date+startTime → ISO string
                    .andExpect(jsonPath("$[0].startAt").value("2026-06-01T09:00:00"))
                    .andExpect(jsonPath("$[0].endAt").value("2026-06-01T09:50:00"))
                    // Emergency config desde Company
                    .andExpect(jsonPath("$[0].allowEmergencyBooking").value(true))
                    .andExpect(jsonPath("$[0].emergencyAutoApprove").value(false));
        }

        @Test
        @DisplayName("capacidad parcial → availableCapacity = maxCapacity - currentParticipants")
        void getAvailableAppointments_partialCapacity_computedCorrectly() throws Exception {
            when(professionalProfileService.findById(10L)).thenReturn(professional);

            com.vinda.vinda.model.entity.Appointment apt = buildAppointment(201L);
            apt.setMaxCapacity(4);
            apt.setCurrentParticipants(2); // 2 de 4 disponibles → availableCapacity=2

            when(appointmentRepository.findAvailableByProfessionalAndDateRange(
                    eq(10L), any(), any()))
                    .thenReturn(List.of(apt));
            when(strikePolicyRepository.findByCompany(company))
                    .thenReturn(java.util.Optional.empty());

            mockMvc.perform(get("/api/professionals/10/appointments/available")
                            .param("startDate", "2026-06-01")
                            .param("endDate", "2026-06-30"))
                    .andExpect(status().isOk())
                    // BUG-C2: verifica el cálculo 4-2=2 (no 2-4=-2 ni null)
                    .andExpect(jsonPath("$[0].availableCapacity").value(2))
                    .andExpect(jsonPath("$[0].maxCapacity").value(4));
        }

        @Test
        @DisplayName("sin appointments disponibles → 200 + array vacío (no null)")
        void getAvailableAppointments_none_returnsEmptyArray() throws Exception {
            when(professionalProfileService.findById(10L)).thenReturn(professional);
            when(appointmentRepository.findAvailableByProfessionalAndDateRange(
                    eq(10L), any(), any()))
                    .thenReturn(Collections.emptyList());

            mockMvc.perform(get("/api/professionals/10/appointments/available")
                            .param("startDate", "2026-06-01")
                            .param("endDate", "2026-06-30"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$").isArray())
                    .andExpect(jsonPath("$").isEmpty());
        }

        @Test
        @DisplayName("filtro por branchId → usa query findAvailableByProfessionalBranchAndDateRange")
        void getAvailableAppointments_withBranchFilter_usesBranchQuery() throws Exception {
            when(professionalProfileService.findById(10L)).thenReturn(professional);
            when(appointmentRepository.findAvailableByProfessionalBranchAndDateRange(
                    eq(10L), eq(100L), any(), any()))
                    .thenReturn(List.of(buildAppointment(202L)));
            when(strikePolicyRepository.findByCompany(company))
                    .thenReturn(java.util.Optional.empty());

            mockMvc.perform(get("/api/professionals/10/appointments/available")
                            .param("startDate", "2026-06-01")
                            .param("endDate", "2026-06-30")
                            .param("branchId", "100"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].appointmentId").value(202))
                    .andExpect(jsonPath("$[0].branchId").value(100));

            // Verify correct query path (with branchId filter) — no-branch variant must NOT fire
            verify(appointmentRepository, times(1))
                    .findAvailableByProfessionalBranchAndDateRange(
                            10L, 100L, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30));
            verify(appointmentRepository, never())
                    .findAvailableByProfessionalAndDateRange(anyLong(), any(), any());
        }

        @Test
        @DisplayName("profesional no encontrado → 404")
        void getAvailableAppointments_professionalNotFound_returns404() throws Exception {
            when(professionalProfileService.findById(999L))
                    .thenThrow(new EntityNotFoundException("ProfessionalProfile", 999L));

            mockMvc.perform(get("/api/professionals/999/appointments/available")
                            .param("startDate", "2026-06-01")
                            .param("endDate", "2026-06-30"))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("StrikePolicy con minHoursBeforeCancel → viene en response")
        void getAvailableAppointments_withStrikePolicy_includesMinHours() throws Exception {
            when(professionalProfileService.findById(10L)).thenReturn(professional);
            when(appointmentRepository.findAvailableByProfessionalAndDateRange(
                    eq(10L), any(), any()))
                    .thenReturn(List.of(buildAppointment(203L)));

            // StrikePolicy con 24hs mínimas para cancelar sin strike
            com.vinda.vinda.model.entity.StrikePolicy policy =
                    com.vinda.vinda.model.entity.StrikePolicy.builder()
                            .id(1L)
                            .company(company)
                            .minHoursBeforeCancel(24)
                            .build();
            when(strikePolicyRepository.findByCompany(company))
                    .thenReturn(java.util.Optional.of(policy));

            mockMvc.perform(get("/api/professionals/10/appointments/available")
                            .param("startDate", "2026-06-01")
                            .param("endDate", "2026-06-30"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].minHoursBeforeCancel").value(24));
        }
    }

    // =========================================================================
    // POST /appointments/book
    // =========================================================================

    @Nested
    @DisplayName("POST /appointments/book")
    class BookAppointment {

        @Test
        @DisplayName("cliente autenticado sin familyMember → 200 + appointmentId en response")
        void bookAppointment_happyPath_returnsAppointment() throws Exception {
            UserAccount clientUser = UserAccount.builder().id(5L).build();
            com.vinda.vinda.model.entity.ClientProfile clientProfile =
                    com.vinda.vinda.model.entity.ClientProfile.builder()
                            .id(50L)
                            .userAccount(clientUser)
                            .build();

            when(securityUtils.getCurrentUserId()).thenReturn(5L);
            when(userAccountService.findById(5L)).thenReturn(clientUser);
            when(clientProfileResolver.resolveClientProfile(clientUser)).thenReturn(clientProfile);

            AppointmentResponseDTO dto = new AppointmentResponseDTO();
            dto.setId(300L);
            when(appointmentService.joinAppointment(eq(300L), eq(clientProfile), isNull(), isNull()))
                    .thenReturn(dto);

            BookPublicSlotDTO body = BookPublicSlotDTO.builder()
                    .appointmentId(300L)
                    .build();

            mockMvc.perform(post("/api/professionals/appointments/book")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(body)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(300));
        }

        @Test
        @DisplayName("usuario no autenticado (userId null) → 404 EntityNotFound")
        void bookAppointment_noAuth_returns404() throws Exception {
            // getCurrentUserId retorna null → EntityNotFoundException en getCurrentClient()
            when(securityUtils.getCurrentUserId()).thenReturn(null);

            BookPublicSlotDTO body = BookPublicSlotDTO.builder()
                    .appointmentId(300L)
                    .build();

            mockMvc.perform(post("/api/professionals/appointments/book")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(body)))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("familiar sin tutoría → 403 FORBIDDEN + joinAppointment no llamado")
        void bookAppointment_familyMemberNotOwned_returns403() throws Exception {
            UserAccount clientUser = UserAccount.builder().id(5L).build();
            com.vinda.vinda.model.entity.ClientProfile clientProfile =
                    com.vinda.vinda.model.entity.ClientProfile.builder()
                            .id(50L)
                            .userAccount(clientUser)
                            .build();
            com.vinda.vinda.model.entity.FamilyMember familyMember =
                    com.vinda.vinda.model.entity.FamilyMember.builder()
                            .id(99L)
                            .build();

            when(securityUtils.getCurrentUserId()).thenReturn(5L);
            when(userAccountService.findById(5L)).thenReturn(clientUser);
            when(clientProfileResolver.resolveClientProfile(clientUser)).thenReturn(clientProfile);
            when(familyMemberService.findById(99L)).thenReturn(familyMember);
            // isDependent retorna false → el usuario no es tutor de ese familiar
            when(familyMemberService.isDependent(clientUser, familyMember)).thenReturn(false);

            BookPublicSlotDTO body = BookPublicSlotDTO.builder()
                    .appointmentId(300L)
                    .bookedForFamilyMemberId(99L)
                    .build();

            mockMvc.perform(post("/api/professionals/appointments/book")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(body)))
                    .andExpect(status().isForbidden());

            // joinAppointment NO debe ser llamado si la validación de tutoría falla
            verify(appointmentService, never()).joinAppointment(anyLong(), any(), any(), any());
        }
    }
}
