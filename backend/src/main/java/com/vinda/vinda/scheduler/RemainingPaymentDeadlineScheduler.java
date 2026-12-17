package com.vinda.vinda.scheduler;

import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.CancellationPolicyOnUnpaid;
import com.vinda.vinda.model.enums.OnlinePaymentStatus;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.service.EmailNotificationService;
import com.vinda.vinda.service.RemainingPaymentLinkService;
import com.vinda.vinda.service.StrikeService;
import com.vinda.vinda.utils.TimezoneUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

/**
 * LF-2 (2026-04-28): Scheduler de cobro del saldo restante y política de cancelación.
 *
 * <p>Responsabilidades:
 * 1. Detectar turnos CONFIRMED con remainingAmount > 0 donde ya llegó el momento de generar
 *    el link de pago (ahora >= startAt - preChargeHoursBeforeAppointment).
 * 2. Generar el link de pago MP via RemainingPaymentLinkService (idempotente).
 * 3. Enviar el link al cliente por email.
 * 4. Detectar turnos donde el deadline de pago venció (remainingPaymentDeadline <= now) y
 *    remainingPaymentStatus = PENDING.
 * 5. Aplicar cancellationPolicyOnUnpaid según configuración de la empresa (configurable, no hardcoded).
 *
 * <p>Políticas disponibles:
 * - AUTO_CANCEL:   cancela el turno automáticamente + notifica cliente. DEFAULT.
 * - ALERT_OWNER:   marca el turno PAYMENT_OVERDUE_PENDING + notifica owner para decidir.
 * - STRIKE_SYSTEM: cancela + aplica strike al cliente via StrikeService.
 * - CUSTOM:        no-op V1 (stub para webhook externo V2).
 *
 * <p>Race condition cron vs webhook MP:
 * El scheduler usa PESSIMISTIC_WRITE en findExpiredRemainingPaymentDeadlinesForUpdate.
 * Si el webhook llegó entre la query y el lock y ya marcó APPROVED, el scheduler verifica
 * remainingPaymentStatus antes de actuar y hace skip silencioso.
 *
 * <p>Idempotencia:
 * - generateRemainingPaymentLink() es idempotente: si preferenceId ya existe, retorna el link existente.
 * - El scheduler procesa cada appointment máximo una vez por run (la policy se aplica solo si status=PENDING).
 * - Si el cron corre dos veces seguidas, la segunda run no encuentra candidatos (status ya no es PENDING).
 *
 * (LF-2 2026-04-28)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RemainingPaymentDeadlineScheduler {

    private final AppointmentRepository appointmentRepository;
    private final CompanyRepository companyRepository;
    private final RemainingPaymentLinkService remainingPaymentLinkService;
    private final EmailNotificationService emailNotificationService;
    private final StrikeService strikeService;

    // Base URL injected from config — used for MP backUrls and checkout link generation.
    // Never hardcoded: the same app runs in sandbox and prod with different base URLs.
    @Value("${app.base-url:http://localhost:3000}")
    private String baseUrl;

    /**
     * Phase 1: Generate remaining payment links for CONFIRMED appointments where the
     * preCharge window has been reached (startAt <= now + preChargeHoursBeforeAppointment).
     *
     * Runs every 30 minutes. Each run processes ALL companies with preChargeHoursBeforeAppointment
     * configured, then for each company finds CONFIRMED appointments where:
     * - remainingAmount > 0
     * - remainingPaymentStatus IS NULL (link not yet generated)
     * - startAt > now (appointment is still in the future)
     * - startAt - preChargeHoursBeforeAppointment <= now (the charge window has arrived)
     *
     * If the link generation fails for one appointment, the exception is caught and the scheduler
     * continues with the next appointment (non-propagating per-item failure).
     *
     * cron "0 0/30 * * * *": at second 0 of every 30th minute.
     * Timezone: server default (UTC on VPS). preChargeHours is a duration, not a wall-clock time.
     */
    @Scheduled(fixedDelay = 30 * 60 * 1000) // 30 minutes in milliseconds
    @Transactional
    public void generateRemainingPaymentLinks() {
        LocalDateTime now = LocalDateTime.now();
        List<Company> companies = companyRepository.findAllWithRemainingPaymentConfig();

        if (companies.isEmpty()) {
            log.debug("[RemainingPaymentScheduler:phase1] No companies with preChargeHoursBeforeAppointment configured.");
            return;
        }

        log.info("[RemainingPaymentScheduler:phase1] Starting link generation run. Companies to process: {}.", companies.size());

        int generated = 0;
        int errors = 0;

        for (Company company : companies) {
            Integer preChargeHours = company.getPreChargeHoursBeforeAppointment();
            if (preChargeHours == null || preChargeHours <= 0) {
                // Defensive: query should have filtered these, but guard explicitly.
                continue;
            }

            // Pass today's date — query filters by date >= today; scheduler does fine-grained time check below.
            List<Appointment> candidates = appointmentRepository
                    .findConfirmedWithPendingRemainingLinkByCompany(company, now.toLocalDate());

            for (Appointment appointment : candidates) {
                // Check if the preCharge window has arrived:
                // appointment.startAt - preChargeHours <= now
                // i.e., now >= startAt - preChargeHours
                // i.e., startAt <= now + preChargeHours
                if (appointment.getStartAt() == null) {
                    continue;
                }
                // Convert appointment.startAt (LocalDateTime) to comparable form with now.
                // Both are local time (server timezone = UTC on VPS).
                LocalDateTime chargeWindowStart = appointment.getStartAt().minusHours(preChargeHours);
                if (now.isBefore(chargeWindowStart)) {
                    // Not yet time to generate the link — appointment is more than preChargeHours away.
                    continue;
                }

                try {
                    String paymentUrl = remainingPaymentLinkService
                            .generateRemainingPaymentLink(appointment, baseUrl);

                    // Send the payment link to the client via email (LF-3).
                    // Non-propagating: link is already persisted even if email fails.
                    emailNotificationService.sendRemainingPaymentLinkToClient(appointment, paymentUrl);

                    generated++;
                    log.info("[RemainingPaymentScheduler:phase1] Link generated for appointment id={} company={}",
                            appointment.getId(), company.getId());
                } catch (Exception e) {
                    // Per-item non-propagating: one appointment failure must not stop the run.
                    errors++;
                    log.error("[RemainingPaymentScheduler:phase1] Failed to generate link for appointment id={}: {}",
                            appointment.getId(), e.getMessage(), e);
                }
            }
        }

        log.info("[RemainingPaymentScheduler:phase1] Link generation run complete. generated={}, errors={}.", generated, errors);
    }

    /**
     * Phase 2: Apply cancellationPolicyOnUnpaid for appointments where the payment deadline expired.
     *
     * Runs every 30 minutes (offset by a few seconds from phase1 to avoid contention — in practice
     * Spring @Scheduled with fixedDelay guarantees sequential execution within the same bean).
     *
     * For each appointment with remainingPaymentDeadline <= now AND remainingPaymentStatus = PENDING:
     * - Check status again after acquiring PESSIMISTIC_WRITE lock (race condition guard).
     * - Apply the company's cancellationPolicyOnUnpaid.
     *
     * DEFAULT policy when company.cancellationPolicyOnUnpaid IS NULL: AUTO_CANCEL.
     * This ensures safe behavior for companies that have remainingAmount set but never configured a policy.
     */
    @Scheduled(fixedDelay = 30 * 60 * 1000, initialDelay = 15 * 1000) // 30 min delay, 15s initial offset
    @Transactional
    public void applyDeadlinePolicies() {
        LocalDateTime now = LocalDateTime.now();
        LocalDate today = now.toLocalDate();

        List<Appointment> expiredAppointments = appointmentRepository
                .findExpiredRemainingPaymentDeadlinesForUpdate(now, today);

        if (expiredAppointments.isEmpty()) {
            log.debug("[RemainingPaymentScheduler:phase2] No expired remaining payment deadlines found.");
            return;
        }

        log.info("[RemainingPaymentScheduler:phase2] Found {} appointments with expired deadline.",
                expiredAppointments.size());

        int processed = 0;
        int skipped = 0;
        int errors = 0;

        for (Appointment appointment : expiredAppointments) {
            try {
                // Race condition guard: re-check remainingPaymentStatus after acquiring the PESSIMISTIC lock.
                // If the MP webhook arrived between the query and the lock and marked APPROVED, skip this appointment.
                if (appointment.getRemainingPaymentStatus() != OnlinePaymentStatus.PENDING) {
                    skipped++;
                    log.info("[RemainingPaymentScheduler:phase2] Appointment id={} already processed (status={}), skipping.",
                            appointment.getId(), appointment.getRemainingPaymentStatus());
                    continue;
                }

                // Also skip if the appointment is already in a final state (idempotency guard).
                if (appointment.getStatus() != null && appointment.getStatus().isFinalState()) {
                    skipped++;
                    log.info("[RemainingPaymentScheduler:phase2] Appointment id={} is in final state {}, skipping.",
                            appointment.getId(), appointment.getStatus());
                    continue;
                }

                Company company = appointment.getCompany();
                // Determine effective policy: company setting or DEFAULT = AUTO_CANCEL.
                CancellationPolicyOnUnpaid policy = company != null && company.getCancellationPolicyOnUnpaid() != null
                        ? company.getCancellationPolicyOnUnpaid()
                        : CancellationPolicyOnUnpaid.AUTO_CANCEL;

                applyPolicy(appointment, policy);
                processed++;

            } catch (Exception e) {
                errors++;
                log.error("[RemainingPaymentScheduler:phase2] Failed to apply policy for appointment id={}: {}",
                        appointment.getId(), e.getMessage(), e);
            }
        }

        log.info("[RemainingPaymentScheduler:phase2] Policy application run complete. processed={}, skipped={}, errors={}.",
                processed, skipped, errors);
    }

    /**
     * Applies the cancellation policy for an appointment with an expired remaining payment deadline.
     *
     * Package-private for unit testing.
     */
    void applyPolicy(Appointment appointment, CancellationPolicyOnUnpaid policy) {
        switch (policy) {
            case AUTO_CANCEL -> applyAutoCancel(appointment);
            case ALERT_OWNER -> applyAlertOwner(appointment);
            case STRIKE_SYSTEM -> applyStrikeSystem(appointment);
            case CUSTOM -> applyCustomNoop(appointment);
            default -> {
                // Defensive: unknown future enum value → fallback to AUTO_CANCEL.
                log.warn("[RemainingPaymentScheduler] Unknown policy {} for appointment id={}, falling back to AUTO_CANCEL.",
                        policy, appointment.getId());
                applyAutoCancel(appointment);
            }
        }
    }

    /**
     * AUTO_CANCEL: Cancel the appointment and notify the client.
     * - Sets status = CANCELLED.
     * - Sets remainingPaymentStatus = EXPIRED (deadline passed without payment).
     * - Sends cancellation email to the client.
     */
    private void applyAutoCancel(Appointment appointment) {
        // Mark remaining payment as EXPIRED and cancel the appointment.
        appointment.setRemainingPaymentStatus(OnlinePaymentStatus.EXPIRED);
        appointment.setStatus(AppointmentStatus.CANCELLED);
        appointmentRepository.save(appointment);

        log.info("[RemainingPaymentScheduler:AUTO_CANCEL] Appointment id={} cancelled due to unpaid remaining balance.",
                appointment.getId());

        // Non-propagating email: appointment already cancelled regardless of email outcome.
        try {
            emailNotificationService.sendPaymentOverdueAutoCancelled(appointment);
        } catch (Exception e) {
            log.error("[RemainingPaymentScheduler:AUTO_CANCEL] Failed to send cancellation email for appointment id={}: {}",
                    appointment.getId(), e.getMessage());
        }
    }

    /**
     * ALERT_OWNER: Mark the appointment PAYMENT_OVERDUE_PENDING and notify the owner.
     * - Owner must decide manually: cancel or forgive.
     * - Sets remainingPaymentStatus = EXPIRED.
     * - Sets status = PAYMENT_OVERDUE_PENDING.
     * - Sends alert email to the owner.
     *
     * The appointment is NOT cancelled here — it remains in a non-final state for the owner to act.
     * Owner can cancel manually via the admin panel or "forgive" by setting status back to CONFIRMED.
     */
    private void applyAlertOwner(Appointment appointment) {
        // Mark remaining payment expired but leave appointment in PAYMENT_OVERDUE_PENDING (non-final).
        appointment.setRemainingPaymentStatus(OnlinePaymentStatus.EXPIRED);
        appointment.setStatus(AppointmentStatus.PAYMENT_OVERDUE_PENDING);
        appointmentRepository.save(appointment);

        log.info("[RemainingPaymentScheduler:ALERT_OWNER] Appointment id={} marked PAYMENT_OVERDUE_PENDING, awaiting owner decision.",
                appointment.getId());

        // Non-propagating email: state already updated regardless of email outcome.
        try {
            emailNotificationService.sendPaymentOverdueAlertToOwner(appointment);
        } catch (Exception e) {
            log.error("[RemainingPaymentScheduler:ALERT_OWNER] Failed to send owner alert for appointment id={}: {}",
                    appointment.getId(), e.getMessage());
        }
    }

    /**
     * STRIKE_SYSTEM: Cancel the appointment AND apply a strike to the client.
     * - Same as AUTO_CANCEL for the appointment state.
     * - Additionally calls StrikeService.addStrike() to penalize the client.
     * - If the client profile is missing (e.g., walk-in without account), no strike is added.
     */
    private void applyStrikeSystem(Appointment appointment) {
        // Apply the AUTO_CANCEL mechanics first (cancel + email).
        applyAutoCancel(appointment);

        // Additionally apply a strike to the client if the client profile is available.
        if (appointment.getClient() == null) {
            log.warn("[RemainingPaymentScheduler:STRIKE_SYSTEM] Appointment id={} has no client profile — strike not applied.",
                    appointment.getId());
            return;
        }
        if (appointment.getCompany() == null) {
            log.warn("[RemainingPaymentScheduler:STRIKE_SYSTEM] Appointment id={} has no company — strike not applied.",
                    appointment.getId());
            return;
        }

        try {
            strikeService.addStrike(
                    appointment.getClient(),
                    appointment.getCompany(),
                    "Saldo restante no abonado en el plazo establecido (turno id=" + appointment.getId() + ")"
            );
            log.info("[RemainingPaymentScheduler:STRIKE_SYSTEM] Strike applied to client id={} for appointment id={}.",
                    appointment.getClient().getId(), appointment.getId());
        } catch (Exception e) {
            // Non-propagating: strike failure must not revert the cancellation already applied.
            log.error("[RemainingPaymentScheduler:STRIKE_SYSTEM] Failed to apply strike for appointment id={}: {}",
                    appointment.getId(), e.getMessage(), e);
        }
    }

    /**
     * CUSTOM: No-op in V1 — logs the event for audit trail.
     * V2: This stub would trigger an external webhook so the business can handle the event via API.
     * The appointment state is NOT changed — the company's external system is responsible.
     */
    private void applyCustomNoop(Appointment appointment) {
        // V1 no-op: custom policy deferred to V2 external webhook stub.
        // Log for audit trail so the business can observe that the event was detected.
        log.info("[RemainingPaymentScheduler:CUSTOM] Appointment id={} — remaining payment deadline expired. " +
                "CUSTOM policy: no automatic action taken (external webhook stub in V2).",
                appointment.getId());
    }
}
