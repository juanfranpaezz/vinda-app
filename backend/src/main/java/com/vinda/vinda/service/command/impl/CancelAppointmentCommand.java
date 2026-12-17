package com.vinda.vinda.service.command.impl;

import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.FamilyMember;
import com.vinda.vinda.model.enums.AppointmentActor;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.PaymentMethod;
import com.vinda.vinda.repository.AppointmentClientRepository;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.service.ClientProfileService;
import com.vinda.vinda.service.StrikeService;
import com.vinda.vinda.service.command.AppointmentCommand;
import com.vinda.vinda.service.impl.CreditServiceImpl;
import com.vinda.vinda.service.mapper.AppointmentMapper;
import com.vinda.vinda.service.validator.AppointmentValidator;
import lombok.RequiredArgsConstructor;
import com.vinda.vinda.utils.TimezoneUtils;
import lombok.extern.slf4j.Slf4j;

import java.time.LocalDateTime;

@Slf4j
@RequiredArgsConstructor
public class CancelAppointmentCommand implements AppointmentCommand {

    private final Long appointmentId;
    private final String cancellationReason;
    // Refactor 2026-04-27: AppointmentActor reemplaza AppointmentActor.CLIENT/OWNER/PROFESSIONAL
    // como discriminador de quién canceló (CLIENT desapareció del enum UserRole).
    private final AppointmentActor cancelledBy;
    private final AppointmentRepository appointmentRepository;
    private final AppointmentValidator appointmentValidator;
    private final AppointmentMapper appointmentMapper;
    private final AppointmentClientRepository appointmentClientRepository;
    private final StrikeService strikeService;
    private final ClientProfileService clientProfileService;
    private final CreditServiceImpl creditService;

    /** Guardado para getAppointment() después de execute(). */
    private Appointment savedAppointment;

    @Override
    public AppointmentResponseDTO execute() {
        log.debug("Executing cancel command for appointment {}", appointmentId);
        
        Appointment appointment = appointmentRepository.findByIdForUpdate(appointmentId)
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException("Appointment", appointmentId));
        
        AppointmentStatus currentStatus = appointment.getStatus();
        if (currentStatus == AppointmentStatus.CANCELLED || currentStatus == AppointmentStatus.COMPLETED) {
            throw new IllegalStateException("Appointment already in terminal state: " + currentStatus.name());
        }

        // Bloquear cancelación individual si el turno es de clase fija y lo cancela el cliente
        if (cancelledBy == AppointmentActor.CLIENT
                && appointment.getPaymentMethod() == PaymentMethod.FIXED_CLASS_MONTHLY) {
            throw new com.vinda.vinda.exception.BadRequestException(
                    "No podés cancelar una sesión individual de tu clase fija. "
                    + "Si querés des-inscribirte, usá la opción en 'Mis clases'.");
        }

        // Strikes por cancelación tardía (PO MC-3: con membresía solo si policy lo indica)
        Company company = appointment.getCompany();
        ClientProfile strikeTarget = resolveStrikeTarget(appointment);
        LocalDateTime startAt = appointment.getStartAt();
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        LocalDateTime now = TimezoneUtils.nowDateTimeFallback();
        boolean isLateCancellation = false;
        PaymentMethod paymentMethod = appointment.getPaymentMethod() != null ? appointment.getPaymentMethod() : PaymentMethod.STANDARD;
        boolean shouldAddStrike = strikeService != null && company != null && strikeTarget != null && startAt != null
                && (cancelledBy != AppointmentActor.CLIENT
                    ? strikeService.shouldAddStrikeForCancellation(startAt, now, company)
                    : strikeService.shouldAddStrikeForLateCancellationByClient(startAt, now, company, paymentMethod));
        if (shouldAddStrike) {
            isLateCancellation = true;
            String reason = "Cancelación con menos del plazo mínimo de anticipación";
            strikeService.addStrike(strikeTarget, company, reason);
            log.info("Strike added for client {} in company {} (late cancellation of appointment {})",
                    strikeTarget.getId(), company.getId(), appointmentId);
        }

        // Devolución de créditos (solo si canceló en plazo o si cancela owner/profesional)
        if (creditService != null && appointment.getCreditTransactionId() != null) {
            boolean shouldRefund = !isLateCancellation || cancelledBy != AppointmentActor.CLIENT;
            if (shouldRefund) {
                creditService.refundCredits(appointment);
                log.info("Credits refunded for appointment {} (cancelledBy={})", appointmentId, cancelledBy);
            } else {
                log.info("No credit refund: late cancellation by client for appointment {}", appointmentId);
            }
        }

        // Marcar turno como CANCELLED (estado terminal)
        appointment.setStatus(AppointmentStatus.CANCELLED);
        
        // ✅ Liberar el cliente para que el horario quede disponible
        appointment.setClient(null);
        
        // ✅ Limpiar datos de la reserva
        appointment.setCancellationReason(null);
        appointment.setCancelledAt(null);
        appointment.setNotes(null);
        
        // ✅ Resetear capacidad ocupada para turnos grupales
        if (appointment.getCurrentParticipants() != null) {
            appointment.setCurrentParticipants(0);
        }

        // ✅ Limpiar registros de AppointmentClient (tabla de join M:N)
        appointmentClientRepository.deleteByAppointmentId(appointmentId);

        // ✅ Limpiar referencia a familiar reservado
        appointment.setBookedForFamilyMember(null);
        appointment.setClientName(null);
        
        savedAppointment = appointmentRepository.save(appointment);
        
        log.info("Appointment {} cancelled by {}, status set to CANCELLED", appointmentId, cancelledBy);
        return appointmentMapper.toDTO(savedAppointment);
    }

    /**
     * Determina a qué cliente aplicar el strike por cancelación tardía (Fase 8C).
     * - Turno para familiar sin cuenta: strike al tutor (appointment.getClient()).
     * - Turno para familiar con cuenta: strike al ClientProfile del familiar (linkedUser).
     * - Turno para sí mismo: strike al cliente de la reserva.
     */
    private ClientProfile resolveStrikeTarget(Appointment appointment) {
        ClientProfile ownerClient = appointment.getClient();
        FamilyMember bookedFor = appointment.getBookedForFamilyMember();
        if (bookedFor == null) {
            return ownerClient;
        }
        if (bookedFor.hasLinkedAccount()) {
            return clientProfileService.findByUserAccountOptional(bookedFor.getLinkedUser())
                    .orElse(ownerClient);
        }
        return ownerClient;
    }

    @Override
    public Appointment getAppointment() {
        return savedAppointment;
    }
}
