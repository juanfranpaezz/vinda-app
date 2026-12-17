package com.vinda.vinda.service.command.impl;

import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.StrikePolicy;
import com.vinda.vinda.model.enums.AppointmentActor;
import com.vinda.vinda.model.enums.AppointmentModality;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.service.StrikeService;
import com.vinda.vinda.service.command.AppointmentCommand;
import com.vinda.vinda.service.extractor.ParticipantExtractor;
import com.vinda.vinda.service.mapper.AppointmentMapper;
import com.vinda.vinda.service.validator.AppointmentValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * Comando para reagendar un turno.
 *
 * Aplica Command Pattern - encapsula la operación de reagendamiento.
 * Sprint 3 #21: incrementa changesCount y aplica strike si el cliente supera el límite.
 */
@Slf4j
@RequiredArgsConstructor
public class RescheduleAppointmentCommand implements AppointmentCommand {

    private final Long appointmentId;
    private final LocalDateTime newStartAt;
    private final LocalDateTime newEndAt;
    private final AppointmentModality newModality;
    // Refactor 2026-04-27: AppointmentActor reemplaza AppointmentActor.CLIENT/OWNER/PROFESSIONAL.
    private final AppointmentActor rescheduledBy;
    private final AppointmentRepository appointmentRepository;
    private final AppointmentValidator appointmentValidator;
    private final AppointmentMapper appointmentMapper;
    private final ParticipantExtractor participantExtractor;
    private final StrikeService strikeService;

    private Appointment appointment;

    @Override
    @Transactional
    public AppointmentResponseDTO execute() throws Exception {
        log.debug("Executing RescheduleAppointmentCommand for appointment id: {}", appointmentId);
        
        Appointment appointment = appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException("Appointment", appointmentId));
        
        // Obtener profesional usando ParticipantExtractor (Strategy Pattern)
        ProfessionalProfile professional = participantExtractor.extractProfessional(appointment);
        
        // #17 Alquiler de espacios: turnos sin profesional asignado pueden reagendarse (solo se actualiza fecha/hora)
        if (professional != null) {
            // Validate minimum notice for clients
            if (rescheduledBy == AppointmentActor.CLIENT) {
                Integer minHours = professional.getMinHoursBeforeChangeOrCancel();
                appointmentValidator.validateMinimumNotice(appointment, rescheduledBy, minHours);
            }
            // Validate new time slot against professional schedule
            appointmentValidator.validateAppointmentCreation(professional, newStartAt, newEndAt, appointmentId);
            appointmentValidator.validateBlockedSlot(professional, newStartAt, newEndAt);
        }
        
        // Store old times for notification
        LocalDateTime oldStartAt = appointment.getStartAt();
        LocalDateTime oldEndAt = appointment.getEndAt();
        
        // Update appointment
        appointment.setDate(newStartAt.toLocalDate());
        appointment.setStartTime(newStartAt.toLocalTime());
        appointment.setEndTime(newEndAt.toLocalTime());
        if (newModality != null) {
            appointment.setModality(newModality);
        }

        // #21: Verificar y aplicar límite de cambios (solo para clientes)
        if (rescheduledBy == AppointmentActor.CLIENT) {
            int currentCount = appointment.getChangesCount() != null ? appointment.getChangesCount() : 0;

            if (strikeService != null && appointment.getCompany() != null) {
                StrikePolicy policy = strikeService.getOrCreatePolicy(appointment.getCompany());
                Integer maxChanges = policy.getMaxChangesBeforeStrike();
                if (maxChanges != null && currentCount >= maxChanges) {
                    log.info("Client blocked from rescheduling appointment {} (changes {}/{})",
                            appointmentId, currentCount, maxChanges);
                    throw new IllegalStateException(
                            "Alcanzaste el límite de " + maxChanges + " cambios para este turno. "
                            + "Ya no podés modificarlo. Si no podés asistir, cancelá con tiempo.");
                }
            }

            appointment.setChangesCount(currentCount + 1);
            log.debug("Appointment {} changes_count incremented to {}", appointmentId, currentCount + 1);
        }

        appointment = appointmentRepository.save(appointment);
        this.appointment = appointment;
        log.info("Appointment rescheduled with id: {}", appointment.getId());
        
        return appointmentMapper.toDTO(appointment);
    }

    @Override
    public Appointment getAppointment() {
        return appointment;
    }
}

