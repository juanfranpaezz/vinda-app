package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.dto.schedule.AvailableSlotDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.ProfessionalSchedule;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.ScheduleSource;
import com.vinda.vinda.model.enums.Weekday;
import com.vinda.vinda.repository.*;
import com.vinda.vinda.service.DynamicSlotsService;
import com.vinda.vinda.service.GoogleCalendarService;
import com.vinda.vinda.service.ProfessionalAbsenceService;
import com.vinda.vinda.service.schedule.ScheduleExceptionRecurrenceHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * H5 regression test (2026-05-30):
 *
 * <p>GET /professionals/{id}/availability/slots devolvía [] cuando el profesional
 * tenía appointments con status AVAILABLE en la misma franja horaria de su horario base.
 * La causa: {@code getAvailableSlots} usaba {@code ALL_ACTIVE_STATUSES} (que incluye AVAILABLE)
 * como conjunto de estados bloqueantes → los appointments AVAILABLE se restaban del horario →
 * resultado final siempre [].
 *
 * <p>El fix cambia el método público {@code getAvailableSlots} (usado por {@code /slots})
 * para usar {@code SCHEDULE_BASED_STATUSES} = {CONFIRMED, PENDING_APPROVAL} — excluye
 * AVAILABLE porque los slots pre-generados como AVAILABLE son para que el cliente los
 * reserve (no son "tiempo ocupado").
 *
 * <p>Casos cubiertos:
 * <ul>
 *   <li>Profesional con horario 9-11 y 1 appointment AVAILABLE 9-10 → /slots devuelve 9-10 y 10-11</li>
 *   <li>Profesional con horario 9-11 y 1 appointment CONFIRMED 9-10 → /slots devuelve solo 10-11</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
// LENIENT: el setUp() stub del exceptionRepository y gcalTokenRepository se usa en todos los tests
// pero el de serviceScheduleRuleRepository no se usa cuando scheduleRepository devuelve lista vacía
// (buildAvailableRanges hace early return antes de llegar a applyServiceScheduleRules).
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("H5 — getAvailableSlots: appointments AVAILABLE no deben bloquear slots del horario")
class AvailabilitySlotsStatusFilterTest {

    @Mock private ProfessionalScheduleRepository scheduleRepository;
    @Mock private ScheduleExceptionRepository exceptionRepository;
    @Mock private AppointmentRepository appointmentRepository;
    @Mock private ProfessionalAbsenceService professionalAbsenceService;
    @Mock private GoogleCalendarService googleCalendarService;
    @Mock private GoogleCalendarTokenRepository googleCalendarTokenRepository;
    @Mock private ServiceScheduleRuleRepository serviceScheduleRuleRepository;
    @Mock private ProfessionalServiceRepository professionalServiceRepository;
    @Mock private DynamicSlotsService dynamicSlotsService;

    @InjectMocks
    private AvailabilityServiceImpl availabilityService;

    private ProfessionalProfile professional;

    // Martes 2026-06-02 (control fijo para que el Weekday sea determinístico)
    // java.time: DayOfWeek.TUESDAY → value=2 → Weekday.fromDayNumber(2) → Weekday.TUESDAY
    private static final LocalDate TEST_DATE = LocalDate.of(2026, 6, 2);
    private static final Weekday TEST_WEEKDAY = Weekday.TUESDAY;

    @BeforeEach
    void setUp() {
        professional = ProfessionalProfile.builder()
                .id(1L)
                .fullName("Dr. Test")
                .build();

        // Feature flag granular-dynamic-slots habilitado (default true)
        ReflectionTestUtils.setField(availabilityService, "granularDynamicSlotsEnabled", true);

        // Sin excepciones de horario por defecto
        when(exceptionRepository.findApplicableOnDate(eq(professional), eq(TEST_DATE)))
                .thenReturn(Collections.emptyList());

        // Sin ausencias
        when(professionalAbsenceService.getAbsenceBlockedRanges(eq(professional), eq(TEST_DATE)))
                .thenReturn(Collections.emptyList());

        // Sin GCal tokens → fast path (sin GCal subtraction)
        when(googleCalendarTokenRepository.findAllByProfessional_Id(professional.getId()))
                .thenReturn(Collections.emptyList());
    }

    /**
     * H5 core regression case:
     *
     * Horario base 9:00-11:00. Hay 1 appointment AVAILABLE de 9:00-10:00.
     * Con ALL_ACTIVE_STATUSES (bug): el AVAILABLE bloqueaba → slots [] (solo 10:00-11:00)
     * Con SCHEDULE_BASED_STATUSES (fix): el AVAILABLE NO bloquea → slots [9:00-10:00, 10:00-11:00]
     *
     * slotMinutes = 60 → genera slots de 1h exacto.
     */
    @Test
    @DisplayName("H5: appointment AVAILABLE en el horario base NO bloquea slots en /slots")
    void getAvailableSlots_withAvailableAppointment_slotsNotBlocked() {
        // Horario base: martes 9:00 - 11:00
        ProfessionalSchedule schedule = buildSchedule(LocalTime.of(9, 0), LocalTime.of(11, 0), TEST_WEEKDAY);
        when(scheduleRepository.findByProfessionalAndWeekdayAndIsActive(professional, TEST_WEEKDAY, true))
                .thenReturn(List.of(schedule));

        // Appointment AVAILABLE en 9:00-10:00 — NO debe bloquear en /slots
        Appointment availableApt = buildAppointment(
                LocalTime.of(9, 0), LocalTime.of(10, 0), AppointmentStatus.AVAILABLE);
        when(appointmentRepository.findByProfessionalAndDate(professional, TEST_DATE))
                .thenReturn(List.of(availableApt));

        // serviceScheduleRuleRepository: ninguna regla activa → backward compat (sin filtro)
        when(serviceScheduleRuleRepository.existsByProfessionalService_IdAndActiveTrue(any()))
                .thenReturn(false);

        // When
        List<AvailableSlotDTO> slots = availabilityService.getAvailableSlots(professional, TEST_DATE, 60);

        // Then: los 2 slots del horario 9-11 deben estar presentes
        // (AVAILABLE no bloquea → H5 fix activo)
        assertThat(slots).hasSize(2);
        assertThat(slots.get(0).getStartTime()).isEqualTo(LocalTime.of(9, 0));
        assertThat(slots.get(1).getStartTime()).isEqualTo(LocalTime.of(10, 0));
    }

    /**
     * Verifica que CONFIRMED sí bloquea (comportamiento siempre correcto).
     * Horario 9:00-11:00 + CONFIRMED 9:00-10:00 → solo el slot 10:00-11:00.
     */
    @Test
    @DisplayName("Appointment CONFIRMED sí bloquea (comportamiento esperado)")
    void getAvailableSlots_withConfirmedAppointment_blocksSlot() {
        // Horario base: martes 9:00-11:00
        ProfessionalSchedule schedule = buildSchedule(LocalTime.of(9, 0), LocalTime.of(11, 0), TEST_WEEKDAY);
        when(scheduleRepository.findByProfessionalAndWeekdayAndIsActive(professional, TEST_WEEKDAY, true))
                .thenReturn(List.of(schedule));

        // Appointment CONFIRMED en 9:00-10:00 — DEBE bloquear
        Appointment confirmedApt = buildAppointment(
                LocalTime.of(9, 0), LocalTime.of(10, 0), AppointmentStatus.CONFIRMED);
        when(appointmentRepository.findByProfessionalAndDate(professional, TEST_DATE))
                .thenReturn(List.of(confirmedApt));

        when(serviceScheduleRuleRepository.existsByProfessionalService_IdAndActiveTrue(any()))
                .thenReturn(false);

        // When
        List<AvailableSlotDTO> slots = availabilityService.getAvailableSlots(professional, TEST_DATE, 60);

        // Then: solo el slot 10:00-11:00 (CONFIRMED bloquea el 9:00-10:00)
        assertThat(slots).hasSize(1);
        assertThat(slots.get(0).getStartTime()).isEqualTo(LocalTime.of(10, 0));
    }

    /**
     * Verifica que PENDING_APPROVAL sí bloquea.
     */
    @Test
    @DisplayName("Appointment PENDING_APPROVAL sí bloquea (comportamiento esperado)")
    void getAvailableSlots_withPendingApprovalAppointment_blocksSlot() {
        ProfessionalSchedule schedule = buildSchedule(LocalTime.of(9, 0), LocalTime.of(11, 0), TEST_WEEKDAY);
        when(scheduleRepository.findByProfessionalAndWeekdayAndIsActive(professional, TEST_WEEKDAY, true))
                .thenReturn(List.of(schedule));

        Appointment pendingApt = buildAppointment(
                LocalTime.of(9, 0), LocalTime.of(10, 0), AppointmentStatus.PENDING_APPROVAL);
        when(appointmentRepository.findByProfessionalAndDate(professional, TEST_DATE))
                .thenReturn(List.of(pendingApt));

        when(serviceScheduleRuleRepository.existsByProfessionalService_IdAndActiveTrue(any()))
                .thenReturn(false);

        List<AvailableSlotDTO> slots = availabilityService.getAvailableSlots(professional, TEST_DATE, 60);

        assertThat(slots).hasSize(1);
        assertThat(slots.get(0).getStartTime()).isEqualTo(LocalTime.of(10, 0));
    }

    /**
     * Sin schedule base → slots siempre [] (comportamiento base, no relacionado a H5).
     */
    @Test
    @DisplayName("Sin horario base → slots [] (base invariant, independent of H5 fix)")
    void getAvailableSlots_noSchedule_returnsEmpty() {
        when(scheduleRepository.findByProfessionalAndWeekdayAndIsActive(professional, TEST_WEEKDAY, true))
                .thenReturn(Collections.emptyList());

        List<AvailableSlotDTO> slots = availabilityService.getAvailableSlots(professional, TEST_DATE, 60);

        assertThat(slots).isEmpty();
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private ProfessionalSchedule buildSchedule(LocalTime start, LocalTime end, Weekday weekday) {
        return ProfessionalSchedule.builder()
                .professional(professional)
                .weekday(weekday)
                .startTime(start)
                .endTime(end)
                .isActive(true)
                .source(ScheduleSource.MANUAL)
                .isEditable(true)
                .build();
    }

    private Appointment buildAppointment(LocalTime start, LocalTime end, AppointmentStatus status) {
        return Appointment.builder()
                .startTime(start)
                .endTime(end)
                .status(status)
                .date(TEST_DATE)
                .professional(professional)
                .build();
    }
}
