package com.vinda.vinda.service.command.impl;

import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.entity.Appointment;
// ❌ ELIMINADO: AppointmentParticipant (deprecado)
// ❌ ELIMINADO: AppointmentParticipantService (deprecado)
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.service.command.AppointmentCommand;
import com.vinda.vinda.service.mapper.AppointmentMapper;
import com.vinda.vinda.service.validator.AppointmentValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Comando para confirmar un turno.
 * ⚠️ Actualizado para NO usar AppointmentParticipant (deprecado)
 */
@Slf4j
@RequiredArgsConstructor
public class ConfirmAppointmentCommand implements AppointmentCommand {

    private final Long appointmentId;
    private final AppointmentRepository appointmentRepository;
    private final AppointmentValidator appointmentValidator;
    private final AppointmentMapper appointmentMapper;
    // ❌ ELIMINADO: appointmentParticipantService

    @Override
    public AppointmentResponseDTO execute() {
        log.debug("Executing confirm command for appointment {}", appointmentId);
        
        Appointment appointment = appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException("Appointment", appointmentId));
        
        // ✅ V12+: Validar transición de estado usando appointment completo
        appointmentValidator.validateAppointmentStatusTransition(appointment, 
                com.vinda.vinda.model.enums.AppointmentStatus.CONFIRMED);
        
        appointment.setStatus(com.vinda.vinda.model.enums.AppointmentStatus.CONFIRMED);
        Appointment saved = appointmentRepository.save(appointment);
        
        log.info("Appointment {} confirmed", appointmentId);
        return appointmentMapper.toDTO(saved);
    }
}

