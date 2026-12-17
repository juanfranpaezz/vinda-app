package com.vinda.vinda.listener;

import com.vinda.vinda.event.AppointmentCreatedEvent;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.service.EmailNotificationService;
import com.vinda.vinda.service.RealTimeNotificationService;
import com.vinda.vinda.service.impl.WaitlistServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * CM1 Bug F1 (CEO 2026-05-23 voto A): tests del branching en handleAppointmentCreated.
 * <p>
 * Verifica que:
 *  - appointment.isManualPendingConfirm()=true → llama sendManualBookingTentative (template separado).
 *  - appointment.isManualPendingConfirm()=false → llama sendAppointmentCreated (legacy).
 * <p>
 * Sin este test, el wire-up del branching no quedaría cubierto: el template test verifica strings
 * en HTML pero NO valida que el listener invoque el método correcto.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AppointmentEventListener — CM1 Bug F1 branching")
class AppointmentEventListenerTest {

    @Mock private EmailNotificationService emailNotificationService;
    @Mock private WaitlistServiceImpl waitlistService;
    @Mock private AppointmentRepository appointmentRepository;
    @Mock private RealTimeNotificationService notificationService;

    @InjectMocks
    private AppointmentEventListener listener;

    private Company company;
    private Appointment appointment;

    @BeforeEach
    void setUp() {
        company = Company.builder()
                .id(100L)
                .name("Laura Psicóloga")
                .build();
    }

    private Appointment buildAppointment(boolean manualPending, AppointmentStatus status) {
        Appointment a = new Appointment();
        a.setId(42L);
        a.setCompany(company);
        a.setStatus(status);
        a.setManualPendingConfirm(manualPending);
        return a;
    }

    @Test
    @DisplayName("CM1 L1: manualPendingConfirm=true → sendManualBookingTentative, NUNCA sendAppointmentCreated")
    void manualPendingTrue_dispatchesTentativeNeverCreated() {
        appointment = buildAppointment(true, AppointmentStatus.PENDING);
        when(appointmentRepository.findById(42L)).thenReturn(Optional.of(appointment));

        listener.handleAppointmentCreated(new AppointmentCreatedEvent(this, appointment));

        // CM1 core: el cliente NUNCA debe recibir "Turno confirmado" cuando manualPending=true
        verify(emailNotificationService).sendManualBookingTentative(appointment);
        verify(emailNotificationService, never()).sendAppointmentCreated(appointment);
    }

    @Test
    @DisplayName("CM1 L2: manualPendingConfirm=false → sendAppointmentCreated, NUNCA sendManualBookingTentative")
    void manualPendingFalse_dispatchesCreatedNeverTentative() {
        appointment = buildAppointment(false, AppointmentStatus.CONFIRMED);
        when(appointmentRepository.findById(42L)).thenReturn(Optional.of(appointment));

        listener.handleAppointmentCreated(new AppointmentCreatedEvent(this, appointment));

        // Flujo legacy estándar: cliente recibe el email "Turno confirmado" como siempre
        verify(emailNotificationService).sendAppointmentCreated(appointment);
        verify(emailNotificationService, never()).sendManualBookingTentative(appointment);
    }

    @Test
    @DisplayName("CM1 L3: manualPendingConfirm=true → también dispatcha sendManualBookingPendingNotification al owner (rama paralela)")
    void manualPendingTrue_alsoNotifiesOwner() {
        // El branching CM1 NO afecta la rama de notificación al owner que ya existía.
        // Ambas notificaciones coexisten: cliente recibe TENTATIVE, owner recibe PENDING NOTIFICATION.
        appointment = buildAppointment(true, AppointmentStatus.PENDING);
        when(appointmentRepository.findById(42L)).thenReturn(Optional.of(appointment));

        listener.handleAppointmentCreated(new AppointmentCreatedEvent(this, appointment));

        verify(emailNotificationService).sendManualBookingTentative(appointment);
        verify(emailNotificationService).sendManualBookingPendingNotification(appointment);
    }
}
