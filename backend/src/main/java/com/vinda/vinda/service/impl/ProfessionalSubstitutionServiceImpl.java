package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.NotificationType;
import com.vinda.vinda.repository.AppointmentClientRepository;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.repository.ProfessionalServiceRepository;
import com.vinda.vinda.repository.ProfessionalSubstitutionRepository;
import com.vinda.vinda.service.RealTimeNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Gestión de suplencias de profesional.
 *
 * Cuando un profesional tiene ausencia aprobada, el owner puede asignar un suplente.
 * El suplente toma los turnos del titular sin cancelarlos.
 * Los clientes inscriptos reciben notificación del cambio de profesional.
 */
@Slf4j
@org.springframework.stereotype.Service
@RequiredArgsConstructor
public class ProfessionalSubstitutionServiceImpl implements com.vinda.vinda.service.ProfessionalSubstitutionService {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final ProfessionalSubstitutionRepository substitutionRepository;
    private final ProfessionalProfileRepository professionalProfileRepository;
    private final AppointmentRepository appointmentRepository;
    private final ProfessionalServiceRepository professionalServiceRepository;
    private final AppointmentClientRepository appointmentClientRepository;
    private final RealTimeNotificationService realTimeNotificationService;

    @Transactional
    public ProfessionalSubstitution createSubstitution(Company company, Long originalProfessionalId,
                                                        Long substituteProfessionalId,
                                                        LocalDate startDate, LocalDate endDate,
                                                        String reason) {
        ProfessionalProfile original = professionalProfileRepository.findById(originalProfessionalId)
                .orElseThrow(() -> new EntityNotFoundException("ProfessionalProfile", originalProfessionalId));

        ProfessionalProfile substitute = professionalProfileRepository.findById(substituteProfessionalId)
                .orElseThrow(() -> new EntityNotFoundException("ProfessionalProfile", substituteProfessionalId));

        if (original.getId().equals(substitute.getId())) {
            throw new BadRequestException("El suplente no puede ser el mismo profesional");
        }

        if (endDate.isBefore(startDate)) {
            throw new BadRequestException("La fecha de fin debe ser posterior a la de inicio");
        }

        validateSubstituteHasRequiredServices(original, substitute, startDate, endDate);

        ProfessionalSubstitution substitution = ProfessionalSubstitution.builder()
                .company(company)
                .originalProfessional(original)
                .substituteProfessional(substitute)
                .startDate(startDate)
                .endDate(endDate)
                .reason(reason)
                .isActive(true)
                .build();

        substitution = substitutionRepository.save(substitution);

        int reassigned = reassignAppointments(original, substitute, startDate, endDate);

        notifyAffectedClients(original, substitute, startDate, endDate);

        log.info("Suplencia creada: {} suplanta a {} del {} al {} ({} turnos reasignados)",
                substitute.getFullName(), original.getFullName(), startDate, endDate, reassigned);
        return substitution;
    }

    @Transactional
    public ProfessionalSubstitution cancelSubstitution(Long substitutionId) {
        ProfessionalSubstitution sub = substitutionRepository.findById(substitutionId)
                .orElseThrow(() -> new EntityNotFoundException("ProfessionalSubstitution", substitutionId));

        if (!Boolean.TRUE.equals(sub.getIsActive())) {
            throw new BadRequestException("Esta suplencia ya está cancelada");
        }

        int restored = reassignAppointments(sub.getSubstituteProfessional(),
                sub.getOriginalProfessional(), sub.getStartDate(), sub.getEndDate());

        sub.setIsActive(false);
        sub = substitutionRepository.save(sub);

        log.info("Suplencia cancelada: ID={}, turnos restaurados={}", substitutionId, restored);
        return sub;
    }

    @Transactional(readOnly = true)
    public List<ProfessionalSubstitution> getActiveSubstitutions(Long companyId) {
        return substitutionRepository.findByCompanyIdAndIsActive(companyId, true);
    }

    @Transactional(readOnly = true)
    public List<ProfessionalSubstitution> getSubstitutionsForProfessional(Long professionalId) {
        return substitutionRepository.findByOriginalProfessionalIdAndIsActive(professionalId, true);
    }

    /**
     * Consulta si un profesional tiene suplente activo en una fecha.
     * Usado por el flujo de disponibilidad para mostrar al suplente en vez del titular.
     */
    @Transactional(readOnly = true)
    public Optional<ProfessionalSubstitution> getActiveSubstitutionForDate(Long professionalId, LocalDate date) {
        return substitutionRepository.findActiveSubstitutionForDate(professionalId, date);
    }

    /**
     * Reasigna turnos activos de un profesional a otro en un rango de fechas.
     * Solo reasigna turnos CONFIRMED, PENDING, PENDING_APPROVAL (no los ya cancelados o completados).
     */
    private int reassignAppointments(ProfessionalProfile from, ProfessionalProfile to,
                                      LocalDate startDate, LocalDate endDate) {
        List<Appointment> appointments = appointmentRepository.findByProfessionalAndDateBetween(
                from, startDate, endDate);

        int count = 0;
        for (Appointment apt : appointments) {
            if (apt.getStatus() != null && apt.getStatus().isActive()) {
                apt.setProfessional(to);
                appointmentRepository.save(apt);
                count++;
            }
        }
        return count;
    }

    /**
     * Verifica que el suplente tenga asignado al menos los mismos servicios
     * que los turnos afectados del titular requieren.
     */
    private void validateSubstituteHasRequiredServices(ProfessionalProfile original,
                                                        ProfessionalProfile substitute,
                                                        LocalDate startDate, LocalDate endDate) {
        List<Appointment> affected = appointmentRepository.findByProfessionalAndDateBetween(
                original, startDate, endDate);

        Set<Long> requiredServiceIds = affected.stream()
                .filter(apt -> apt.getStatus() != null && apt.getStatus().isActive())
                .filter(apt -> apt.getService() != null)
                .map(apt -> apt.getService().getId())
                .collect(Collectors.toSet());

        if (requiredServiceIds.isEmpty()) return;

        List<ProfessionalService> substituteServices = professionalServiceRepository
                .findByProfessionalAndIsActive(substitute, true);

        Set<Long> substituteServiceIds = substituteServices.stream()
                .map(ps -> ps.getService().getId())
                .collect(Collectors.toSet());

        Set<Long> missing = new HashSet<>(requiredServiceIds);
        missing.removeAll(substituteServiceIds);

        if (!missing.isEmpty()) {
            throw new BadRequestException(
                    "El suplente no tiene asignados todos los servicios necesarios. "
                            + "Faltan " + missing.size() + " servicio(s). "
                            + "Asegurate de que el suplente tenga los mismos servicios que el titular antes de asignar la suplencia.");
        }
    }

    /**
     * Notifica a todos los clientes con turnos en el rango de la suplencia
     * que su profesional fue reemplazado por un suplente.
     */
    private void notifyAffectedClients(ProfessionalProfile original, ProfessionalProfile substitute,
                                        LocalDate startDate, LocalDate endDate) {
        List<Appointment> appointments = appointmentRepository.findByProfessionalAndDateBetween(
                substitute, startDate, endDate);

        Set<Long> notifiedUserIds = new HashSet<>();
        int notified = 0;

        String originalName = original.getFullName() != null ? original.getFullName() : "el profesional";
        String substituteName = substitute.getFullName() != null ? substitute.getFullName() : "el suplente";

        for (Appointment apt : appointments) {
            if (apt.getStatus() == null || !apt.getStatus().isActive()) continue;

            List<AppointmentClient> clients = appointmentClientRepository.findByAppointmentId(apt.getId());
            for (AppointmentClient ac : clients) {
                ClientProfile client = ac.getClient();
                if (client == null || client.getUserAccount() == null) continue;
                Long userId = client.getUserAccount().getId();
                if (notifiedUserIds.contains(userId)) continue;

                try {
                    Map<String, Object> data = new HashMap<>();
                    data.put("originalProfessionalName", originalName);
                    data.put("substituteProfessionalName", substituteName);
                    data.put("startDate", startDate.format(DATE_FMT));
                    data.put("endDate", endDate.format(DATE_FMT));
                    data.put("appointmentDate", apt.getDate().format(DATE_FMT));
                    data.put("startTime", apt.getStartTime() != null ? apt.getStartTime().toString() : "");

                    realTimeNotificationService.createAndSendNotification(
                            client.getUserAccount(), NotificationType.PROFESSIONAL_SUBSTITUTED, data);
                    notifiedUserIds.add(userId);
                    notified++;
                } catch (Exception e) {
                    log.warn("Error notificando cliente {} de suplencia: {}", userId, e.getMessage());
                }
            }
        }

        if (notified > 0) {
            log.info("Suplencia: {} cliente(s) notificado(s) del cambio de profesional", notified);
        }
    }
}
