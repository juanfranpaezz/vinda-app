package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.dto.waitlist.WaitlistResponseDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.AppointmentClient;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.Waitlist;
import com.vinda.vinda.model.entity.Waitlist.WaitlistType;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.NotificationType;
import com.vinda.vinda.multitenancy.TenantContext;
import com.vinda.vinda.repository.AppointmentClientRepository;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.ClientProfileRepository;
import com.vinda.vinda.repository.WaitlistRepository;
import com.vinda.vinda.service.ClientBlockService;
import com.vinda.vinda.service.RealTimeNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.vinda.vinda.utils.TimezoneUtils;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Servicio para gestión de listas de espera.
 *
 * Responsabilidades:
 *  - Registrar usuarios en waitlist con validación de duplicados
 *  - Notificar en orden FIFO cuando se libera un cupo (por cancelación o nuevo turno)
 *  - Gestionar el flujo de oferta (notifiedAt) y el timeout de 24 horas
 *  - Cron de expiración: pasa al siguiente cuando el usuario no respondió en 24 h
 *  - Cron de cleanup: desactiva entradas creadas hace más de 90 días
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WaitlistServiceImpl implements com.vinda.vinda.service.WaitlistService {

    private static final int    OFFER_TIMEOUT_HOURS     = 24;
    private static final int    CLEANUP_DAYS            = 90;
    private static final DateTimeFormatter DATE_FMT         = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FMT         = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DATETIME_FMT     = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final WaitlistRepository          waitlistRepository;
    private final AppointmentRepository       appointmentRepository;
    private final AppointmentClientRepository appointmentClientRepository;
    private final ClientProfileRepository     clientProfileRepository;
    private final RealTimeNotificationService notificationService;
    private final ClientBlockService         clientBlockService;

    // ─────────────────────────────────────────────────────────────────────────
    // CRUD público
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Registra al usuario en la lista de espera.
     * Un usuario no puede inscribirse dos veces al mismo servicio activo.
     */
    @Transactional
    public WaitlistResponseDTO joinWaitlist(Waitlist waitlist) {
        boolean duplicate = waitlistRepository.existsActiveByUserAndService(
                waitlist.getUser().getId(), waitlist.getService().getId());
        if (duplicate) {
            throw new IllegalStateException("Ya estás en lista de espera para este servicio");
        }
        // Bloqueo de cliente en la empresa (S-03)
        if (waitlist.getService() != null && waitlist.getService().getCompany() != null) {
            clientProfileRepository.findByUserAccountId(waitlist.getUser().getId()).ifPresent(client -> {
                if (clientBlockService.isClientBlocked(client.getId(), waitlist.getService().getCompany().getId())) {
                    throw new com.vinda.vinda.exception.BadRequestException(
                            "No podés inscribirte en la lista de espera: tu cuenta está bloqueada en este establecimiento.");
                }
            });
        }
        Waitlist saved = waitlistRepository.save(waitlist);
        log.info("[Waitlist] Usuario {} se unió a waitlist #{} (servicio {})",
                saved.getUser().getId(), saved.getId(), saved.getService().getId());
        return WaitlistResponseDTO.from(saved);
    }

    /** Obtiene las waitlists activas del usuario autenticado. */
    @Transactional(readOnly = true)
    public List<WaitlistResponseDTO> getUserWaitlists(Long userId) {
        return waitlistRepository.findActiveByUserId(userId)
                .stream()
                .map(WaitlistResponseDTO::from)
                .toList();
    }

    /** Obtiene las entradas activas de lista de espera de una empresa (Fase 6E — panel dueño). */
    @Transactional(readOnly = true)
    public List<WaitlistResponseDTO> getByCompanyId(Long companyId) {
        return waitlistRepository.findByCompanyIdAndIsActiveTrueOrderByCreatedAtAsc(companyId)
                .stream()
                .map(WaitlistResponseDTO::from)
                .toList();
    }

    /** El usuario acepta la oferta de turno: reserva el slot y desactiva la entrada. */
    @Transactional
    public void acceptOffer(Long waitlistId, Long userId) {
        Waitlist w = findAndValidateOwnership(waitlistId, userId);

        if (w.getOfferedAppointmentId() != null) {
            // Use pessimistic lock to prevent double-booking race condition
            Appointment appointment = appointmentRepository.findByIdForUpdate(w.getOfferedAppointmentId()).orElse(null);

            // Re-check status after acquiring lock — another thread may have booked it
            if (appointment != null && appointment.getStatus() == AppointmentStatus.AVAILABLE) {
                ClientProfile client = clientProfileRepository.findByUserAccountId(userId).orElse(null);
                if (client != null) {
                    AppointmentClient ac = AppointmentClient.builder()
                            .appointment(appointment)
                            .client(client)
                            .build();
                    appointmentClientRepository.save(ac);

                    appointment.setStatus(AppointmentStatus.CONFIRMED);
                    appointment.setCurrentParticipants(appointment.getCurrentParticipants() + 1);
                    if (appointment.getClient() == null) {
                        appointment.setClient(client);
                    }
                    appointmentRepository.save(appointment);
                    log.info("[Waitlist] Auto-booking: turno #{} reservado para usuario {}", appointment.getId(), userId);
                } else {
                    log.warn("[Waitlist] Usuario {} no tiene ClientProfile, no se pudo auto-reservar", userId);
                }
            } else {
                log.warn("[Waitlist] Turno #{} ya no está disponible al aceptar waitlist #{}",
                        w.getOfferedAppointmentId(), waitlistId);
            }
        }

        w.setIsActive(false);
        waitlistRepository.save(w);
        log.info("[Waitlist] Usuario {} aceptó oferta de waitlist #{}", userId, waitlistId);
    }

    /**
     * El usuario rechaza la oferta de turno: desactiva su entrada
     * y notifica al siguiente en la cola FIFO.
     */
    @Transactional
    public void rejectOffer(Long waitlistId, Long userId) {
        Waitlist w = findAndValidateOwnership(waitlistId, userId);
        Long appointmentId = w.getOfferedAppointmentId();
        w.setIsActive(false);
        waitlistRepository.save(w);
        log.info("[Waitlist] Usuario {} rechazó oferta de waitlist #{}", userId, waitlistId);

        if (appointmentId != null) {
            appointmentRepository.findById(appointmentId).ifPresent(this::notifyNextInLine);
        }
    }

    /** Cancela voluntariamente la inscripción a la lista de espera. */
    @Transactional
    public void cancelWaitlist(Long waitlistId, Long userId) {
        Waitlist w = findAndValidateOwnership(waitlistId, userId);
        w.setIsActive(false);
        waitlistRepository.save(w);
        log.info("[Waitlist] Usuario {} canceló waitlist #{}", userId, waitlistId);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Disparadores de notificación (llamados desde listeners externos)
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Llamado cuando se crea un nuevo turno (batch o individual).
     * Notifica al primero en la cola FIFO para ese servicio/profesional.
     */
    @Transactional
    public void notifyWaitlistForNewSlot(Appointment appointment) {
        notifyNextInLine(appointment);
    }

    /**
     * Llamado desde el controller de generación masiva.
     * Busca los turnos disponibles recién creados para la sala, agrupa por
     * (service, professional) y notifica el primero de la waitlist por cada combo.
     * Corre en segundo plano para no bloquear la respuesta HTTP.
     */
    @Async
    @Transactional
    public void notifyWaitlistAfterGeneration(Long roomId) {
        try {
            List<Appointment> available = appointmentRepository.findAvailableAppointmentsByRoomId(roomId);
            if (available.isEmpty()) return;

            // Un representante por combinación (service, professional) → notificar solo una vez
            available.stream()
                    .collect(Collectors.toMap(
                            a -> a.getService().getId() + "_" + a.getProfessional().getId(),
                            a -> a,
                            (a, b) -> a
                    ))
                    .values()
                    .forEach(this::notifyNextInLine);

            log.info("[Waitlist] Notificación de nuevos turnos para sala #{}: {} combos servicio-profesional",
                    roomId, available.size());
        } catch (Exception e) {
            log.error("[Waitlist] Error notificando waitlist tras generación de sala #{}: {}", roomId, e.getMessage(), e);
        }
    }

    /**
     * Llamado cuando se cancela un turno.
     * Primero intenta notificar waitlists tipo CANCELLATION cuya fecha límite
     * sea posterior al turno cancelado. Si no hay, notifica waitlists NEW_SLOT.
     */
    @Transactional
    public void notifyWaitlistForCancellation(Appointment cancelledAppointment) {
        // Re-cargar en la sesión actual (el evento @Async corre en otro hilo
        // y la entidad original está detached → LazyInitializationException).
        Appointment appointment = appointmentRepository.findById(cancelledAppointment.getId())
                .orElse(null);
        if (appointment == null || appointment.getService() == null) {
            log.warn("Cannot notify waitlist: appointment {} not found or has no service",
                    cancelledAppointment.getId());
            return;
        }

        Long serviceId = appointment.getService().getId();
        Long professionalId = appointment.getProfessional() != null ? appointment.getProfessional().getId() : null;
        LocalDateTime appointmentDateTime = appointment.getDate()
                .atTime(appointment.getStartTime());

        List<Waitlist> cancellationQueue = waitlistRepository.findCancellationWaitlistsForSlot(
                serviceId, WaitlistType.CANCELLATION, appointmentDateTime, professionalId);

        if (!cancellationQueue.isEmpty()) {
            sendOffer(cancellationQueue.get(0), appointment);
            return;
        }

        // Si no hay CANCELLATION, notificar NEW_SLOT
        notifyNextInLine(appointment);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Lógica FIFO interna
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Determina el siguiente candidato en la cola FIFO para el turno dado
     * y le envía la notificación de oferta.
     *
     * Prioridad: cola con profesional preferido → cola sin preferencia.
     */
    private void notifyNextInLine(Appointment appointment) {
        if (appointment.getService() == null) return;
        Long serviceId = appointment.getService().getId();

        if (appointment.getProfessional() != null) {
            Long professionalId = appointment.getProfessional().getId();
            List<Waitlist> profQueue = waitlistRepository.findActiveByServiceAndProfessional(serviceId, professionalId);
            if (!profQueue.isEmpty()) {
                sendOffer(profQueue.get(0), appointment);
                return;
            }
        }

        List<Waitlist> generalQueue = waitlistRepository.findActiveByServiceNoProfessional(serviceId);
        if (!generalQueue.isEmpty()) {
            sendOffer(generalQueue.get(0), appointment);
        }
    }

    /** Envía la notificación de turno disponible y marca la entrada como "en oferta". */
    private void sendOffer(Waitlist waitlist, Appointment appointment) {
        try {
            LocalDateTime expiresAt = TimezoneUtils.nowDateTimeFallback().plusHours(OFFER_TIMEOUT_HOURS);

            Map<String, Object> data = buildOfferData(waitlist, appointment, expiresAt);

            notificationService.createAndSendNotification(
                    waitlist.getUser(),
                    NotificationType.WAITLIST_SLOT_AVAILABLE,
                    data
            );

            waitlist.setOfferedAppointmentId(appointment.getId());
            waitlist.setNotifiedAt(TimezoneUtils.nowDateTimeFallback());
            waitlistRepository.save(waitlist);

            log.info("[Waitlist] Oferta enviada a usuario {} (waitlist #{}, turno #{})",
                    waitlist.getUser().getId(), waitlist.getId(), appointment.getId());

        } catch (Exception e) {
            log.error("[Waitlist] Error enviando oferta a waitlist #{}: {}", waitlist.getId(), e.getMessage(), e);
        }
    }

    private Map<String, Object> buildOfferData(Waitlist waitlist, Appointment appointment, LocalDateTime expiresAt) {
        Map<String, Object> data = new HashMap<>();
        data.put("waitlistId",       waitlist.getId());
        data.put("appointmentId",    appointment.getId());
        data.put("serviceName",      waitlist.getService().getName());
        String profName = null;
        if (appointment.getProfessional() != null && appointment.getProfessional().getUserAccount() != null) {
            profName = appointment.getProfessional().getUserAccount().getFullName();
        }
        data.put("professionalName", profName);
        data.put("appointmentDate",  appointment.getDate().format(DATE_FMT));
        data.put("startTime",        appointment.getStartTime().format(TIME_FMT));
        data.put("waitlistType",     waitlist.getWaitlistType().name());
        data.put("expiresAt",        expiresAt.format(DATETIME_FMT));
        return data;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Crons
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Cada 15 minutos: verifica ofertas que expiraron el timeout de 24 horas
     * sin respuesta del usuario, y pasa al siguiente en la cola.
     */
    @Scheduled(cron = "0 */15 * * * *", zone = "America/Argentina/Buenos_Aires")
    public void expireStaleOffers() {
        TenantContext.clear();
        LocalDateTime cutoff = TimezoneUtils.nowDateTimeFallback().minusHours(OFFER_TIMEOUT_HOURS);
        List<Waitlist> expired = waitlistRepository.findExpiredOffers(cutoff);

        int expiredCount = 0;
        for (Waitlist w : expired) {
            try {
                // Fix Problem #6 (Round 3): process each waitlist entry in its own transaction.
                // Previously a single @Transactional wrapped all entries — one failure rolled back everything.
                // REQUIRES_NEW ensures each expiration is independent (same pattern as credit expiry).
                expireSingleOffer(w);
                expiredCount++;
            } catch (Exception e) {
                log.error("[Waitlist] Error expirando oferta de waitlist #{}: {}", w.getId(), e.getMessage(), e);
            }
        }

        if (expiredCount > 0) {
            log.info("[Waitlist] Expiradas {} ofertas sin respuesta", expiredCount);
        }
    }

    @org.springframework.transaction.annotation.Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void expireSingleOffer(Waitlist w) {
        log.info("[Waitlist] Oferta expirada para waitlist #{} (notificado a las {})", w.getId(), w.getNotifiedAt());
        Long appointmentId = w.getOfferedAppointmentId();
        w.setIsActive(false);
        waitlistRepository.save(w);

        if (appointmentId != null) {
            appointmentRepository.findById(appointmentId).ifPresent(this::notifyNextInLine);
        }
    }

    /** Cada domingo a las 3 AM: desactiva entradas creadas hace más de 90 días. */
    @Scheduled(cron = "0 0 3 * * SUN", zone = "America/Argentina/Buenos_Aires")
    @Transactional
    public void cleanupOldEntries() {
        TenantContext.clear();
        LocalDateTime cutoff = TimezoneUtils.nowDateTimeFallback().minusDays(CLEANUP_DAYS);
        int removed = waitlistRepository.deactivateOlderThan(cutoff);
        log.info("[Waitlist] Cleanup: {} entradas con más de {} días desactivadas", removed, CLEANUP_DAYS);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Helper
    // ─────────────────────────────────────────────────────────────────────────

    private Waitlist findAndValidateOwnership(Long waitlistId, Long userId) {
        Waitlist w = waitlistRepository.findById(waitlistId)
                .orElseThrow(() -> new IllegalArgumentException("Waitlist no encontrada: " + waitlistId));
        if (!w.getUser().getId().equals(userId)) {
            throw new IllegalStateException("No tenés permiso para operar sobre esta waitlist");
        }
        return w;
    }
}
