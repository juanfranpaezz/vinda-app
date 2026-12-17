package com.vinda.vinda.service.command;

import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.enums.AppointmentActor;
import com.vinda.vinda.model.enums.AppointmentModality;
import com.vinda.vinda.service.ClientProfileService;
import com.vinda.vinda.service.StrikeService;
import com.vinda.vinda.service.impl.CreditServiceImpl;
import com.vinda.vinda.service.extractor.ParticipantExtractor;
import com.vinda.vinda.repository.AppointmentClientRepository;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.service.command.impl.CancelAppointmentCommand;
import com.vinda.vinda.service.command.impl.ConfirmAppointmentCommand;
import com.vinda.vinda.service.command.impl.RescheduleAppointmentCommand;
import com.vinda.vinda.service.mapper.AppointmentMapper;
import com.vinda.vinda.service.validator.AppointmentValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * Factory para crear comandos de operaciones de turnos.
 * 
 * ⚠️ ATENCIÓN: Este factory está en proceso de simplificación.
 * Los comandos Command Pattern ya NO usan AppointmentParticipantService (deprecado).
 * 
 * Aplica Factory Pattern - centraliza la creación de comandos.
 * Aplica Dependency Injection (SOLID) - inyecta dependencias necesarias.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AppointmentCommandFactory {

    private final AppointmentRepository appointmentRepository;
    private final AppointmentClientRepository appointmentClientRepository;
    private final AppointmentValidator appointmentValidator;
    private final AppointmentMapper appointmentMapper;
    private final ParticipantExtractor participantExtractor;
    private final StrikeService strikeService;
    private final ClientProfileService clientProfileService;
    private final CreditServiceImpl creditService;

    /**
     * Crea un comando para confirmar un turno.
     * 
     * @param appointmentId ID del turno
     * @return Comando de confirmación
     */
    public AppointmentCommand createConfirmCommand(Long appointmentId) {
        return new ConfirmAppointmentCommand(
                appointmentId,
                appointmentRepository,
                appointmentValidator,
                appointmentMapper
                // ❌ ELIMINADO: appointmentParticipantService
        );
    }

    /**
     * Crea un comando para cancelar un turno.
     * 
     * @param appointmentId ID del turno
     * @param cancellationReason Razón de cancelación
     * @param cancelledBy Rol que cancela
     * @return Comando de cancelación
     */
    public AppointmentCommand createCancelCommand(Long appointmentId, String cancellationReason, AppointmentActor cancelledBy) {
        return new CancelAppointmentCommand(
                appointmentId,
                cancellationReason,
                cancelledBy,
                appointmentRepository,
                appointmentValidator,
                appointmentMapper,
                appointmentClientRepository,
                strikeService,
                clientProfileService,
                creditService
        );
    }

    /**
     * Crea un comando para reagendar un turno.
     * 
     * @param appointmentId ID del turno
     * @param newStartAt Nueva fecha/hora de inicio
     * @param newEndAt Nueva fecha/hora de fin
     * @param newModality Nueva modalidad (opcional)
     * @return Comando de reagendado
     */
    public AppointmentCommand createRescheduleCommand(Long appointmentId, LocalDateTime newStartAt,
                                                     LocalDateTime newEndAt, AppointmentModality newModality) {
        return new RescheduleAppointmentCommand(
                appointmentId,
                newStartAt,
                newEndAt,
                newModality,
                null,
                appointmentRepository,
                appointmentValidator,
                appointmentMapper,
                participantExtractor,
                strikeService
        );
    }

    /**
     * Crea un comando para reagendar un turno (con rol especificado).
     *
     * @param appointmentId  ID del turno
     * @param newStartAt     Nueva fecha/hora de inicio
     * @param newEndAt       Nueva fecha/hora de fin
     * @param newModality    Nueva modalidad (opcional)
     * @param requesterRole  Rol que solicita el reagendado (para contar cambios del cliente)
     * @return Comando de reagendado
     */
    public AppointmentCommand createRescheduleCommand(Long appointmentId, LocalDateTime newStartAt,
                                                     LocalDateTime newEndAt, AppointmentModality newModality,
                                                     AppointmentActor requesterRole) {
        return new RescheduleAppointmentCommand(
                appointmentId,
                newStartAt,
                newEndAt,
                newModality,
                requesterRole,
                appointmentRepository,
                appointmentValidator,
                appointmentMapper,
                participantExtractor,
                strikeService
        );
    }
}
