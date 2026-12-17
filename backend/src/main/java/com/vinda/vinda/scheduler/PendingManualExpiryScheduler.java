package com.vinda.vinda.scheduler;

import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.service.EmailNotificationService;
import com.vinda.vinda.utils.TimezoneUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Scheduler that auto-cancels PENDING appointments in manual-confirmation mode when the
 * owner/coordinator does not confirm within the configured timeout (pendingManualExpiryHours).
 *
 * Flujo Laura (V1.0 2026-05-21): cuando una empresa usa confirmación manual (manualConfirmationRequired=true),
 * cada reserva queda en PENDING hasta que el coordinator confirma. Si pasa el timeout sin confirmación,
 * el turno se cancela automáticamente y se notifica al cliente para que pueda volver a reservar.
 *
 * Diseño:
 * - Corre cada hora (cron="0 0 * * * *") — más frecuente que TrialExpiryScheduler porque el
 *   timeout puede ser tan corto como 1h (Laura puede preferir responder rápido).
 * - Itera empresa por empresa (solo las que tienen manualConfirmationRequired=true).
 * - Non-propagating: fallo en una empresa no corta las demás (same pattern as TrialExpiryScheduler).
 * - Testabilidad: processCompany(company, now) package-private, acepta LocalDateTime inyectado.
 *
 * Idempotencia: una vez cancelado, status=CANCELLED + manualPendingConfirm=false →
 * el turno no aparece más en findExpiredManualPendingForUpdate.
 *
 * R-04: cada query filtra por company (no hay cross-tenant scan).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PendingManualExpiryScheduler {

    private final CompanyRepository companyRepository;
    private final AppointmentRepository appointmentRepository;
    private final EmailNotificationService emailNotificationService;

    /**
     * Corre cada hora (minuto 0) en timezone Buenos Aires.
     * Horario cada hora: permite que timeouts cortos (1-4h) se procesen puntualmente.
     * VPS corre UTC; zone= fuerza la evaluación en AR time (R-16: timezone single-market V1).
     */
    @Scheduled(cron = "0 0 * * * *", zone = "America/Argentina/Buenos_Aires")
    @Transactional
    public void processPendingManualExpiry() {
        LocalDateTime now = TimezoneUtils.nowDateTimeFallback();
        List<Company> companies = companyRepository.findByManualConfirmationRequiredTrue();

        log.info("[PendingManualExpiry] Processing {} companies with manual confirmation at {}", companies.size(), now);

        for (Company company : companies) {
            try {
                processCompany(company, now);
            } catch (Exception e) {
                // Non-propagating: scheduler continues with remaining companies.
                // Same pattern as TrialExpiryScheduler — email/db failure in one tenant must not
                // cascade and block expiry for other tenants (multi-tenant isolation).
                log.error("[PendingManualExpiry] Error processing companyId={}: {}", company.getId(), e.getMessage(), e);
            }
        }

        log.info("[PendingManualExpiry] Run complete");
    }

    /**
     * Procesa una empresa: cancela los turnos PENDING manual vencidos.
     *
     * Package-private para testabilidad — los tests inyectan un LocalDateTime fijo
     * sin necesitar Spring context ni Clock bean (mismo patrón que TrialExpiryScheduler).
     *
     * @param company empresa con manualConfirmationRequired=true
     * @param now     referencia temporal (inyectada para testabilidad)
     */
    void processCompany(Company company, LocalDateTime now) {
        // CM2 (CEO 2026-05-23 voto B): pendingManualExpiryHours=null = "sin expiración automática".
        // El owner activó la opción explícita "no expirar" → scheduler debe SKIPEAR esta empresa.
        // El owner asume responsabilidad de cancelar manualmente las reservas que no atiende.
        // Sin este skip, un null produciría NullPointerException en > 0 (auto-unbox).
        Integer rawHours = company.getPendingManualExpiryHours();
        if (rawHours == null) {
            log.debug("[PendingManualExpiry] companyId={} has pendingManualExpiryHours=null (owner opted out) — skipping",
                    company.getId());
            return;
        }
        // Defensive fallback: si JPA lo inicializó en 0 (legacy data), cae al default 48.
        // Rango efectivo post-clamp del controller: 1-720h. Pero data legacy pre-CM2 puede tener 0.
        int expiryHours = rawHours > 0 ? rawHours : 48;

        // cutoff = now - expiryHours: turnos creados ANTES de esto están vencidos
        LocalDateTime cutoff = now.minusHours(expiryHours);

        List<Appointment> expired = appointmentRepository
                .findExpiredManualPendingForUpdate(company, cutoff);

        if (expired.isEmpty()) {
            return;
        }

        log.info("[PendingManualExpiry] companyId={} has {} expired PENDING manual appointments (expiryHours={}, cutoff={})",
                company.getId(), expired.size(), expiryHours, cutoff);

        for (Appointment appointment : expired) {
            cancelAndNotify(appointment);
        }
    }

    private void cancelAndNotify(Appointment appointment) {
        appointment.setStatus(AppointmentStatus.CANCELLED);
        // Limpiar el flag: si el owner reactiva la empresa, este turno no se procesa de nuevo.
        // También previene que la query findExpiredManualPendingForUpdate lo retorne en el
        // próximo ciclo (ya tiene status=CANCELLED que excluye el WHERE a.status='PENDING').
        appointment.setManualPendingConfirm(false);
        appointment.setCancellationReason("Cancelado automaticamente por vencimiento del plazo de confirmacion.");
        appointmentRepository.save(appointment);

        log.info("[PendingManualExpiry] Appointment id={} CANCELLED (company={}, createdAt={})",
                appointment.getId(), appointment.getCompany().getId(), appointment.getCreatedAt());

        // Notificar al cliente (falla silenciosamente — el turno ya fue cancelado antes de llegar acá).
        // R-46: notificación va al CLIENTE, no al owner (el owner decidió no confirmar).
        emailNotificationService.sendManualBookingExpired(appointment);
    }
}
