package com.vinda.vinda.service.validator;

import com.vinda.vinda.exception.AppointmentOverlapException;
import com.vinda.vinda.exception.BlockedSlotException;
import com.vinda.vinda.exception.InvalidScheduleException;
import com.vinda.vinda.exception.MinimumNoticeViolationException;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.AppointmentActor;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.service.AvailabilityService;
import com.vinda.vinda.service.StrikeService;
import com.vinda.vinda.service.validator.ScheduleValidator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Validator for appointment business rules.
 * Implements Strategy pattern for validation logic separation.
 * 
 * V1.0: Agregado soporte para strikes y capacidad.
 * ✅ V12+: Usa appointment.professional_id directo (no appointment_participants)
 */
@Component
@RequiredArgsConstructor
public class AppointmentValidator {

    private final AppointmentRepository appointmentRepository;
    private final AvailabilityService availabilityService;
    private final ScheduleValidator scheduleValidator;
    private final StrikeService strikeService;
    
    // ❌ ELIMINADO: appointmentParticipantService (deprecado V12+)

    public void validateAppointmentCreation(ProfessionalProfile professional,
                                           LocalDateTime startAt,
                                           LocalDateTime endAt,
                                           Long excludeAppointmentId) {
        validateTimeSlotInSchedule(professional, startAt, endAt);
        validateNoOverlap(professional, startAt, endAt, excludeAppointmentId);
    }

    public void validateTimeSlotInSchedule(ProfessionalProfile professional,
                                          LocalDateTime startAt,
                                          LocalDateTime endAt) {
        // Delegate to ScheduleValidator
        scheduleValidator.validateTimeSlotAvailability(professional, startAt, endAt);
    }

    public void validateBlockedSlot(ProfessionalProfile professional,
                                   LocalDateTime startAt,
                                   LocalDateTime endAt) {
        // Delegate to ScheduleValidator
        scheduleValidator.validateSlotNotBlocked(professional, startAt, endAt);
    }

    public void validateMinimumNotice(Appointment appointment,
                                     AppointmentActor actor,
                                     Integer minHours) {
        // Refactor 2026-04-27: AppointmentActor reemplaza UserRole para discriminar
        // quién está reagendando. Professionals + owners no están sujetos al min-notice.
        if (actor == AppointmentActor.PROFESSIONAL || actor == AppointmentActor.OWNER
                || minHours == null || minHours <= 0) {
            return;
        }

        LocalDateTime now = com.vinda.vinda.utils.TimezoneUtils.nowDateTimeFallback();
        LocalDateTime appointmentStart = appointment.getStartAt();

        if (appointmentStart.isBefore(now)) {
            throw new MinimumNoticeViolationException(
                "Cannot modify past appointments"
            );
        }

        long hoursUntilAppointment = ChronoUnit.HOURS.between(now, appointmentStart);

        if (hoursUntilAppointment < minHours) {
            throw new MinimumNoticeViolationException(
                String.format(
                    "Cannot modify this appointment because there are less than %d hours remaining according to the professional's policy. Hours remaining: %.1f",
                    minHours,
                    (double) hoursUntilAppointment
                ),
                minHours,
                (double) hoursUntilAppointment
            );
        }
    }

    public void validateNoOverlap(ProfessionalProfile professional,
                                 LocalDateTime startAt,
                                 LocalDateTime endAt,
                                 Long excludeAppointmentId) {
        // PREV-05 FIX: Usar PESSIMISTIC_WRITE lock para serializar el check-then-create.
        // Dos requests simultáneos para el mismo slot quedan en cola: el segundo espera
        // a que el primero complete su transacción antes de ejecutar el SELECT.
        // ±1 día cubre el caso de turno en límite de medianoche (raro pero posible).
        List<Appointment> appointments = appointmentRepository.findByProfessionalAndDateBetweenForUpdate(
                professional,
                startAt.toLocalDate().minusDays(1),
                endAt.toLocalDate().plusDays(1)
        );
        
        // Excluir appointments eliminados lógicamente (isActive=false)
        appointments = appointments.stream()
            .filter(apt -> Boolean.TRUE.equals(apt.getIsActive()))
            .toList();
        
        // Verificar solapamiento con turnos existentes
        boolean hasOverlap = appointments.stream()
                .filter(apt -> {
                    // Excluir el turno actual si se está editando
                    if (excludeAppointmentId != null && apt.getId().equals(excludeAppointmentId)) {
                        return false;
                    }
                    // Excluir turnos cancelados
                    if (apt.getStatus() == AppointmentStatus.CANCELLED) {
                        return false;
                    }
                    // Verificar solapamiento: startAt < newEnd AND endAt > newStart
                    return apt.getStartAt().isBefore(endAt) && apt.getEndAt().isAfter(startAt);
                })
                .findAny()
                .isPresent();

        if (hasOverlap) {
            throw new AppointmentOverlapException(
                "The appointment overlaps with another existing appointment for this professional"
            );
        }
    }

    public void validateAppointmentStatusTransition(Appointment appointment,
                                                   com.vinda.vinda.model.enums.AppointmentStatus newStatus) {
        com.vinda.vinda.model.enums.AppointmentStatus currentStatus = appointment.getStatus();

        if (currentStatus == com.vinda.vinda.model.enums.AppointmentStatus.CANCELLED) {
            throw new com.vinda.vinda.exception.InvalidStatusTransitionException(
                    "Appointment", currentStatus.name(), newStatus.name(),
                    "Cannot modify a cancelled appointment");
        }

        if (currentStatus == com.vinda.vinda.model.enums.AppointmentStatus.COMPLETED) {
            throw new com.vinda.vinda.exception.InvalidStatusTransitionException(
                    "Appointment", currentStatus.name(), newStatus.name(),
                    "Cannot modify a completed appointment");
        }

        if (newStatus == com.vinda.vinda.model.enums.AppointmentStatus.CONFIRMED &&
            currentStatus != com.vinda.vinda.model.enums.AppointmentStatus.PENDING &&
            currentStatus != com.vinda.vinda.model.enums.AppointmentStatus.PENDING_APPROVAL) {
            throw new com.vinda.vinda.exception.InvalidStatusTransitionException(
                    "Appointment", currentStatus.name(), newStatus.name(),
                    String.format("Can only confirm appointments with PENDING or PENDING_APPROVAL status. Current status: %s", currentStatus));
        }
    }

    /**
     * Validación de overlap con buffer entre turnos (para slots dinámicos).
     * Cada appointment existente se extiende por bufferMinutes al verificar solapamiento.
     */
    public void validateNoOverlapWithBuffer(ProfessionalProfile professional,
                                            LocalDateTime startAt,
                                            LocalDateTime endAt,
                                            Long excludeAppointmentId,
                                            int bufferMinutes) {
        // PREV-05 FIX: same pessimistic lock applied to buffer variant.
        List<Appointment> appointments = appointmentRepository.findByProfessionalAndDateBetweenForUpdate(
                professional,
                startAt.toLocalDate().minusDays(1),
                endAt.toLocalDate().plusDays(1)
        );

        appointments = appointments.stream()
            .filter(apt -> Boolean.TRUE.equals(apt.getIsActive()))
            .toList();

        boolean hasOverlap = appointments.stream()
                .filter(apt -> {
                    if (excludeAppointmentId != null && apt.getId().equals(excludeAppointmentId)) {
                        return false;
                    }
                    if (apt.getStatus() == AppointmentStatus.CANCELLED) {
                        return false;
                    }
                    // Extend existing appointment's end by buffer
                    LocalDateTime existingEnd = apt.getEndAt().plusMinutes(bufferMinutes);
                    // Also check buffer before the new appointment: existing start - buffer
                    LocalDateTime existingStart = apt.getStartAt();
                    // The new appointment [startAt, endAt+buffer] must not overlap [existingStart, existingEnd]
                    LocalDateTime newEndWithBuffer = endAt.plusMinutes(bufferMinutes);
                    return existingStart.isBefore(newEndWithBuffer) && existingEnd.isAfter(startAt);
                })
                .findAny()
                .isPresent();

        if (hasOverlap) {
            throw new com.vinda.vinda.exception.AppointmentOverlapException(
                "El turno se superpone con otro turno existente (incluyendo tiempo de descanso)"
            );
        }
    }

    // ================== NUEVOS VALIDADORES V1.0 ==================

    /**
     * Valida que el cliente no haya alcanzado el límite de strikes.
     * Si alcanzó el límite, sugiere PENDING_APPROVAL.
     * 
     * @param client Cliente
     * @param company Empresa
     * @throws IllegalStateException si el cliente tiene strikes y no puede reservar
     */
    public void validateClientStrikes(ClientProfile client, Company company) {
        boolean hasReachedLimit = strikeService.hasReachedStrikeLimit(client, company);
        
        if (hasReachedLimit) {
            throw new IllegalStateException(
                    "Client has reached the strike limit. Appointments require approval.");
        }
    }

    /**
     * Valida que un appointment tenga capacidad disponible.
     * 
     * @param appointment Appointment
     * @throws IllegalStateException si no hay capacidad
     */
    public void validateAppointmentCapacity(Appointment appointment) {
        if (appointment.getCurrentParticipants() >= appointment.getMaxCapacity()) {
            throw new IllegalStateException(
                    String.format("Appointment is at full capacity (%d/%d)", 
                            appointment.getCurrentParticipants(), 
                            appointment.getMaxCapacity()));
        }
    }

    /**
     * Valida que un appointment tenga servicio asignado (V1.0).
     * 
     * @param appointment Appointment
     * @throws IllegalArgumentException si no tiene servicio
     */
    public void validateServiceAssigned(Appointment appointment) {
        if (appointment.getService() == null) {
            throw new IllegalArgumentException("Appointment must have a service assigned");
        }
    }
}

