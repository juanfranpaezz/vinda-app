package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.AppointmentClient;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.ScheduleSet;
import com.vinda.vinda.model.enums.PaymentMethod;
import com.vinda.vinda.repository.AppointmentClientRepository;
import com.vinda.vinda.repository.FixedClassEnrollmentRepository;
import com.vinda.vinda.repository.ScheduleSetRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for BookingModeValidationService.
 *
 * Critical: Validates payment method compatibility with ScheduleSet rules.
 * A bug here allows wrong payment type bookings (e.g., booking a fixed-class slot
 * with per-session payment, bypassing the class enrollment flow).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("BookingModeValidationService — Payment Mode Validation")
class BookingModeValidationServiceTest {

    @Mock
    private ScheduleSetRepository scheduleSetRepository;

    @Mock
    private FixedClassEnrollmentRepository enrollmentRepository;

    @Mock
    private AppointmentClientRepository appointmentClientRepository;

    @InjectMocks
    private BookingModeValidationService service;

    private ProfessionalProfile professional;
    private Appointment appointment;
    private ScheduleSet standardOnlyScheduleSet;
    private ScheduleSet membershipOnlyScheduleSet;
    private ScheduleSet fixedClassOnlyScheduleSet;
    private ScheduleSet allModesScheduleSet;

    @BeforeEach
    void setUp() {
        professional = new ProfessionalProfile();
        // Set ID via reflection (Lombok @Builder but no public constructor chain for embedded entities)
        try {
            var field = ProfessionalProfile.class.getDeclaredField("id");
            field.setAccessible(true);
            field.set(professional, 1L);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }

        LocalDate today = LocalDate.now();

        appointment = Appointment.builder()
                .id(100L)
                .professional(professional)
                .date(today)
                .maxCapacity(5)
                .currentParticipants(0)
                .build();

        // ScheduleSet: only normal booking
        standardOnlyScheduleSet = ScheduleSet.builder()
                .id(10L)
                .allowNormalBooking(true)
                .allowMembership(false)
                .allowFixedClass(false)
                .isActive(true)
                .build();

        // ScheduleSet: only membership/credits
        membershipOnlyScheduleSet = ScheduleSet.builder()
                .id(11L)
                .allowNormalBooking(false)
                .allowMembership(true)
                .allowFixedClass(false)
                .isActive(true)
                .build();

        // ScheduleSet: only fixed class
        fixedClassOnlyScheduleSet = ScheduleSet.builder()
                .id(12L)
                .allowNormalBooking(false)
                .allowMembership(false)
                .allowFixedClass(true)
                .isActive(true)
                .build();

        // ScheduleSet: all modes
        allModesScheduleSet = ScheduleSet.builder()
                .id(13L)
                .allowNormalBooking(true)
                .allowMembership(true)
                .allowFixedClass(true)
                .isActive(true)
                .build();
    }

    /**
     * Stubs scheduleSetRepository to return a ScheduleSet that is valid for today.
     */
    private void givenScheduleSet(ScheduleSet ss) {
        when(scheduleSetRepository.findByProfessionalIdAndIsActive(1L, true))
                .thenReturn(List.of(ss));
        // isValidOn returns true for any date when validFrom/validUntil are null
    }

    // ──── Null / no ScheduleSet ────────────────────────────────────────────────

    @Nested
    @DisplayName("No ScheduleSet (backward compatibility)")
    class NoScheduleSet {

        @Test
        @DisplayName("No matching ScheduleSet — any payment method is allowed")
        void noScheduleSet_anyMethodAllowed() {
            when(scheduleSetRepository.findByProfessionalIdAndIsActive(1L, true))
                    .thenReturn(Collections.emptyList());

            assertThatNoException().isThrownBy(() ->
                    service.validateBookingMode(appointment, PaymentMethod.STANDARD));
        }

        @Test
        @DisplayName("Null paymentMethod — skips validation (allowed)")
        void nullPaymentMethod_skipsValidation() {
            assertThatNoException().isThrownBy(() ->
                    service.validateBookingMode(appointment, null));

            verifyNoInteractions(scheduleSetRepository);
        }

        @Test
        @DisplayName("Appointment with null professional — skips validation")
        void nullProfessional_skipsValidation() {
            Appointment noProfAppt = Appointment.builder().id(1L).date(LocalDate.now()).build();

            assertThatNoException().isThrownBy(() ->
                    service.validateBookingMode(noProfAppt, PaymentMethod.STANDARD));

            verifyNoInteractions(scheduleSetRepository);
        }
    }

    // ──── STANDARD payment ─────────────────────────────────────────────────────

    @Nested
    @DisplayName("STANDARD payment (pay per session)")
    class StandardPayment {

        @Test
        @DisplayName("STANDARD allowed in standard-only ScheduleSet — passes")
        void standardAllowed_passes() {
            // standardOnlyScheduleSet has allowFixedClass=false, so validateFixedClassPriority
            // exits immediately without calling enrollmentRepository.
            givenScheduleSet(standardOnlyScheduleSet);

            assertThatNoException().isThrownBy(() ->
                    service.validateBookingMode(appointment, PaymentMethod.STANDARD));
        }

        @Test
        @DisplayName("STANDARD rejected when allowNormalBooking=false — throws BadRequestException")
        void standardRejected_throws() {
            givenScheduleSet(membershipOnlyScheduleSet);

            assertThatThrownBy(() -> service.validateBookingMode(appointment, PaymentMethod.STANDARD))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("no acepta reservas con pago por sesión");
        }
    }

    // ──── CREDIT (membership) payment ─────────────────────────────────────────

    @Nested
    @DisplayName("CREDIT (membership credits) payment")
    class CreditPayment {

        @Test
        @DisplayName("CREDIT allowed in membership-only ScheduleSet — passes")
        void creditAllowed_passes() {
            // membershipOnlyScheduleSet has allowFixedClass=false, so validateFixedClassPriority
            // exits immediately without calling enrollmentRepository.
            givenScheduleSet(membershipOnlyScheduleSet);

            assertThatNoException().isThrownBy(() ->
                    service.validateBookingMode(appointment, PaymentMethod.CREDIT));
        }

        @Test
        @DisplayName("CREDIT rejected when allowMembership=false — throws BadRequestException")
        void creditRejected_throws() {
            givenScheduleSet(standardOnlyScheduleSet);

            assertThatThrownBy(() -> service.validateBookingMode(appointment, PaymentMethod.CREDIT))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("no acepta reservas con créditos de membresía");
        }
    }

    // ──── FIXED_CLASS_MONTHLY payment ─────────────────────────────────────────

    @Nested
    @DisplayName("FIXED_CLASS_MONTHLY payment")
    class FixedClassPayment {

        @Test
        @DisplayName("FIXED_CLASS_MONTHLY allowed in fixed-class-only ScheduleSet — passes")
        void fixedClassAllowed_passes() {
            givenScheduleSet(fixedClassOnlyScheduleSet);

            assertThatNoException().isThrownBy(() ->
                    service.validateBookingMode(appointment, PaymentMethod.FIXED_CLASS_MONTHLY));
        }

        @Test
        @DisplayName("FIXED_CLASS_MONTHLY rejected when allowFixedClass=false — throws")
        void fixedClassRejected_throws() {
            givenScheduleSet(standardOnlyScheduleSet);

            assertThatThrownBy(() -> service.validateBookingMode(appointment, PaymentMethod.FIXED_CLASS_MONTHLY))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("no acepta inscripción a clase fija");
        }
    }

    // ──── Fixed class priority (spot reservation) ─────────────────────────────

    @Nested
    @DisplayName("Fixed class priority — spots reserved for enrolled clients")
    class FixedClassPriority {

        @Test
        @DisplayName("All spots reserved for fixed-class enrollees — blocks STANDARD booking")
        void allSpotsReserved_blocksStandard() {
            givenScheduleSet(allModesScheduleSet);
            // 5 enrollees, capacity 5, 0 already booked as fixed-class = 0 spots for standard
            when(enrollmentRepository.countActiveEnrollmentsOnDate(anyLong(), any()))
                    .thenReturn(5L);
            when(appointmentClientRepository.findByAppointmentId(100L))
                    .thenReturn(Collections.emptyList());

            assertThatThrownBy(() -> service.validateBookingMode(appointment, PaymentMethod.STANDARD))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("lugares reservados para inscriptos a clase fija");
        }

        @Test
        @DisplayName("Partially reserved spots — STANDARD can still book remaining spot")
        void partiallyReserved_allowsStandard() {
            givenScheduleSet(allModesScheduleSet);
            // 3 enrollees, capacity 5, 0 already booked as fixed = 2 spots remain for standard
            when(enrollmentRepository.countActiveEnrollmentsOnDate(anyLong(), any()))
                    .thenReturn(3L);
            when(appointmentClientRepository.findByAppointmentId(100L))
                    .thenReturn(Collections.emptyList());

            assertThatNoException().isThrownBy(() ->
                    service.validateBookingMode(appointment, PaymentMethod.STANDARD));
        }
    }
}
