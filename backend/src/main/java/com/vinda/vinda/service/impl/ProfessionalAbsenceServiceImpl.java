package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.UnauthorizedException;
import com.vinda.vinda.model.dto.absence.AbsenceResponseDTO;
import com.vinda.vinda.model.dto.absence.CreateAbsenceRequestDTO;
import com.vinda.vinda.model.dto.absence.DayPatternDTO;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.AbsenceStatus;
import com.vinda.vinda.model.enums.AbsenceType;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.NotificationType;
import com.vinda.vinda.model.enums.PaymentMethod;
import com.vinda.vinda.model.enums.Weekday;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.*;
import com.vinda.vinda.service.ProfessionalAbsenceService;
import com.vinda.vinda.service.RealTimeNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import com.vinda.vinda.utils.TimezoneUtils;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Implementación de ProfessionalAbsenceService (#23 rediseño).
 *
 * Fase 1: compilación limpia con nueva interfaz.
 * Fase 2: lógica completa de aprobación, parciales, solapamiento.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProfessionalAbsenceServiceImpl implements ProfessionalAbsenceService {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final long DEFAULT_ABSENCE_RESPONSE_HOURS = 24L;

    private final ProfessionalAbsenceRepository absenceRepository;
    private final AppointmentRepository         appointmentRepository;
    private final RealTimeNotificationService   realTimeNotificationService;
    private final CreditServiceImpl             creditService;
    private final StrikePolicyRepository        strikePolicyRepository;
    private final UserRoleAssignmentRepository  userRoleAssignmentRepository;
    private final ProfessionalSubstitutionRepository substitutionRepository;
    private final AppointmentClientRepository   appointmentClientRepository;

    // ─────────────────────────────────────────────────────────────────────────
    // Profesional: solicitar ausencia
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public AbsenceResponseDTO requestAbsence(ProfessionalProfile professional, Company company,
                                              CreateAbsenceRequestDTO dto, UserAccount requester) {
        validateDates(dto);
        validateNoOverlap(professional, company, dto.getStartDate(), dto.getEndDate());

        ProfessionalAbsence absence = buildAbsence(professional, company, dto, requester);
        absence.setStatus(AbsenceStatus.REQUESTED);
        absence = absenceRepository.save(absence);

        saveDayPatterns(absence, dto);

        log.info("[Absence] Solicitud {} creada por profesional {} en empresa {} ({} → {})",
                absence.getId(), professional.getId(), company.getId(),
                dto.getStartDate(), dto.getEndDate());

        notifyOwnersAbsenceRequestPending(absence);

        // Reload with relations fetched to avoid LazyInitializationException after nested transaction (notifications)
        ProfessionalAbsence loaded = absenceRepository.findByIdWithDetails(absence.getId())
                .orElse(absence);
        return toDTO(loaded);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Owner: registro directo
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public AbsenceResponseDTO registerDirectAbsence(ProfessionalProfile professional, Company company,
                                                     CreateAbsenceRequestDTO dto, UserAccount registeredBy) {
        validateDates(dto);
        validateNoOverlap(professional, company, dto.getStartDate(), dto.getEndDate());

        ProfessionalAbsence absence = buildAbsence(professional, company, dto, registeredBy);
        absence.setStatus(AbsenceStatus.APPROVED);
        absence.setResolvedBy(registeredBy);
        absence.setResolvedAt(TimezoneUtils.nowDateTimeFallback());
        absence = absenceRepository.save(absence);

        saveDayPatterns(absence, dto);

        log.info("[Absence] Ausencia directa {} registrada por owner {} para profesional {} ({} → {})",
                absence.getId(), registeredBy.getId(), professional.getId(),
                dto.getStartDate(), dto.getEndDate());

        executeApprovalConsequences(absence);

        notifyProfessionalAbsenceRegisteredByOwner(absence);
        return toDTO(absence);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Owner: aprobar / rechazar
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public AbsenceResponseDTO approveAbsence(Long absenceId, Company company, UserAccount approvedBy) {
        ProfessionalAbsence absence = findAbsenceOrThrow(absenceId);
        validateBelongsToCompany(absence, company);

        if (absence.getStatus() != AbsenceStatus.REQUESTED) {
            throw new IllegalStateException("Solo se pueden aprobar ausencias en estado SOLICITADA");
        }

        absence.setStatus(AbsenceStatus.APPROVED);
        absence.setResolvedBy(approvedBy);
        absence.setResolvedAt(TimezoneUtils.nowDateTimeFallback());
        absence = absenceRepository.save(absence);

        log.info("[Absence] Ausencia {} aprobada por {}", absenceId, approvedBy.getId());

        executeApprovalConsequences(absence);

        notifyProfessionalAbsenceApproved(absence);
        return toDTO(absence);
    }

    @Override
    @Transactional
    public AbsenceResponseDTO rejectAbsence(Long absenceId, Company company, String rejectionReason, UserAccount rejectedBy) {
        ProfessionalAbsence absence = findAbsenceOrThrow(absenceId);
        validateBelongsToCompany(absence, company);

        if (absence.getStatus() != AbsenceStatus.REQUESTED) {
            throw new IllegalStateException("Solo se pueden rechazar ausencias en estado SOLICITADA");
        }

        absence.setStatus(AbsenceStatus.REJECTED);
        absence.setRejectionReason(rejectionReason);
        absence.setResolvedBy(rejectedBy);
        absence.setResolvedAt(TimezoneUtils.nowDateTimeFallback());
        absence = absenceRepository.save(absence);

        log.info("[Absence] Ausencia {} rechazada por {}: {}", absenceId, rejectedBy.getId(), rejectionReason);

        notifyProfessionalAbsenceRejected(absence, rejectionReason);
        return toDTO(absence);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Cancelación
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public AbsenceResponseDTO cancelAbsence(Long absenceId, ProfessionalProfile professional) {
        ProfessionalAbsence absence = findAbsenceOrThrow(absenceId);

        if (!absence.getProfessional().getId().equals(professional.getId())) {
            throw new SecurityException("No tiene permiso para cancelar esta ausencia");
        }
        if (!absence.getStatus().isCancellable()) {
            throw new IllegalStateException("La ausencia no se puede cancelar en su estado actual (" + absence.getStatus() + ")");
        }

        boolean wasApproved = absence.getStatus() == AbsenceStatus.APPROVED;
        absence.setStatus(AbsenceStatus.CANCELLED);
        absence = absenceRepository.save(absence);
        log.info("[Absence] Ausencia {} cancelada por profesional {}", absenceId, professional.getId());

        if (wasApproved) {
            int restored = restoreCancelledSlots(absence);
            if (restored > 0) {
                log.info("[Absence] {} slot(s) restaurados tras cancelar ausencia {}", restored, absenceId);
            }
        }
        return toDTO(absence);
    }

    @Override
    @Transactional
    public AbsenceResponseDTO cancelAbsenceAsOwner(Long absenceId, Company company, UserAccount cancelledBy) {
        ProfessionalAbsence absence = findAbsenceOrThrow(absenceId);
        validateBelongsToCompany(absence, company);

        if (!absence.getStatus().isCancellable()) {
            throw new IllegalStateException("La ausencia no se puede cancelar en su estado actual (" + absence.getStatus() + ")");
        }

        boolean wasApproved = absence.getStatus() == AbsenceStatus.APPROVED;
        absence.setStatus(AbsenceStatus.CANCELLED);
        absence = absenceRepository.save(absence);
        log.info("[Absence] Ausencia {} cancelada por owner {}", absenceId, cancelledBy.getId());

        if (wasApproved) {
            int restored = restoreCancelledSlots(absence);
            if (restored > 0) {
                log.info("[Absence] {} slot(s) restaurados tras cancelar ausencia {}", restored, absenceId);
            }
        }
        return toDTO(absence);
    }

    private int restoreCancelledSlots(ProfessionalAbsence absence) {
        List<Appointment> cancelledSlots = appointmentRepository.findCancelledByAbsenceWithoutClients(
                absence.getProfessional(), absence.getStartDate(), absence.getEndDate());

        int restored = 0;
        for (Appointment slot : cancelledSlots) {
            if (!isSlotCoveredByAbsence(absence, slot)) continue;
            slot.setStatus(AppointmentStatus.AVAILABLE);
            slot.setCancellationReason(null);
            slot.setCancelledAt(null);
            appointmentRepository.save(slot);
            restored++;
        }
        return restored;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Listados
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public List<AbsenceResponseDTO> listAbsences(ProfessionalProfile professional) {
        return absenceRepository
                .findByProfessionalOrderByStartDateDesc(professional)
                .stream()
                .map(this::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<AbsenceResponseDTO> listPendingRequests(Company company) {
        return absenceRepository
                .findPendingRequestsByCompany(company)
                .stream()
                .map(this::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<AbsenceResponseDTO> listCompanyAbsences(Company company) {
        return absenceRepository
                .findByCompanyOrderByStartDateDesc(company)
                .stream()
                .map(this::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public AbsenceResponseDTO getAbsenceForOwner(Long absenceId, Company company) {
        ProfessionalAbsence absence = absenceRepository.findById(absenceId)
                .orElseThrow(() -> new EntityNotFoundException("ProfessionalAbsence", absenceId));
        if (absence.getCompany() == null || !absence.getCompany().getId().equals(company.getId())) {
            throw new UnauthorizedException("La ausencia no pertenece a esta empresa");
        }
        return toDTO(absence);
    }

    @Override
    @Transactional(readOnly = true)
    public AbsenceResponseDTO getAbsenceForProfessional(Long absenceId, ProfessionalProfile professional) {
        ProfessionalAbsence absence = absenceRepository.findById(absenceId)
                .orElseThrow(() -> new EntityNotFoundException("ProfessionalAbsence", absenceId));
        if (!absence.getProfessional().getId().equals(professional.getId())) {
            throw new UnauthorizedException("No tiene permiso para ver esta ausencia");
        }
        return toDTO(absence);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Preview de impacto (QW-6 / D5)
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public Map<String, Object> getApprovalImpactPreview(Long absenceId, Company company) {
        ProfessionalAbsence absence = findAbsenceOrThrow(absenceId);
        validateBelongsToCompany(absence, company);

        List<Appointment> available = appointmentRepository
                .findByProfessionalAndDateBetweenAndStatus(
                        absence.getProfessional(), absence.getStartDate(),
                        absence.getEndDate(), AppointmentStatus.AVAILABLE);

        List<Appointment> active = appointmentRepository
                .findActiveByProfessionalAndDateRange(
                        absence.getProfessional(), absence.getStartDate(), absence.getEndDate());

        int emptySlots = 0;
        int appointmentsWithClients = 0;

        for (Appointment slot : available) {
            if (!isSlotCoveredByAbsence(absence, slot)) continue;
            if (slot.getCurrentParticipants() == null || slot.getCurrentParticipants() == 0) {
                emptySlots++;
            }
        }

        for (Appointment appt : active) {
            if (!isSlotCoveredByAbsence(absence, appt)) continue;
            appointmentsWithClients++;
        }

        Map<String, Object> preview = new HashMap<>();
        preview.put("absenceId", absenceId);
        preview.put("emptySlotsToCancel", emptySlots);
        preview.put("appointmentsWithClients", appointmentsWithClients);
        preview.put("totalAffected", emptySlots + appointmentsWithClients);
        return preview;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Verificación de ausencia (usado por generación y booking)
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    public boolean isAbsentOn(ProfessionalProfile professional, LocalDate date) {
        List<ProfessionalAbsence> absences = absenceRepository.findApprovedAbsencesOn(professional, date);
        if (absences.isEmpty()) return false;

        for (ProfessionalAbsence absence : absences) {
            if (absence.getAbsenceType() == AbsenceType.FULL_DAY) {
                return true;
            }
            List<AbsenceDayPattern> patterns = absence.getDayPatterns();
            if (patterns == null || patterns.isEmpty()) continue;
            Weekday dow = Weekday.fromValue(date.getDayOfWeek().getValue());
            for (AbsenceDayPattern pattern : patterns) {
                if (pattern.getDayOfWeek() == dow && Boolean.TRUE.equals(pattern.getAllDay())) {
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public List<com.vinda.vinda.model.value.TimeRange> getAbsenceBlockedRanges(
            ProfessionalProfile professional, LocalDate date) {
        List<ProfessionalAbsence> absences = absenceRepository.findApprovedAbsencesOn(professional, date);
        if (absences.isEmpty()) return List.of();

        List<com.vinda.vinda.model.value.TimeRange> ranges = new ArrayList<>();
        for (ProfessionalAbsence absence : absences) {
            if (absence.getAbsenceType() == AbsenceType.FULL_DAY) {
                return List.of(new com.vinda.vinda.model.value.TimeRange(
                        LocalTime.MIN, LocalTime.of(23, 59)));
            }
            List<AbsenceDayPattern> patterns = absence.getDayPatterns();
            if (patterns == null || patterns.isEmpty()) continue;
            Weekday dow = Weekday.fromValue(date.getDayOfWeek().getValue());
            for (AbsenceDayPattern pattern : patterns) {
                if (pattern.getDayOfWeek() != dow) continue;
                if (Boolean.TRUE.equals(pattern.getAllDay())) {
                    return List.of(new com.vinda.vinda.model.value.TimeRange(
                            LocalTime.MIN, LocalTime.of(23, 59)));
                }
                if (pattern.getStartTime() != null && pattern.getEndTime() != null) {
                    ranges.add(new com.vinda.vinda.model.value.TimeRange(
                            pattern.getStartTime(), pattern.getEndTime()));
                }
            }
        }
        return ranges;
    }

    @Override
    public boolean isAbsentAt(ProfessionalProfile professional, LocalDate date, LocalTime time) {
        if (time == null) return isAbsentOn(professional, date);
        List<ProfessionalAbsence> absences = absenceRepository.findApprovedAbsencesOn(professional, date);
        if (absences.isEmpty()) return false;

        for (ProfessionalAbsence absence : absences) {
            if (absence.getAbsenceType() == AbsenceType.FULL_DAY) {
                return true;
            }
            List<AbsenceDayPattern> patterns = absence.getDayPatterns();
            if (patterns == null || patterns.isEmpty()) continue;
            Weekday dow = Weekday.fromValue(date.getDayOfWeek().getValue());
            for (AbsenceDayPattern pattern : patterns) {
                if (pattern.getDayOfWeek() == dow && pattern.coversTime(time)) {
                    return true;
                }
            }
        }
        return false;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Consecuencias de aprobación (cancelar vacíos + notificar clientes)
    // ─────────────────────────────────────────────────────────────────────────

    private void executeApprovalConsequences(ProfessionalAbsence absence) {
        int cancelledSlots = cancelAvailableSlots(absence);
        if (cancelledSlots > 0) {
            log.info("[Absence] {} slot(s) AVAILABLE cancelados por ausencia {}", cancelledSlots, absence.getId());
        }

        Set<LocalDate> datesWithSubstitute = computeDatesWithSubstitute(absence);
        refundCreditsForAffectedAppointments(absence, datesWithSubstitute);
        cancelFixedClassSessionsWithoutSubstitute(absence, datesWithSubstitute);

        notifyAffectedClientsAsync(absence.getId(), absence.getProfessional().getId(),
                absence.getStartDate(), absence.getEndDate());
    }

    private Set<LocalDate> computeDatesWithSubstitute(ProfessionalAbsence absence) {
        Set<LocalDate> result = new HashSet<>();
        Long profId = absence.getProfessional().getId();
        LocalDate d = absence.getStartDate();
        while (!d.isAfter(absence.getEndDate())) {
            if (substitutionRepository.findActiveSubstitutionForDate(profId, d).isPresent()) {
                result.add(d);
            }
            d = d.plusDays(1);
        }
        return result;
    }

    /**
     * Si no hay suplente asignado para la ausencia, cancela las sesiones de clase fija
     * afectadas y notifica a los inscriptos con FIXED_CLASS_SESSION_CANCELLED.
     */
    private void cancelFixedClassSessionsWithoutSubstitute(ProfessionalAbsence absence, Set<LocalDate> datesWithSubstitute) {
        LocalDate start = absence.getStartDate();
        LocalDate end = absence.getEndDate();

        List<Appointment> affected = appointmentRepository.findByProfessionalAndDateBetween(
                absence.getProfessional(), start, end);

        int cancelledFixedSessions = 0;
        Set<Long> notifiedUserIds = new HashSet<>();
        String professionalName = absence.getProfessional().getFullName() != null
                ? absence.getProfessional().getFullName() : "el profesional";

        for (Appointment apt : affected) {
            if (apt.getStatus() == null || !apt.getStatus().isActive()) continue;
            if (!isSlotCoveredByAbsence(absence, apt)) continue;
            if (datesWithSubstitute.contains(apt.getDate())) continue;
            if (apt.getFixedClassEnrollmentId() == null
                    && (apt.getPaymentMethod() != PaymentMethod.FIXED_CLASS_MONTHLY)) continue;

            apt.setStatus(AppointmentStatus.CANCELLED);
            apt.setCancellationReason("Sesión cancelada por ausencia del profesional sin suplente");
            apt.setCancelledAt(TimezoneUtils.nowDateTimeFallback());
            apt.setCancelledWithinPolicy(true);
            appointmentRepository.save(apt);
            cancelledFixedSessions++;

            List<AppointmentClient> clients = appointmentClientRepository.findByAppointmentId(apt.getId());
            for (AppointmentClient ac : clients) {
                if (ac.getClient() == null || ac.getClient().getUserAccount() == null) continue;
                Long userId = ac.getClient().getUserAccount().getId();
                if (notifiedUserIds.contains(userId)) continue;

                try {
                    Map<String, Object> data = new HashMap<>();
                    data.put("professionalName", professionalName);
                    data.put("appointmentDate", apt.getDate().format(DATE_FMT));
                    data.put("startTime", apt.getStartTime() != null ? apt.getStartTime().toString() : "");
                    data.put("reason", "Ausencia del profesional sin suplente disponible");

                    realTimeNotificationService.createAndSendNotification(
                            ac.getClient().getUserAccount(),
                            NotificationType.FIXED_CLASS_SESSION_CANCELLED, data);
                    notifiedUserIds.add(userId);
                } catch (Exception e) {
                    log.warn("[Absence] Error notificando inscripto {} de sesión cancelada: {}",
                            userId, e.getMessage());
                }
            }
        }

        if (cancelledFixedSessions > 0) {
            log.info("[Absence] {} sesión(es) de clase fija canceladas por ausencia {} sin suplente (suplente en {} de {} días), "
                    + "{} inscripto(s) notificado(s)", cancelledFixedSessions, absence.getId(),
                    datesWithSubstitute.size(), java.time.temporal.ChronoUnit.DAYS.between(start, end) + 1,
                    notifiedUserIds.size());
        }
    }

    /**
     * Cuando una ausencia se aprueba y no hay suplente, devuelve créditos
     * a los clientes que pagaron con membresía los turnos afectados.
     */
    private void refundCreditsForAffectedAppointments(ProfessionalAbsence absence, Set<LocalDate> datesWithSubstitute) {
        List<Appointment> affected = appointmentRepository.findByProfessionalAndDateBetween(
                absence.getProfessional(), absence.getStartDate(), absence.getEndDate());

        int refunded = 0;
        for (Appointment apt : affected) {
            if (apt.getStatus() == null || !apt.getStatus().isActive()) continue;
            if (!isSlotCoveredByAbsence(absence, apt)) continue;
            if (datesWithSubstitute.contains(apt.getDate())) continue;
            if (apt.getCreditTransactionId() == null) continue;

            try {
                creditService.refundCredits(apt);
                refunded++;
                log.info("[Absence] Créditos devueltos para turno {} (ausencia {})", apt.getId(), absence.getId());
            } catch (Exception e) {
                log.warn("[Absence] Error devolviendo créditos para turno {}: {}", apt.getId(), e.getMessage());
            }
        }
        if (refunded > 0) {
            log.info("[Absence] {} turno(s) con créditos devueltos por ausencia {}", refunded, absence.getId());
        }
    }

    private int cancelAvailableSlots(ProfessionalAbsence absence) {
        ProfessionalProfile professional = absence.getProfessional();
        List<Appointment> availableSlots = appointmentRepository
                .findByProfessionalAndDateBetweenAndStatus(
                        professional, absence.getStartDate(), absence.getEndDate(), AppointmentStatus.AVAILABLE);

        int cancelled = 0;
        for (Appointment slot : availableSlots) {
            if (slot.getCurrentParticipants() != null && slot.getCurrentParticipants() > 0) {
                continue;
            }
            if (!isSlotCoveredByAbsence(absence, slot)) {
                continue;
            }
            slot.setStatus(AppointmentStatus.CANCELLED);
            slot.setCancellationReason("Ausencia del profesional — cancelación automática de slot disponible");
            slot.setCancelledAt(TimezoneUtils.nowDateTimeFallback());
            appointmentRepository.save(slot);
            cancelled++;
        }
        return cancelled;
    }

    /**
     * Verifica si un slot específico cae dentro de la cobertura de la ausencia.
     * Para FULL_DAY siempre true. Para TIME_RANGE cruza día y hora.
     */
    private boolean isSlotCoveredByAbsence(ProfessionalAbsence absence, Appointment slot) {
        if (absence.getAbsenceType() == AbsenceType.FULL_DAY) {
            return true;
        }
        if (slot.getStartTime() == null || slot.getDate() == null) {
            return false;
        }
        List<AbsenceDayPattern> patterns = absence.getDayPatterns();
        if (patterns == null || patterns.isEmpty()) {
            return false;
        }
        Weekday dow = Weekday.fromValue(slot.getDate().getDayOfWeek().getValue());
        for (AbsenceDayPattern pattern : patterns) {
            if (pattern.getDayOfWeek() == dow && pattern.coversTime(slot.getStartTime())) {
                return true;
            }
        }
        return false;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Cron: cancela turnos sin respuesta
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public void processPendingAbsenceCancellations() {
        LocalDate today = LocalDate.now();
        LocalDateTime now = TimezoneUtils.nowDateTimeFallback();

        List<ProfessionalAbsence> candidates = absenceRepository.findNotifiedApprovedAbsences(today);
        if (candidates.isEmpty()) return;

        int totalCancelled = 0;
        int absencesProcessed = 0;

        for (ProfessionalAbsence absence : candidates) {
            int hours = getAbsenceResponseHours(absence.getCompany());
            LocalDateTime deadline = absence.getNotifiedAt().plusHours(hours);

            if (now.isBefore(deadline)) {
                continue;
            }

            absencesProcessed++;
            List<Appointment> active = appointmentRepository
                    .findActiveByProfessionalAndDateRange(
                            absence.getProfessional(),
                            absence.getStartDate(),
                            absence.getEndDate());

            int cancelledForAbsence = 0;
            for (Appointment appt : active) {
                if (!isSlotCoveredByAbsence(absence, appt)) continue;

                appt.setStatus(AppointmentStatus.CANCELLED);
                appt.setCancellationReason("Ausencia del profesional — cancelación automática");
                appt.setCancelledWithinPolicy(true);
                appt.setCancelledAt(now);
                appointmentRepository.save(appt);
                cancelledForAbsence++;

                notifyClientAbsenceAutoCancelled(appt, absence);
            }

            if (cancelledForAbsence > 0) {
                absence.setAffectedAppointmentsCount(
                        (absence.getAffectedAppointmentsCount() != null ? absence.getAffectedAppointmentsCount() : 0)
                        + cancelledForAbsence);
                absenceRepository.save(absence);
                log.info("[Absence] Ausencia {}: {} turno(s) auto-cancelados (empresa={}, plazo={}h)",
                        absence.getId(), cancelledForAbsence,
                        absence.getCompany() != null ? absence.getCompany().getId() : "?", hours);
            }

            totalCancelled += cancelledForAbsence;
        }

        if (absencesProcessed > 0) {
            log.info("[Absence] Cron completado: {} ausencia(s) procesadas, {} turno(s) auto-cancelados",
                    absencesProcessed, totalCancelled);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Notificación async a clientes afectados
    // ─────────────────────────────────────────────────────────────────────────

    @Async
    @Transactional
    public void notifyAffectedClientsAsync(Long absenceId, Long professionalId,
                                           LocalDate startDate, LocalDate endDate) {
        ProfessionalAbsence absence = absenceRepository.findById(absenceId).orElse(null);
        if (absence == null) return;

        List<Appointment> affected = appointmentRepository
                .findActiveByProfessionalAndDateRange(absence.getProfessional(), startDate, endDate);

        // Filtrar solo los turnos cubiertos por la ausencia (relevante para TIME_RANGE)
        affected = affected.stream()
                .filter(appt -> isSlotCoveredByAbsence(absence, appt))
                .collect(Collectors.toList());

        if (affected.isEmpty()) {
            log.info("[Absence] Sin turnos activos afectados por ausencia {}", absenceId);
            absence.setNotifiedAt(TimezoneUtils.nowDateTimeFallback());
            absence.setAffectedAppointmentsCount(0);
            absenceRepository.save(absence);
            return;
        }

        String professionalName = absence.getProfessional().getFullName();
        int notified = 0;

        for (Appointment appt : affected) {
            if (appt.getClient() == null || appt.getClient().getUserAccount() == null) continue;
            try {
                Map<String, Object> data = buildNotificationData(appt, absence, professionalName);
                realTimeNotificationService.createAndSendNotification(
                        appt.getClient().getUserAccount(),
                        NotificationType.PROFESSIONAL_ABSENCE,
                        data);
                notified++;
            } catch (Exception e) {
                log.error("[Absence] Error notificando cliente {} para turno {}: {}",
                        appt.getClient().getId(), appt.getId(), e.getMessage());
            }
        }

        absence.setNotifiedAt(TimezoneUtils.nowDateTimeFallback());
        absence.setAffectedAppointmentsCount(notified);
        absenceRepository.save(absence);

        log.info("[Absence] Ausencia {}: {} cliente(s) notificado(s) de {} turnos afectados",
                absenceId, notified, affected.size());
    }

    private Map<String, Object> buildNotificationData(Appointment appt,
                                                       ProfessionalAbsence absence,
                                                       String professionalName) {
        int hours = absence.getCompany() != null
                ? getAbsenceResponseHours(absence.getCompany())
                : (int) DEFAULT_ABSENCE_RESPONSE_HOURS;
        Map<String, Object> data = new HashMap<>();
        data.put("absenceId",        absence.getId());
        data.put("appointmentId",    appt.getId());
        data.put("professionalName", professionalName);
        data.put("startDate",        absence.getStartDate().format(DATE_FMT));
        data.put("endDate",          absence.getEndDate().format(DATE_FMT));
        data.put("appointmentDate",  appt.getDate().format(DATE_FMT));
        data.put("startTime",        appt.getStartTime().toString());
        data.put("serviceName",      appt.getService() != null ? appt.getService().getName() : "el servicio");
        data.put("expiresAtHours",   String.valueOf(hours));
        return data;
    }

    private int getAbsenceResponseHours(Company company) {
        if (company == null) return (int) DEFAULT_ABSENCE_RESPONSE_HOURS;
        return strikePolicyRepository.findByCompany(company)
                .map(p -> p.getAbsenceResponseHours() != null ? p.getAbsenceResponseHours() : 24)
                .orElse(24);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Validaciones
    // ─────────────────────────────────────────────────────────────────────────

    private void validateDates(CreateAbsenceRequestDTO dto) {
        if (dto.getEndDate().isBefore(dto.getStartDate())) {
            throw new IllegalArgumentException("La fecha de fin no puede ser anterior a la de inicio");
        }
        if (dto.getStartDate().isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("No se puede registrar una ausencia para fechas pasadas");
        }
        if (dto.getAbsenceType() == AbsenceType.TIME_RANGE) {
            if (dto.getDayPatterns() == null || dto.getDayPatterns().isEmpty()) {
                throw new IllegalArgumentException("Las ausencias parciales requieren al menos un patrón de día/hora");
            }
            for (DayPatternDTO p : dto.getDayPatterns()) {
                if (!Boolean.TRUE.equals(p.getAllDay()) && (p.getStartTime() == null || p.getEndTime() == null)) {
                    throw new IllegalArgumentException("Los patrones horarios requieren hora de inicio y fin");
                }
                if (!Boolean.TRUE.equals(p.getAllDay()) && p.getStartTime() != null && p.getEndTime() != null
                        && !p.getEndTime().isAfter(p.getStartTime())) {
                    throw new IllegalArgumentException("La hora de fin debe ser posterior a la de inicio en cada patrón");
                }
            }
        }
    }

    private void validateNoOverlap(ProfessionalProfile professional, Company company,
                                    LocalDate startDate, LocalDate endDate) {
        List<ProfessionalAbsence> overlapping = absenceRepository
                .findOverlappingAbsences(professional, company, startDate, endDate);
        if (!overlapping.isEmpty()) {
            ProfessionalAbsence existing = overlapping.get(0);
            throw new IllegalStateException(String.format(
                    "Ya existe una ausencia (%s → %s) que se solapa con las fechas seleccionadas",
                    existing.getStartDate(), existing.getEndDate()));
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Builders
    // ─────────────────────────────────────────────────────────────────────────

    private ProfessionalAbsence buildAbsence(ProfessionalProfile professional, Company company,
                                              CreateAbsenceRequestDTO dto, UserAccount createdBy) {
        return ProfessionalAbsence.builder()
                .professional(professional)
                .company(company)
                .startDate(dto.getStartDate())
                .endDate(dto.getEndDate())
                .absenceType(dto.getAbsenceType() != null ? dto.getAbsenceType() : AbsenceType.FULL_DAY)
                .reason(dto.getReason())
                .createdBy(createdBy)
                .build();
    }

    private void saveDayPatterns(ProfessionalAbsence absence, CreateAbsenceRequestDTO dto) {
        if (dto.getAbsenceType() != AbsenceType.TIME_RANGE || dto.getDayPatterns() == null) return;

        for (DayPatternDTO p : dto.getDayPatterns()) {
            AbsenceDayPattern pattern = AbsenceDayPattern.builder()
                    .absence(absence)
                    .dayOfWeek(p.getDayOfWeek())
                    .allDay(Boolean.TRUE.equals(p.getAllDay()))
                    .startTime(p.getStartTime())
                    .endTime(p.getEndTime())
                    .build();
            absence.getDayPatterns().add(pattern);
        }
        absenceRepository.save(absence);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Mapper
    // ─────────────────────────────────────────────────────────────────────────

    private AbsenceResponseDTO toDTO(ProfessionalAbsence a) {
        ProfessionalProfile prof = a.getProfessional();

        List<DayPatternDTO> patterns = null;
        if (a.getDayPatterns() != null && !a.getDayPatterns().isEmpty()) {
            patterns = a.getDayPatterns().stream()
                    .map(p -> DayPatternDTO.builder()
                            .dayOfWeek(p.getDayOfWeek())
                            .allDay(p.getAllDay())
                            .startTime(p.getStartTime())
                            .endTime(p.getEndTime())
                            .build())
                    .collect(Collectors.toList());
        }

        return AbsenceResponseDTO.builder()
                .id(a.getId())
                .professionalId(prof != null ? prof.getId() : null)
                .professionalName(prof != null && prof.getFullName() != null ? prof.getFullName() : "")
                .companyId(a.getCompany() != null ? a.getCompany().getId() : null)
                .startDate(a.getStartDate())
                .endDate(a.getEndDate())
                .absenceType(a.getAbsenceType())
                .status(a.getStatus())
                .reason(a.getReason())
                .rejectionReason(a.getRejectionReason())
                .createdById(a.getCreatedBy() != null ? a.getCreatedBy().getId() : null)
                .createdByName(a.getCreatedBy() != null ? a.getCreatedBy().getEmail() : null)
                .resolvedById(a.getResolvedBy() != null ? a.getResolvedBy().getId() : null)
                .resolvedByName(a.getResolvedBy() != null ? a.getResolvedBy().getEmail() : null)
                .resolvedAt(a.getResolvedAt())
                .affectedAppointmentsCount(a.getAffectedAppointmentsCount())
                .notifiedAt(a.getNotifiedAt())
                .createdAt(a.getCreatedAt())
                .dayPatterns(patterns)
                .cancelled(a.getStatus() == AbsenceStatus.CANCELLED)
                .build();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Notificaciones (Fase 6)
    // ─────────────────────────────────────────────────────────────────────────

    private void notifyOwnersAbsenceRequestPending(ProfessionalAbsence absence) {
        if (absence.getCompany() == null) return;
        List<UserRoleAssignment> assignments = userRoleAssignmentRepository.findByCompany(absence.getCompany());
        Set<Long> notified = new HashSet<>();
        Map<String, Object> data = new HashMap<>();
        data.put("professionalName", absence.getProfessional() != null && absence.getProfessional().getFullName() != null
                ? absence.getProfessional().getFullName() : "Un profesional");
        data.put("startDate", absence.getStartDate().format(DATE_FMT));
        data.put("endDate", absence.getEndDate().format(DATE_FMT));
        data.put("absenceId", absence.getId());
        for (UserRoleAssignment a : assignments) {
            if (!Boolean.TRUE.equals(a.getIsActive())) continue;
            if (a.getRole() != UserRole.OWNER && a.getRole() != UserRole.SUPERVISOR) continue;
            if (a.getUserAccount() == null || notified.contains(a.getUserAccount().getId())) continue;
            try {
                realTimeNotificationService.createAndSendNotification(
                        a.getUserAccount(), NotificationType.ABSENCE_REQUEST_PENDING, data);
                notified.add(a.getUserAccount().getId());
            } catch (Exception e) {
                log.warn("[Absence] Error notificando owner/supervisor {}: {}", a.getUserAccount().getId(), e.getMessage());
            }
        }
    }

    private void notifyProfessionalAbsenceApproved(ProfessionalAbsence absence) {
        if (absence.getProfessional() == null || absence.getProfessional().getUserAccount() == null) return;
        Map<String, Object> data = new HashMap<>();
        data.put("startDate", absence.getStartDate().format(DATE_FMT));
        data.put("endDate", absence.getEndDate().format(DATE_FMT));
        try {
            realTimeNotificationService.createAndSendNotification(
                    absence.getProfessional().getUserAccount(), NotificationType.ABSENCE_APPROVED, data);
        } catch (Exception e) {
            log.warn("[Absence] Error notificando profesional aprobación: {}", e.getMessage());
        }
    }

    private void notifyProfessionalAbsenceRejected(ProfessionalAbsence absence, String reason) {
        if (absence.getProfessional() == null || absence.getProfessional().getUserAccount() == null) return;
        Map<String, Object> data = new HashMap<>();
        data.put("rejectionReason", reason != null ? reason : "");
        data.put("startDate", absence.getStartDate().format(DATE_FMT));
        data.put("endDate", absence.getEndDate().format(DATE_FMT));
        try {
            realTimeNotificationService.createAndSendNotification(
                    absence.getProfessional().getUserAccount(), NotificationType.ABSENCE_REJECTED, data);
        } catch (Exception e) {
            log.warn("[Absence] Error notificando profesional rechazo: {}", e.getMessage());
        }
    }

    private void notifyProfessionalAbsenceRegisteredByOwner(ProfessionalAbsence absence) {
        if (absence.getProfessional() == null || absence.getProfessional().getUserAccount() == null) return;
        Map<String, Object> data = new HashMap<>();
        data.put("startDate", absence.getStartDate().format(DATE_FMT));
        data.put("endDate", absence.getEndDate().format(DATE_FMT));
        try {
            realTimeNotificationService.createAndSendNotification(
                    absence.getProfessional().getUserAccount(), NotificationType.ABSENCE_REGISTERED_BY_OWNER, data);
        } catch (Exception e) {
            log.warn("[Absence] Error notificando profesional ausencia registrada: {}", e.getMessage());
        }
    }

    private void notifyClientAbsenceAutoCancelled(Appointment appt, ProfessionalAbsence absence) {
        if (appt.getClient() == null || appt.getClient().getUserAccount() == null) return;
        Map<String, Object> data = new HashMap<>();
        data.put("professionalName", absence.getProfessional() != null ? absence.getProfessional().getFullName() : "el profesional");
        data.put("serviceName", appt.getService() != null ? appt.getService().getName() : "el servicio");
        data.put("appointmentDate", appt.getDate().format(DATE_FMT));
        data.put("startTime", appt.getStartTime() != null ? appt.getStartTime().toString() : "");
        try {
            realTimeNotificationService.createAndSendNotification(
                    appt.getClient().getUserAccount(), NotificationType.ABSENCE_AUTO_CANCELLED, data);
        } catch (Exception e) {
            log.warn("[Absence] Error notificando cliente auto-cancelación: {}", e.getMessage());
        }
    }

    // ─────────────────────────────────────────────────────────────────────────

    private ProfessionalAbsence findAbsenceOrThrow(Long absenceId) {
        return absenceRepository.findById(absenceId)
                .orElseThrow(() -> new EntityNotFoundException("ProfessionalAbsence", absenceId));
    }

    private void validateBelongsToCompany(ProfessionalAbsence absence, Company company) {
        if (absence.getCompany() == null || !absence.getCompany().getId().equals(company.getId())) {
            throw new UnauthorizedException("La ausencia no pertenece a esta empresa");
        }
    }
}
