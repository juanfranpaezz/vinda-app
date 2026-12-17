package com.vinda.vinda.service.validator;

import com.vinda.vinda.exception.AppointmentOverlapException;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.service.AvailabilityService;
import com.vinda.vinda.service.StrikeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * PREV-05: Tests para validar que validateNoOverlap usa pessimistic lock
 * (findByProfessionalAndDateBetweenForUpdate) para prevenir race conditions
 * en booking simultáneo del mismo slot.
 */
@ExtendWith(MockitoExtension.class)
class AppointmentValidatorOverlapTest {

    @Mock
    private AppointmentRepository appointmentRepository;

    @Mock
    private AvailabilityService availabilityService;

    @Mock
    private ScheduleValidator scheduleValidator;

    @Mock
    private StrikeService strikeService;

    @InjectMocks
    private AppointmentValidator validator;

    private ProfessionalProfile professional;
    private LocalDateTime slotStart;
    private LocalDateTime slotEnd;

    @BeforeEach
    void setUp() {
        professional = new ProfessionalProfile();
        slotStart = LocalDateTime.of(LocalDate.now().plusDays(1), LocalTime.of(10, 0));
        slotEnd = LocalDateTime.of(LocalDate.now().plusDays(1), LocalTime.of(11, 0));
    }

    // ── PREV-05: Pessimistic lock is used ────────────────────────────────────

    @Test
    @DisplayName("PREV-05: validateNoOverlap debe usar findByProfessionalAndDateBetweenForUpdate (pessimistic lock)")
    void validateNoOverlap_usesPessimisticLockQuery() {
        when(appointmentRepository.findByProfessionalAndDateBetweenForUpdate(
                eq(professional), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(List.of());

        validator.validateNoOverlap(professional, slotStart, slotEnd, null);

        // Verify the locking query was called, NOT the non-locking one
        verify(appointmentRepository).findByProfessionalAndDateBetweenForUpdate(
                eq(professional), any(LocalDate.class), any(LocalDate.class));
        verify(appointmentRepository, never()).findByProfessionalAndDateBetween(
                any(), any(), any());
    }

    @Test
    @DisplayName("PREV-05: slot libre — no debe lanzar excepción")
    void validateNoOverlap_noConflict_passes() {
        when(appointmentRepository.findByProfessionalAndDateBetweenForUpdate(
                any(), any(), any()))
                .thenReturn(List.of());

        assertThatNoException()
                .isThrownBy(() -> validator.validateNoOverlap(professional, slotStart, slotEnd, null));
    }

    @Test
    @DisplayName("PREV-05: slot solapado con turno confirmado — debe lanzar AppointmentOverlapException")
    void validateNoOverlap_overlappingConfirmed_throws() {
        Appointment existing = buildAppointment(
                slotStart.minusMinutes(30), slotEnd.plusMinutes(30),
                AppointmentStatus.CONFIRMED, null);

        when(appointmentRepository.findByProfessionalAndDateBetweenForUpdate(
                any(), any(), any()))
                .thenReturn(List.of(existing));

        assertThatThrownBy(() -> validator.validateNoOverlap(professional, slotStart, slotEnd, null))
                .isInstanceOf(AppointmentOverlapException.class);
    }

    @Test
    @DisplayName("PREV-05: turno cancelado en mismo slot — no debe lanzar excepción")
    void validateNoOverlap_cancelledAppointment_ignored() {
        Appointment cancelled = buildAppointment(
                slotStart, slotEnd,
                AppointmentStatus.CANCELLED, null);

        when(appointmentRepository.findByProfessionalAndDateBetweenForUpdate(
                any(), any(), any()))
                .thenReturn(List.of(cancelled));

        assertThatNoException()
                .isThrownBy(() -> validator.validateNoOverlap(professional, slotStart, slotEnd, null));
    }

    @Test
    @DisplayName("PREV-05: exclusión por ID — no debe solapar consigo mismo (rescheduling)")
    void validateNoOverlap_excludesOwnId_forRescheduling() {
        Appointment selfAppointment = buildAppointment(slotStart, slotEnd, AppointmentStatus.CONFIRMED, 42L);

        when(appointmentRepository.findByProfessionalAndDateBetweenForUpdate(
                any(), any(), any()))
                .thenReturn(List.of(selfAppointment));

        // Should NOT throw: the appointment is excluded by its own ID
        assertThatNoException()
                .isThrownBy(() -> validator.validateNoOverlap(professional, slotStart, slotEnd, 42L));
    }

    @Test
    @DisplayName("PREV-05: validateNoOverlapWithBuffer también usa pessimistic lock")
    void validateNoOverlapWithBuffer_usesPessimisticLockQuery() {
        when(appointmentRepository.findByProfessionalAndDateBetweenForUpdate(
                eq(professional), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(List.of());

        validator.validateNoOverlapWithBuffer(professional, slotStart, slotEnd, null, 15);

        verify(appointmentRepository).findByProfessionalAndDateBetweenForUpdate(
                eq(professional), any(LocalDate.class), any(LocalDate.class));
        verify(appointmentRepository, never()).findByProfessionalAndDateBetween(
                any(), any(), any());
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private Appointment buildAppointment(LocalDateTime start, LocalDateTime end,
                                          AppointmentStatus status, Long id) {
        Appointment appt = new Appointment();
        appt.setId(id);
        appt.setDate(start.toLocalDate());
        appt.setStartTime(start.toLocalTime());
        appt.setEndTime(end.toLocalTime());
        appt.setStatus(status);
        appt.setIsActive(true);
        return appt;
    }
}
