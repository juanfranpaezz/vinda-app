package com.vinda.vinda.listener;

import com.vinda.vinda.event.AppointmentCancelledEvent;
import com.vinda.vinda.event.AppointmentCreatedEvent;
import com.vinda.vinda.event.AppointmentRescheduledEvent;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.NotificationType;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.service.EmailNotificationService;
import com.vinda.vinda.service.RealTimeNotificationService;
import com.vinda.vinda.service.impl.WaitlistServiceImpl;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.event.TransactionPhase;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;

/**
 * Listener para eventos de turnos.
 *
 * Aplica Observer Pattern - escucha eventos de turnos y ejecuta acciones
 * de forma asíncrona (notificaciones).
 *
 * Aplica Separation of Concerns (GRASP) - separa la lógica de notificaciones
 * de la lógica de negocio principal.
 *
 * H-04 FIX: All handlers use @TransactionalEventListener(phase = AFTER_COMMIT)
 * to guarantee the transaction committed before sending any notification.
 * Without this, a transaction rollback after eventPublisher.publishEvent() would
 * result in ghost notifications (emails/pushes sent for operations that never persisted).
 * @Async ensures the notification work runs in a separate thread and does not
 * block the HTTP response.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AppointmentEventListener {

    private final EmailNotificationService    emailNotificationService;
    private final WaitlistServiceImpl         waitlistService;
    private final AppointmentRepository       appointmentRepository;
    private final RealTimeNotificationService notificationService;

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");
    // Note: Appointment.date = LocalDate, Appointment.startTime = LocalTime

    /**
     * Maneja el evento de creación de turno.
     * Ejecuta después del commit de la transacción principal (AFTER_COMMIT) y de forma
     * asíncrona para no bloquear el HTTP response.
     * Si el turno es AVAILABLE (nuevo slot), notifica a la lista de espera.
     */
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleAppointmentCreated(AppointmentCreatedEvent event) {
        Long appointmentId = event.getAppointment().getId();
        log.debug("Handling AppointmentCreatedEvent for appointment id: {}", appointmentId);

        // Reload appointment within this @Async thread's persistence context to avoid
        // LazyInitializationException on the detached entity from the publishing transaction.
        Appointment apt = appointmentRepository.findById(appointmentId).orElse(null);
        if (apt == null) {
            log.warn("Appointment {} not found after commit — skipping all notifications", appointmentId);
            return;
        }

        // CM1 Bug F1 (CEO 2026-05-23 voto A): branching obligatorio en flujo Laura.
        // Si el turno quedó PENDING manual → mandar ManualBookingTentative (subject "Recibimos
        // tu reserva — en proceso"). Sin este branch, el cliente recibe "Turno confirmado"
        // de AppointmentCreatedEmailTemplate cuando la coordinadora aún no confirmó → trust
        // break grave si el cliente se presenta al turno y Andy no llamó (caso María paciente
        // ansiosa primera vez con Laura). Ordering nota: la verificación isManualPendingConfirm
        // se hace SOLO acá (línea de "send email al CLIENTE") — la rama del listener línea ~105
        // que dispatch sendManualBookingPendingNotification (notificación al OWNER) sigue igual,
        // son emails independientes con destinatarios distintos.
        try {
            if (apt.isManualPendingConfirm()) {
                emailNotificationService.sendManualBookingTentative(apt);
            } else {
                // T-05: Send email notification to client (existing).
                // Email template (AppointmentCreatedEmailTemplate) already includes the streamingUrl CTA button
                // when appointment.streamingUrl != null. This works end-to-end after FIX-1 (auto-copy).
                emailNotificationService.sendAppointmentCreated(apt);
            }
        } catch (Exception e) {
            log.error("Error handling AppointmentCreatedEvent for appointment id: {}", appointmentId, e);
        }

        // W42 FLAG (2026-04-25): WA template "appointment_confirmed" with streamingUrl NOT IMPLEMENTED.
        // WhatsAppMessageService only sends free-text OTP; Meta requires pre-approved templates for
        // outbound marketing/transactional messages. Adding streamingUrl to a WA notification requires:
        //   1) A new HSM (Highly Structured Message) template submitted to Meta for approval (~1-3 days)
        //   2) Integration in this listener calling whatsAppMessageService.sendTemplateMessage(...)
        // For now, the client receives the meeting link via EMAIL only (see sendAppointmentCreated above).
        // Track this as a future task — do NOT attempt free-text WA for this because Meta throttles/bans.

        // N-35: Send email notification to professional on new booking
        try {
            emailNotificationService.sendAppointmentCreatedToProfessional(apt);
        } catch (Exception e) {
            log.error("Error sending new-booking email to professional for appointment id: {}", appointmentId, e);
        }

        // Flujo Laura (V1.0 2026-05-21): si el turno quedó en PENDING manual, notificar
        // al owner/coordinador que hay una nueva reserva en la cola de espera.
        // AFTER_COMMIT garantiza que la notificación solo se envía si el turno se persistió.
        if (apt.isManualPendingConfirm() && apt.getStatus() == AppointmentStatus.PENDING) {
            try {
                emailNotificationService.sendManualBookingPendingNotification(apt);
            } catch (Exception e) {
                log.error("Error sending manual-pending notification to coordinator for appointment id: {}", appointmentId, e);
            }
        }

        // T-05: In-app + push notification to client (APPOINTMENT_CONFIRMED)
        if (apt.getStatus() != AppointmentStatus.AVAILABLE) {
            try {
                UserAccount clientUser = resolveClientUser(apt);
                if (clientUser != null) {
                    Map<String, Object> data = buildAppointmentData(apt);
                    notificationService.createAndSendNotification(clientUser, NotificationType.APPOINTMENT_CONFIRMED, data);
                    log.info("In-app APPOINTMENT_CONFIRMED sent to client {} for appointment {}",
                            PiiMaskUtil.maskEmail(clientUser.getEmail()), appointmentId);
                }
            } catch (Exception e) {
                log.error("Error sending in-app notification to client for appointment {}: {}", appointmentId, e.getMessage());
            }

            // T-06: In-app + push notification to professional (NEW_APPOINTMENT_FOR_PROFESSIONAL)
            try {
                if (apt.getProfessional() != null && apt.getProfessional().getUserAccount() != null) {
                    Map<String, Object> data = buildAppointmentData(apt);
                    notificationService.createAndSendNotification(
                            apt.getProfessional().getUserAccount(),
                            NotificationType.NEW_APPOINTMENT_FOR_PROFESSIONAL,
                            data);
                    log.info("In-app NEW_APPOINTMENT_FOR_PROFESSIONAL sent to professional {} for appointment {}",
                            PiiMaskUtil.maskEmail(apt.getProfessional().getUserAccount().getEmail()), appointmentId);
                }
            } catch (Exception e) {
                log.error("Error sending in-app notification to professional for appointment {}: {}", appointmentId, e.getMessage());
            }

            // T-06: In-app + push notification to owner (NEW_APPOINTMENT_FOR_OWNER)
            try {
                if (apt.getCompany() != null && apt.getCompany().getOwner() != null) {
                    Map<String, Object> data = buildAppointmentData(apt);
                    // Add professional name for owner context
                    if (apt.getProfessional() != null) {
                        data.put("professionalName", apt.getProfessional().getFullName());
                    }
                    // Avoid notifying owner if owner IS the professional (same user)
                    UserAccount ownerUser = apt.getCompany().getOwner();
                    boolean ownerIsProfessional = apt.getProfessional() != null
                            && apt.getProfessional().getUserAccount() != null
                            && apt.getProfessional().getUserAccount().getId().equals(ownerUser.getId());
                    if (!ownerIsProfessional) {
                        notificationService.createAndSendNotification(
                                ownerUser,
                                NotificationType.NEW_APPOINTMENT_FOR_OWNER,
                                data);
                        log.info("In-app NEW_APPOINTMENT_FOR_OWNER sent to owner {} for appointment {}",
                                PiiMaskUtil.maskEmail(ownerUser.getEmail()), appointmentId);
                    }
                }
            } catch (Exception e) {
                log.error("Error sending in-app notification to owner for appointment {}: {}", appointmentId, e.getMessage());
            }
        }

        // Notificar waitlist cuando se crea un nuevo slot disponible (individual, no solo generación masiva)
        try {
            if (apt.getStatus() == AppointmentStatus.AVAILABLE
                    && apt.getService() != null
                    && apt.getProfessional() != null) {
                waitlistService.notifyWaitlistForNewSlot(apt);
            }
        } catch (Exception e) {
            log.error("Error notifying waitlist for new slot, appointment id: {}", appointmentId, e);
        }
    }

    // ── Private helpers ──────────────────────────────────────────────────────

    /**
     * Resolves the UserAccount for the client in the appointment.
     * Handles both direct client and bookedByUser (family bookings).
     */
    private UserAccount resolveClientUser(Appointment apt) {
        // bookedByUser is set when booking for a family member — notify the booker
        if (apt.getBookedByUser() != null) {
            return apt.getBookedByUser();
        }
        if (apt.getClient() != null && apt.getClient().getUserAccount() != null) {
            return apt.getClient().getUserAccount();
        }
        return null;
    }

    /**
     * Builds the common notification data map from an appointment.
     */
    private Map<String, Object> buildAppointmentData(Appointment apt) {
        Map<String, Object> data = new HashMap<>();
        data.put("appointmentId", apt.getId());
        data.put("clientName", apt.getClientName() != null ? apt.getClientName() : "Cliente");
        if (apt.getService() != null) {
            data.put("serviceName", apt.getService().getName());
        }
        if (apt.getDate() != null) {
            data.put("appointmentDate", apt.getDate().format(DATE_FMT));
        }
        if (apt.getStartTime() != null) {
            data.put("startTime", apt.getStartTime().format(TIME_FMT));
        }
        if (apt.getProfessional() != null) {
            data.put("professionalName", apt.getProfessional().getFullName());
        }
        return data;
    }

    /**
     * Maneja el evento de reagendamiento de turno.
     * Ejecuta después del commit de la transacción principal (AFTER_COMMIT) y de forma asíncrona.
     * Notifica: cliente + profesional + owner via email y notificaciones in-app.
     */
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleAppointmentRescheduled(AppointmentRescheduledEvent event) {
        Long appointmentId = event.getAppointment().getId();
        log.debug("Handling AppointmentRescheduledEvent for appointment id: {}", appointmentId);

        // Email notification (existing)
        try {
            emailNotificationService.sendAppointmentRescheduled(
                    event.getAppointment(),
                    event.getOldStartAt(),
                    event.getOldEndAt()
            );
        } catch (Exception e) {
            log.error("Error sending reschedule email for appointment id: {}", appointmentId, e);
        }

        // Load appointment with all relations for in-app notifications
        Appointment apt = appointmentRepository.findById(appointmentId).orElse(null);
        if (apt == null) {
            log.warn("Appointment {} not found after commit — skipping in-app rescheduled notifications", appointmentId);
            return;
        }

        // Build notification data including old date/time from event
        Map<String, Object> data = buildAppointmentData(apt);
        if (event.getOldStartAt() != null) {
            data.put("oldDate", event.getOldStartAt().toLocalDate().format(DATE_FMT));
            data.put("oldTime", event.getOldStartAt().toLocalTime().format(TIME_FMT));
        }

        // Notify client
        try {
            UserAccount clientUser = resolveClientUser(apt);
            if (clientUser != null) {
                notificationService.createAndSendNotification(
                        clientUser, NotificationType.APPOINTMENT_RESCHEDULED, data);
                log.info("In-app APPOINTMENT_RESCHEDULED sent to client {} for appointment {}",
                        PiiMaskUtil.maskEmail(clientUser.getEmail()), appointmentId);
            }
        } catch (Exception e) {
            log.error("Error sending APPOINTMENT_RESCHEDULED to client for appointment {}: {}",
                    appointmentId, e.getMessage());
        }

        // Notify professional
        try {
            if (apt.getProfessional() != null && apt.getProfessional().getUserAccount() != null) {
                notificationService.createAndSendNotification(
                        apt.getProfessional().getUserAccount(),
                        NotificationType.APPOINTMENT_RESCHEDULED, data);
                log.info("In-app APPOINTMENT_RESCHEDULED sent to professional {} for appointment {}",
                        PiiMaskUtil.maskEmail(apt.getProfessional().getUserAccount().getEmail()), appointmentId);
            }
        } catch (Exception e) {
            log.error("Error sending APPOINTMENT_RESCHEDULED to professional for appointment {}: {}",
                    appointmentId, e.getMessage());
        }

        // Notify owner (skip if owner is the professional to avoid duplicate)
        try {
            if (apt.getCompany() != null && apt.getCompany().getOwner() != null) {
                UserAccount ownerUser = apt.getCompany().getOwner();
                boolean ownerIsProfessional = apt.getProfessional() != null
                        && apt.getProfessional().getUserAccount() != null
                        && apt.getProfessional().getUserAccount().getId().equals(ownerUser.getId());
                if (!ownerIsProfessional) {
                    Map<String, Object> ownerData = new HashMap<>(data);
                    ownerData.put("clientName", apt.getClientName() != null ? apt.getClientName() : "Cliente");
                    notificationService.createAndSendNotification(
                            ownerUser, NotificationType.APPOINTMENT_RESCHEDULED, ownerData);
                    log.info("In-app APPOINTMENT_RESCHEDULED sent to owner {} for appointment {}",
                            PiiMaskUtil.maskEmail(ownerUser.getEmail()), appointmentId);
                }
            }
        } catch (Exception e) {
            log.error("Error sending APPOINTMENT_RESCHEDULED to owner for appointment {}: {}",
                    appointmentId, e.getMessage());
        }
    }

    /**
     * Maneja el evento de cancelación de turno.
     * Ejecuta después del commit de la transacción principal (AFTER_COMMIT) y de forma asíncrona.
     */
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleAppointmentCancelled(AppointmentCancelledEvent event) {
        Long appointmentId = event.getAppointment().getId();
        log.debug("Handling AppointmentCancelledEvent for appointment id: {}", appointmentId);

        // Reload within @Async thread to avoid LazyInitializationException on detached entity
        Appointment apt = appointmentRepository.findById(appointmentId).orElse(null);
        if (apt == null) {
            log.warn("Appointment {} not found after commit — skipping cancellation notifications", appointmentId);
            return;
        }

        try {
            emailNotificationService.sendAppointmentCancelled(apt, event.getCancelledBy());
        } catch (Exception e) {
            log.error("Error handling AppointmentCancelledEvent for appointment id: {}", appointmentId, e);
        }

        // FIX-10: In-app + push notifications (matching handleAppointmentRescheduled pattern)
        if (apt.getStatus() != AppointmentStatus.AVAILABLE) {
            Map<String, Object> data = buildAppointmentData(apt);
            data.put("cancelledBy", event.getCancelledBy() != null ? event.getCancelledBy() : "sistema");

            // Notify client
            try {
                UserAccount clientUser = resolveClientUser(apt);
                if (clientUser != null) {
                    notificationService.createAndSendNotification(
                            clientUser, NotificationType.APPOINTMENT_CANCELLED, data);
                    log.info("In-app APPOINTMENT_CANCELLED sent to client {} for appointment {}",
                            PiiMaskUtil.maskEmail(clientUser.getEmail()), appointmentId);
                }
            } catch (Exception e) {
                log.error("Error sending APPOINTMENT_CANCELLED to client for appointment {}: {}",
                        appointmentId, e.getMessage());
            }

            // Notify professional
            try {
                if (apt.getProfessional() != null && apt.getProfessional().getUserAccount() != null) {
                    notificationService.createAndSendNotification(
                            apt.getProfessional().getUserAccount(),
                            NotificationType.APPOINTMENT_CANCELLED, data);
                    log.info("In-app APPOINTMENT_CANCELLED sent to professional {} for appointment {}",
                            PiiMaskUtil.maskEmail(apt.getProfessional().getUserAccount().getEmail()), appointmentId);
                }
            } catch (Exception e) {
                log.error("Error sending APPOINTMENT_CANCELLED to professional for appointment {}: {}",
                        appointmentId, e.getMessage());
            }

            // Notify owner (skip if owner is the professional to avoid duplicate)
            try {
                if (apt.getCompany() != null && apt.getCompany().getOwner() != null) {
                    UserAccount ownerUser = apt.getCompany().getOwner();
                    boolean ownerIsProfessional = apt.getProfessional() != null
                            && apt.getProfessional().getUserAccount() != null
                            && apt.getProfessional().getUserAccount().getId().equals(ownerUser.getId());
                    if (!ownerIsProfessional) {
                        Map<String, Object> ownerData = new HashMap<>(data);
                        ownerData.put("clientName", apt.getClientName() != null ? apt.getClientName() : "Cliente");
                        notificationService.createAndSendNotification(
                                ownerUser, NotificationType.APPOINTMENT_CANCELLED, ownerData);
                        log.info("In-app APPOINTMENT_CANCELLED sent to owner {} for appointment {}",
                                PiiMaskUtil.maskEmail(ownerUser.getEmail()), appointmentId);
                    }
                }
            } catch (Exception e) {
                log.error("Error sending APPOINTMENT_CANCELLED to owner for appointment {}: {}",
                        appointmentId, e.getMessage());
            }
        }

        // Notificar waitlist cuando se libera un cupo por cancelación
        try {
            waitlistService.notifyWaitlistForCancellation(apt);
        } catch (Exception e) {
            log.error("Error notifying waitlist for cancellation, appointment id: {}", appointmentId, e);
        }
    }
}

