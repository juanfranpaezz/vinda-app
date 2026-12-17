package com.vinda.vinda.service;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.absence.AbsenceResponseDTO;
import com.vinda.vinda.model.dto.absence.CreateAbsenceRequestDTO;
import com.vinda.vinda.model.dto.absence.DayPatternDTO;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.*;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.ProfessionalAbsenceRepository;
import com.vinda.vinda.repository.ProfessionalSubstitutionRepository;
import com.vinda.vinda.repository.StrikePolicyRepository;
import com.vinda.vinda.repository.UserRoleAssignmentRepository;
import com.vinda.vinda.service.impl.ProfessionalAbsenceServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.mockito.Mockito.lenient;

@ExtendWith(MockitoExtension.class)
@DisplayName("ProfessionalAbsenceService — Rediseño #23")
class ProfessionalAbsenceServiceTest {

    @Mock private ProfessionalAbsenceRepository absenceRepository;
    @Mock private AppointmentRepository appointmentRepository;
    @Mock private RealTimeNotificationService realTimeNotificationService;
    @Mock private StrikePolicyRepository strikePolicyRepository;
    @Mock private UserRoleAssignmentRepository userRoleAssignmentRepository;
    @Mock private ProfessionalSubstitutionRepository substitutionRepository;
    @Mock private com.vinda.vinda.repository.AppointmentClientRepository appointmentClientRepository;
    @Mock private com.vinda.vinda.service.impl.CreditServiceImpl creditService;

    @InjectMocks
    private ProfessionalAbsenceServiceImpl service;

    private ProfessionalProfile professional;
    private Company company;
    private UserAccount profUser;
    private UserAccount ownerUser;
    private LocalDate futureStart;
    private LocalDate futureEnd;

    @BeforeEach
    void setUp() {
        profUser = UserAccount.builder().id(1L).email("prof@test.com").build();
        ownerUser = UserAccount.builder().id(2L).email("owner@test.com").build();
        professional = ProfessionalProfile.builder().id(10L).fullName("Dr. Test").userAccount(profUser).build();
        company = Company.builder().id(100L).name("Test Company").build();
        lenient().when(userRoleAssignmentRepository.findByCompany(any())).thenReturn(List.of());
        lenient().when(substitutionRepository.findActiveSubstitutionForDate(anyLong(), any())).thenReturn(Optional.empty());
        futureStart = LocalDate.now().plusDays(5);
        futureEnd = LocalDate.now().plusDays(10);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // requestAbsence
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("requestAbsence — profesional solicita ausencia")
    class RequestAbsence {

        @Test
        @DisplayName("Crea ausencia en estado REQUESTED")
        void createsInRequestedStatus() {
            mockNoOverlap();
            mockSave();

            CreateAbsenceRequestDTO dto = fullDayDto();
            AbsenceResponseDTO result = service.requestAbsence(professional, company, dto, profUser);

            assertNotNull(result);
            assertEquals(AbsenceStatus.REQUESTED, result.getStatus());
            assertEquals(AbsenceType.FULL_DAY, result.getAbsenceType());
            assertEquals(futureStart, result.getStartDate());
            assertEquals(futureEnd, result.getEndDate());
        }

        @Test
        @DisplayName("Rechaza fechas pasadas")
        void rejectsPastDates() {
            CreateAbsenceRequestDTO dto = fullDayDto();
            dto.setStartDate(LocalDate.now().minusDays(1));

            assertThrows(IllegalArgumentException.class,
                    () -> service.requestAbsence(professional, company, dto, profUser));
        }

        @Test
        @DisplayName("Rechaza endDate antes de startDate")
        void rejectsEndBeforeStart() {
            CreateAbsenceRequestDTO dto = fullDayDto();
            dto.setEndDate(futureStart.minusDays(1));

            assertThrows(IllegalArgumentException.class,
                    () -> service.requestAbsence(professional, company, dto, profUser));
        }

        @Test
        @DisplayName("Rechaza si hay solapamiento con ausencia existente")
        void rejectsOverlap() {
            ProfessionalAbsence existing = ProfessionalAbsence.builder()
                    .id(99L).professional(professional).company(company)
                    .startDate(futureStart.minusDays(2)).endDate(futureStart.plusDays(2))
                    .status(AbsenceStatus.APPROVED).build();
            when(absenceRepository.findOverlappingAbsences(professional, company, futureStart, futureEnd))
                    .thenReturn(List.of(existing));

            assertThrows(IllegalStateException.class,
                    () -> service.requestAbsence(professional, company, fullDayDto(), profUser));
        }

        @Test
        @DisplayName("Permite fecha de hoy (mismo día)")
        void allowsToday() {
            CreateAbsenceRequestDTO dto = fullDayDto();
            dto.setStartDate(LocalDate.now());
            dto.setEndDate(LocalDate.now().plusDays(1));

            mockNoOverlap();
            mockSave();

            AbsenceResponseDTO result = service.requestAbsence(professional, company, dto, profUser);
            assertNotNull(result);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // registerDirectAbsence
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("registerDirectAbsence — owner registra directamente")
    class RegisterDirect {

        @Test
        @DisplayName("Crea ausencia directamente en APPROVED")
        void createsInApprovedStatus() {
            mockNoOverlap();
            mockSave();
            mockNoAvailableSlots();

            AbsenceResponseDTO result = service.registerDirectAbsence(
                    professional, company, fullDayDto(), ownerUser);

            assertNotNull(result);
            assertEquals(AbsenceStatus.APPROVED, result.getStatus());
        }

        @Test
        @DisplayName("Ejecuta consecuencias al aprobar (cancela slots vacíos)")
        void executesConsequences() {
            mockNoOverlap();
            mockSave();

            Appointment emptySlot = buildSlot(1L, AppointmentStatus.AVAILABLE, 0);
            when(appointmentRepository.findByProfessionalAndDateBetweenAndStatus(
                    professional, futureStart, futureEnd, AppointmentStatus.AVAILABLE))
                    .thenReturn(List.of(emptySlot));

            service.registerDirectAbsence(professional, company, fullDayDto(), ownerUser);

            verify(appointmentRepository).save(argThat(apt ->
                    apt.getStatus() == AppointmentStatus.CANCELLED));
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // approveAbsence / rejectAbsence
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("approveAbsence / rejectAbsence")
    class ApproveReject {

        @Test
        @DisplayName("Aprobar cambia status a APPROVED")
        void approveChangesStatus() {
            ProfessionalAbsence requested = buildRequestedAbsence();
            when(absenceRepository.findById(1L)).thenReturn(Optional.of(requested));
            when(absenceRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
            mockNoAvailableSlots();

            AbsenceResponseDTO result = service.approveAbsence(1L, company, ownerUser);

            assertEquals(AbsenceStatus.APPROVED, result.getStatus());
            assertNotNull(result.getResolvedAt());
        }

        @Test
        @DisplayName("Aprobar una ausencia no-REQUESTED falla")
        void approveNonRequestedFails() {
            ProfessionalAbsence approved = buildRequestedAbsence();
            approved.setStatus(AbsenceStatus.APPROVED);
            when(absenceRepository.findById(1L)).thenReturn(Optional.of(approved));

            assertThrows(IllegalStateException.class,
                    () -> service.approveAbsence(1L, company, ownerUser));
        }

        @Test
        @DisplayName("Rechazar cambia status a REJECTED con motivo")
        void rejectChangesStatus() {
            ProfessionalAbsence requested = buildRequestedAbsence();
            when(absenceRepository.findById(1L)).thenReturn(Optional.of(requested));
            when(absenceRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            AbsenceResponseDTO result = service.rejectAbsence(1L, company, "No hay cobertura", ownerUser);

            assertEquals(AbsenceStatus.REJECTED, result.getStatus());
            assertEquals("No hay cobertura", result.getRejectionReason());
        }

        @Test
        @DisplayName("Rechazar una ausencia no-REQUESTED falla")
        void rejectNonRequestedFails() {
            ProfessionalAbsence cancelled = buildRequestedAbsence();
            cancelled.setStatus(AbsenceStatus.CANCELLED);
            when(absenceRepository.findById(1L)).thenReturn(Optional.of(cancelled));

            assertThrows(IllegalStateException.class,
                    () -> service.rejectAbsence(1L, company, "motivo", ownerUser));
        }

        @Test
        @DisplayName("Aprobar ausencia inexistente lanza EntityNotFoundException")
        void approveNonExistent() {
            when(absenceRepository.findById(999L)).thenReturn(Optional.empty());

            assertThrows(EntityNotFoundException.class,
                    () -> service.approveAbsence(999L, company, ownerUser));
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // cancelAbsence
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("cancelAbsence")
    class CancelAbsence {

        @Test
        @DisplayName("Profesional cancela su propia ausencia REQUESTED")
        void professionalCancelsOwnRequested() {
            ProfessionalAbsence requested = buildRequestedAbsence();
            when(absenceRepository.findById(1L)).thenReturn(Optional.of(requested));
            when(absenceRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            AbsenceResponseDTO result = service.cancelAbsence(1L, professional);

            assertEquals(AbsenceStatus.CANCELLED, result.getStatus());
        }

        @Test
        @DisplayName("Profesional no puede cancelar ausencia de otro profesional")
        void cannotCancelOthersProfessional() {
            ProfessionalAbsence requested = buildRequestedAbsence();
            ProfessionalProfile otherProf = ProfessionalProfile.builder().id(99L).build();
            when(absenceRepository.findById(1L)).thenReturn(Optional.of(requested));

            assertThrows(SecurityException.class,
                    () -> service.cancelAbsence(1L, otherProf));
        }

        @Test
        @DisplayName("No se puede cancelar una ausencia ya REJECTED")
        void cannotCancelRejected() {
            ProfessionalAbsence rejected = buildRequestedAbsence();
            rejected.setStatus(AbsenceStatus.REJECTED);
            when(absenceRepository.findById(1L)).thenReturn(Optional.of(rejected));

            assertThrows(IllegalStateException.class,
                    () -> service.cancelAbsence(1L, professional));
        }

        @Test
        @DisplayName("Owner cancela ausencia de cualquier profesional")
        void ownerCancelsAny() {
            ProfessionalAbsence approved = buildRequestedAbsence();
            approved.setStatus(AbsenceStatus.APPROVED);
            when(absenceRepository.findById(1L)).thenReturn(Optional.of(approved));
            when(absenceRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            AbsenceResponseDTO result = service.cancelAbsenceAsOwner(1L, company, ownerUser);

            assertEquals(AbsenceStatus.CANCELLED, result.getStatus());
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // isAbsentOn / isAbsentAt — ausencia parcial
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("isAbsentOn / isAbsentAt — ausencias parciales")
    class PartialAbsence {

        @Test
        @DisplayName("FULL_DAY → isAbsentOn retorna true")
        void fullDayAbsentOnDate() {
            ProfessionalAbsence fullDay = ProfessionalAbsence.builder()
                    .id(1L).professional(professional)
                    .absenceType(AbsenceType.FULL_DAY)
                    .status(AbsenceStatus.APPROVED)
                    .startDate(futureStart).endDate(futureEnd)
                    .dayPatterns(new ArrayList<>())
                    .build();
            when(absenceRepository.findApprovedAbsencesOn(professional, futureStart))
                    .thenReturn(List.of(fullDay));

            assertTrue(service.isAbsentOn(professional, futureStart));
        }

        @Test
        @DisplayName("FULL_DAY → isAbsentAt retorna true para cualquier hora")
        void fullDayAbsentAtAnyTime() {
            ProfessionalAbsence fullDay = ProfessionalAbsence.builder()
                    .id(1L).professional(professional)
                    .absenceType(AbsenceType.FULL_DAY)
                    .status(AbsenceStatus.APPROVED)
                    .startDate(futureStart).endDate(futureEnd)
                    .dayPatterns(new ArrayList<>())
                    .build();
            when(absenceRepository.findApprovedAbsencesOn(professional, futureStart))
                    .thenReturn(List.of(fullDay));

            assertTrue(service.isAbsentAt(professional, futureStart, LocalTime.of(9, 0)));
            assertTrue(service.isAbsentAt(professional, futureStart, LocalTime.of(18, 0)));
        }

        @Test
        @DisplayName("TIME_RANGE tarde → ausente a las 15:00 pero no a las 9:00")
        void timeRangeAfternoonOnly() {
            // Ausencia: lunes a viernes solo de 14:00 a 20:00
            // futureStart es +5 days; determinamos su día de la semana
            Weekday dow = Weekday.fromValue(futureStart.getDayOfWeek().getValue());

            AbsenceDayPattern afternoonPattern = AbsenceDayPattern.builder()
                    .dayOfWeek(dow).allDay(false)
                    .startTime(LocalTime.of(14, 0)).endTime(LocalTime.of(20, 0))
                    .build();

            ProfessionalAbsence partial = ProfessionalAbsence.builder()
                    .id(2L).professional(professional)
                    .absenceType(AbsenceType.TIME_RANGE)
                    .status(AbsenceStatus.APPROVED)
                    .startDate(futureStart).endDate(futureEnd)
                    .dayPatterns(List.of(afternoonPattern))
                    .build();

            when(absenceRepository.findApprovedAbsencesOn(professional, futureStart))
                    .thenReturn(List.of(partial));

            assertTrue(service.isAbsentAt(professional, futureStart, LocalTime.of(15, 0)));
            assertFalse(service.isAbsentAt(professional, futureStart, LocalTime.of(9, 0)));
        }

        @Test
        @DisplayName("TIME_RANGE allDay para un día → isAbsentOn retorna true")
        void timeRangeAllDayForSpecificDay() {
            Weekday dow = Weekday.fromValue(futureStart.getDayOfWeek().getValue());

            AbsenceDayPattern allDayPattern = AbsenceDayPattern.builder()
                    .dayOfWeek(dow).allDay(true).build();

            ProfessionalAbsence partial = ProfessionalAbsence.builder()
                    .id(3L).professional(professional)
                    .absenceType(AbsenceType.TIME_RANGE)
                    .status(AbsenceStatus.APPROVED)
                    .startDate(futureStart).endDate(futureEnd)
                    .dayPatterns(List.of(allDayPattern))
                    .build();

            when(absenceRepository.findApprovedAbsencesOn(professional, futureStart))
                    .thenReturn(List.of(partial));

            assertTrue(service.isAbsentOn(professional, futureStart));
        }

        @Test
        @DisplayName("Sin ausencias → no está ausente")
        void noAbsences() {
            when(absenceRepository.findApprovedAbsencesOn(professional, futureStart))
                    .thenReturn(List.of());

            assertFalse(service.isAbsentOn(professional, futureStart));
            assertFalse(service.isAbsentAt(professional, futureStart, LocalTime.of(10, 0)));
        }

        @Test
        @DisplayName("TIME_RANGE sin patrón para ese día → no ausente")
        void timeRangeNoPatternsForDay() {
            // Patrón es para MONDAY pero preguntamos por un día diferente
            AbsenceDayPattern mondayPattern = AbsenceDayPattern.builder()
                    .dayOfWeek(Weekday.MONDAY).allDay(true).build();

            ProfessionalAbsence partial = ProfessionalAbsence.builder()
                    .id(4L).professional(professional)
                    .absenceType(AbsenceType.TIME_RANGE)
                    .status(AbsenceStatus.APPROVED)
                    .startDate(futureStart).endDate(futureEnd)
                    .dayPatterns(List.of(mondayPattern))
                    .build();

            // Buscar un día que NO sea lunes
            LocalDate nonMonday = futureStart;
            while (nonMonday.getDayOfWeek().getValue() == 1) {
                nonMonday = nonMonday.plusDays(1);
            }
            when(absenceRepository.findApprovedAbsencesOn(professional, nonMonday))
                    .thenReturn(List.of(partial));

            assertFalse(service.isAbsentAt(professional, nonMonday, LocalTime.of(10, 0)));
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Validación de ausencia parcial (DTO)
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Validaciones de ausencia parcial (TIME_RANGE)")
    class PartialValidation {

        @Test
        @DisplayName("TIME_RANGE sin patrones → rechazado")
        void timeRangeWithoutPatterns() {
            CreateAbsenceRequestDTO dto = CreateAbsenceRequestDTO.builder()
                    .startDate(futureStart).endDate(futureEnd)
                    .absenceType(AbsenceType.TIME_RANGE)
                    .dayPatterns(null)
                    .build();

            assertThrows(IllegalArgumentException.class,
                    () -> service.requestAbsence(professional, company, dto, profUser));
        }

        @Test
        @DisplayName("TIME_RANGE con lista vacía de patrones → rechazado")
        void timeRangeEmptyPatterns() {
            CreateAbsenceRequestDTO dto = CreateAbsenceRequestDTO.builder()
                    .startDate(futureStart).endDate(futureEnd)
                    .absenceType(AbsenceType.TIME_RANGE)
                    .dayPatterns(List.of())
                    .build();

            assertThrows(IllegalArgumentException.class,
                    () -> service.requestAbsence(professional, company, dto, profUser));
        }

        @Test
        @DisplayName("TIME_RANGE con patrón horario sin startTime → rechazado")
        void timeRangeMissingStartTime() {
            DayPatternDTO pattern = DayPatternDTO.builder()
                    .dayOfWeek(Weekday.MONDAY).allDay(false)
                    .endTime(LocalTime.of(18, 0))
                    .build();

            CreateAbsenceRequestDTO dto = CreateAbsenceRequestDTO.builder()
                    .startDate(futureStart).endDate(futureEnd)
                    .absenceType(AbsenceType.TIME_RANGE)
                    .dayPatterns(List.of(pattern))
                    .build();

            assertThrows(IllegalArgumentException.class,
                    () -> service.requestAbsence(professional, company, dto, profUser));
        }

        @Test
        @DisplayName("TIME_RANGE con endTime antes de startTime → rechazado")
        void timeRangeEndBeforeStart() {
            DayPatternDTO pattern = DayPatternDTO.builder()
                    .dayOfWeek(Weekday.MONDAY).allDay(false)
                    .startTime(LocalTime.of(18, 0)).endTime(LocalTime.of(14, 0))
                    .build();

            CreateAbsenceRequestDTO dto = CreateAbsenceRequestDTO.builder()
                    .startDate(futureStart).endDate(futureEnd)
                    .absenceType(AbsenceType.TIME_RANGE)
                    .dayPatterns(List.of(pattern))
                    .build();

            assertThrows(IllegalArgumentException.class,
                    () -> service.requestAbsence(professional, company, dto, profUser));
        }

        @Test
        @DisplayName("TIME_RANGE con patrón allDay válido → aceptado")
        void timeRangeAllDayValid() {
            DayPatternDTO pattern = DayPatternDTO.builder()
                    .dayOfWeek(Weekday.FRIDAY).allDay(true).build();

            CreateAbsenceRequestDTO dto = CreateAbsenceRequestDTO.builder()
                    .startDate(futureStart).endDate(futureEnd)
                    .absenceType(AbsenceType.TIME_RANGE)
                    .dayPatterns(List.of(pattern))
                    .build();

            mockNoOverlap();
            mockSave();

            AbsenceResponseDTO result = service.requestAbsence(professional, company, dto, profUser);
            assertNotNull(result);
            assertEquals(AbsenceType.TIME_RANGE, result.getAbsenceType());
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Helpers
    // ─────────────────────────────────────────────────────────────────────────

    private CreateAbsenceRequestDTO fullDayDto() {
        return CreateAbsenceRequestDTO.builder()
                .startDate(futureStart)
                .endDate(futureEnd)
                .absenceType(AbsenceType.FULL_DAY)
                .reason("Vacaciones")
                .build();
    }

    private ProfessionalAbsence buildRequestedAbsence() {
        return ProfessionalAbsence.builder()
                .id(1L).professional(professional).company(company)
                .startDate(futureStart).endDate(futureEnd)
                .absenceType(AbsenceType.FULL_DAY)
                .status(AbsenceStatus.REQUESTED)
                .createdBy(profUser)
                .dayPatterns(new ArrayList<>())
                .build();
    }

    private Appointment buildSlot(Long id, AppointmentStatus status, int participants) {
        return Appointment.builder()
                .id(id).date(futureStart)
                .startTime(LocalTime.of(10, 0)).endTime(LocalTime.of(11, 0))
                .status(status).maxCapacity(5).currentParticipants(participants)
                .professional(professional)
                .build();
    }

    private void mockNoOverlap() {
        when(absenceRepository.findOverlappingAbsences(any(), any(), any(), any()))
                .thenReturn(List.of());
    }

    private void mockSave() {
        when(absenceRepository.save(any(ProfessionalAbsence.class)))
                .thenAnswer(inv -> {
                    ProfessionalAbsence a = inv.getArgument(0);
                    if (a.getId() == null) a.setId(1L);
                    return a;
                });
    }

    private void mockNoAvailableSlots() {
        when(appointmentRepository.findByProfessionalAndDateBetweenAndStatus(
                any(), any(), any(), eq(AppointmentStatus.AVAILABLE)))
                .thenReturn(List.of());
    }
}
