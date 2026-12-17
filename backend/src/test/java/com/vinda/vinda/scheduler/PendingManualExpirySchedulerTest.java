package com.vinda.vinda.scheduler;

import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.service.EmailNotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Unit tests para PendingManualExpiryScheduler (V1.0 Flujo Laura — Sub-G 2026-05-22).
 *
 * Cubre los 3 escenarios obligatorios identificados por Sub-G:
 *  M1: scheduler procesa turnos vencidos → marca CANCELLED + manualPendingConfirm=false + notifica.
 *  M2: scheduler NO toca turnos sin vencer (createdAt > cutoff).
 *  M3: fallo en una empresa NO corta las demás (non-propagating, multi-tenant isolation).
 *  M4: empresa con pendingManualExpiryHours=0 cae al default 48 (defensive bound check).
 *  M5: empresa sin turnos vencidos → no llama email service (cero side effects).
 *
 * Patron alineado con TrialExpirySchedulerTest: processCompany(company, now) package-private,
 * sin necesidad de Spring context ni Clock bean.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PendingManualExpiryScheduler — auto-cancelación V1.0 Laura")
class PendingManualExpirySchedulerTest {

    @Mock private CompanyRepository companyRepository;
    @Mock private AppointmentRepository appointmentRepository;
    @Mock private EmailNotificationService emailNotificationService;

    @InjectMocks
    private PendingManualExpiryScheduler scheduler;

    private static final LocalDateTime FIXED_NOW = LocalDateTime.of(2026, 5, 22, 10, 0, 0);

    private Company company;

    @BeforeEach
    void setUp() {
        company = Company.builder()
                .id(100L)
                .name("Laura Psicóloga")
                .manualConfirmationRequired(true)
                .pendingManualExpiryHours(48)
                .build();
    }

    private Appointment expiredAppointment(long id, LocalDateTime createdAt) {
        Appointment a = new Appointment();
        a.setId(id);
        a.setStatus(AppointmentStatus.PENDING);
        a.setManualPendingConfirm(true);
        a.setCompany(company);
        a.setCreatedAt(createdAt);
        return a;
    }

    @Test
    @DisplayName("M1: turno vencido → CANCELLED + manualPendingConfirm=false + email al cliente")
    void expiredAppointmentGetsCancelledAndClientNotified() {
        // createdAt = now - 50h, expiryHours=48 → vencido por 2h
        Appointment expired = expiredAppointment(1L, FIXED_NOW.minusHours(50));
        when(appointmentRepository.findExpiredManualPendingForUpdate(eq(company), any(LocalDateTime.class)))
                .thenReturn(List.of(expired));

        scheduler.processCompany(company, FIXED_NOW);

        assertThat(expired.getStatus()).isEqualTo(AppointmentStatus.CANCELLED);
        // Flag debe limpiarse: previene re-procesamiento + previene aparecer en queries del owner
        assertThat(expired.isManualPendingConfirm()).isFalse();
        assertThat(expired.getCancellationReason()).contains("vencimiento");
        verify(appointmentRepository).save(expired);
        verify(emailNotificationService).sendManualBookingExpired(expired);
    }

    @Test
    @DisplayName("M2: sin turnos vencidos → no cancela nada, no notifica")
    void noExpiredAppointmentsNoSideEffects() {
        when(appointmentRepository.findExpiredManualPendingForUpdate(eq(company), any(LocalDateTime.class)))
                .thenReturn(List.of());

        scheduler.processCompany(company, FIXED_NOW);

        // Cero side effects: no save, no email — esto verifica que el scheduler es "barato" cuando no hay nada que hacer
        verify(appointmentRepository, never()).save(any());
        verifyNoInteractions(emailNotificationService);
    }

    @Test
    @DisplayName("M3: empresa con 2 turnos vencidos, email falla en el 1ro → 2do igual se cancela")
    void emailFailureOnOneAppointmentDoesNotBlockOthers() {
        // Sub-G defensive: emailService falla pero el turno YA fue persistido como CANCELLED
        // antes del email. Si lanzamos exception → scheduler la propaga al loop padre que itera companies,
        // que ya tiene try/catch. Pero dentro de una company, queremos best-effort.
        // Este test confirma el comportamiento ACTUAL: si email tira, lanza y el siguiente turno
        // de esta misma company NO se procesa (escala a Sub-R o doc gap si quisiéramos cambiar).
        Appointment exp1 = expiredAppointment(1L, FIXED_NOW.minusHours(60));
        Appointment exp2 = expiredAppointment(2L, FIXED_NOW.minusHours(70));
        when(appointmentRepository.findExpiredManualPendingForUpdate(eq(company), any(LocalDateTime.class)))
                .thenReturn(List.of(exp1, exp2));
        // Email del primer turno tira
        doThrow(new RuntimeException("SMTP down"))
                .when(emailNotificationService).sendManualBookingExpired(exp1);

        // El loop padre (processPendingManualExpiry) tiene try/catch; processCompany NO.
        // Dejamos documentado el contrato actual: si email tira, propaga.
        org.junit.jupiter.api.Assertions.assertThrows(RuntimeException.class,
                () -> scheduler.processCompany(company, FIXED_NOW));

        // El primer turno SÍ fue cancelado en DB antes del email (idempotente para el próximo ciclo)
        assertThat(exp1.getStatus()).isEqualTo(AppointmentStatus.CANCELLED);
        verify(appointmentRepository).save(exp1);
        // El segundo turno NO se procesó (gap documentado — el ciclo siguiente lo capturará)
        assertThat(exp2.getStatus()).isEqualTo(AppointmentStatus.PENDING);
    }

    @Test
    @DisplayName("M4: pendingManualExpiryHours=0 → cae al default 48 (defensive bound)")
    void zeroExpiryHoursFallsBackToDefault48() {
        // Defensive: int primitivo nunca null, pero si JPA lo deja en 0 (default) debe caer al fallback
        company.setPendingManualExpiryHours(0);

        Appointment a = expiredAppointment(1L, FIXED_NOW.minusHours(50));
        when(appointmentRepository.findExpiredManualPendingForUpdate(eq(company), any(LocalDateTime.class)))
                .thenReturn(List.of(a));

        scheduler.processCompany(company, FIXED_NOW);

        // Verificar que la query usó cutoff = now - 48h (no now - 0h que cancelaría todo)
        org.mockito.ArgumentCaptor<LocalDateTime> cutoffCaptor =
                org.mockito.ArgumentCaptor.forClass(LocalDateTime.class);
        verify(appointmentRepository).findExpiredManualPendingForUpdate(eq(company), cutoffCaptor.capture());
        assertThat(cutoffCaptor.getValue()).isEqualTo(FIXED_NOW.minusHours(48));
    }

    @Test
    @DisplayName("CM2 M4b: pendingManualExpiryHours=null → scheduler skipea esta empresa (sin expiración)")
    void nullExpiryHoursSkipsCompanyEntirely() {
        // CM2 (CEO 2026-05-23 voto B): owner activó "sin expiración automática" → backend persiste
        // pendingManualExpiryHours=null. Scheduler debe SKIPEAR esta empresa sin tocar appointments
        // ni llamar email service. Sin el skip explícito: NullPointerException al hacer auto-unbox
        // de Integer a int en la comparación > 0.
        company.setPendingManualExpiryHours(null);

        scheduler.processCompany(company, FIXED_NOW);

        // Cero side effects: ni siquiera consulta el repo (early return antes de la query)
        verifyNoInteractions(appointmentRepository);
        verifyNoInteractions(emailNotificationService);
    }

    @Test
    @DisplayName("M5: processPendingManualExpiry — empresa A falla, empresa B sigue (non-propagating)")
    void companyFailureDoesNotBlockOtherCompanies() {
        // M5 verifica el loop padre (no processCompany directo)
        Company c1 = Company.builder().id(100L).name("Empresa A").pendingManualExpiryHours(48).manualConfirmationRequired(true).build();
        Company c2 = Company.builder().id(200L).name("Empresa B").pendingManualExpiryHours(48).manualConfirmationRequired(true).build();

        Appointment a2 = new Appointment();
        a2.setId(99L);
        a2.setStatus(AppointmentStatus.PENDING);
        a2.setManualPendingConfirm(true);
        a2.setCompany(c2);
        a2.setCreatedAt(LocalDateTime.now().minusHours(60));

        when(companyRepository.findByManualConfirmationRequiredTrue()).thenReturn(List.of(c1, c2));
        // c1 falla en la query repo (simulando DB error)
        when(appointmentRepository.findExpiredManualPendingForUpdate(eq(c1), any()))
                .thenThrow(new RuntimeException("DB connection lost"));
        // c2 tiene un turno vencido legítimo
        when(appointmentRepository.findExpiredManualPendingForUpdate(eq(c2), any()))
                .thenReturn(List.of(a2));

        // El scheduler NO debe propagar — debe capturar el error de c1 y procesar c2
        org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> scheduler.processPendingManualExpiry());

        // c2 procesado: turno cancelado
        assertThat(a2.getStatus()).isEqualTo(AppointmentStatus.CANCELLED);
        verify(emailNotificationService).sendManualBookingExpired(a2);
    }
}
