package com.vinda.vinda.service.mapper;

import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.AppointmentClient;
import com.vinda.vinda.model.entity.StrikePolicy;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.repository.AppointmentClientRepository;
import com.vinda.vinda.repository.StrikePolicyRepository;
import com.vinda.vinda.utils.WhatsAppUrlBuilder;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Mapper for Appointment entity to DTO.
 * Implements Mapper pattern to centralize conversion logic.
 * 
 * ✅ V1.0: Usa appointment_clients en lugar de campos deprecated.
 * ✅ Fase 4A: Incluye minHoursBeforeCancel para aviso pre-cancelación en frontend.
 */
@Component
@RequiredArgsConstructor
public class AppointmentMapper {

    private final AppointmentClientRepository appointmentClientRepository;
    private final StrikePolicyRepository strikePolicyRepository;

    public AppointmentResponseDTO toDTO(Appointment appointment) {
        if (appointment == null) {
            return null;
        }

        // R-PERF-01: fetch StrikePolicy once per toDTO() call and reuse below for both
        // minHoursBeforeCancel and maxChangesBeforeStrike fields — previously fired 2 SELECT
        // queries per appointment (N+1-A: 60 extra queries for 30-appointment list).
        Optional<StrikePolicy> strikePolicy = appointment.getCompany() != null
                ? strikePolicyRepository.findByCompany(appointment.getCompany())
                : Optional.empty();

        // Profesional
        Long professionalId = appointment.getProfessional() != null
            ? appointment.getProfessional().getId()
            : null;
        String professionalName = appointment.getProfessional() != null
            ? appointment.getProfessional().getFullName()
            : null;
        
        // V1.0 + POST-05: Obtener clientes desde appointment_clients (incluye walk-ins)
        List<AppointmentClient> appointmentClients = appointmentClientRepository
                .findByAppointment(appointment);
        
        List<Long> clientIds = new ArrayList<>();
        List<String> clientNames = new ArrayList<>();
        List<String> clientEmails = new ArrayList<>();
        List<Long> walkInClientIds = new ArrayList<>();
        List<String> walkInClientNames = new ArrayList<>();
        List<Boolean> participantIsWalkIn = new ArrayList<>();
        boolean hasWalkIn = false;

        for (AppointmentClient ac : appointmentClients) {
            if (ac.isWalkIn()) {
                hasWalkIn = true;
                walkInClientIds.add(ac.getWalkInClientId());
                walkInClientNames.add(ac.getParticipantName());
                clientIds.add(null);
                participantIsWalkIn.add(true);
            } else if (ac.getClient() != null) {
                clientIds.add(ac.getClient().getId());
                walkInClientIds.add(null);
                walkInClientNames.add(null);
                participantIsWalkIn.add(false);
            } else {
                clientIds.add(null);
                walkInClientIds.add(null);
                walkInClientNames.add(null);
                participantIsWalkIn.add(false);
            }
            clientNames.add(ac.getParticipantName());
            clientEmails.add(ac.getParticipantEmail());
        }

        Long firstClientId = clientIds.stream().filter(id -> id != null).findFirst().orElse(null);
        String firstClientName = clientNames.isEmpty() ? null : clientNames.get(0);

        // ── Si el turno es para un familiar, mostrar el nombre del familiar como clientName ──
        // El tutor (bookedByUser) hizo la reserva, pero el asistente real es el familiar.
        if (appointment.getBookedForFamilyMember() != null) {
            String familyMemberName = appointment.getBookedForFamilyMember().getFullName();
            firstClientName = familyMemberName;
            // Reemplazar también la lista para que EventModal y BulkEdit sean consistentes
            clientNames = new ArrayList<>(clientNames);
            if (!clientNames.isEmpty()) {
                clientNames.set(0, familyMemberName);
            } else {
                clientNames.add(familyMemberName);
            }
        }
        
        // V1.0: Servicio
        Long serviceId = appointment.getService() != null 
                ? appointment.getService().getId() 
                : null;
        String serviceName = appointment.getService() != null 
                ? appointment.getService().getName() 
                : null;
        Integer serviceDuration = appointment.getService() != null 
                ? appointment.getService().getDurationMinutes() 
                : null;
        
        // Contexto (empresa/sucursal/sala)
        Long companyId = appointment.getCompany() != null 
            ? appointment.getCompany().getId() 
            : null;
        String companyName = appointment.getCompany() != null 
            ? appointment.getCompany().getName() 
            : null;
        
        Long branchId = appointment.getBranch() != null
            ? appointment.getBranch().getId()
            : null;
        String branchName = appointment.getBranch() != null
            ? appointment.getBranch().getName()
            : null;
        // Multi-TZ V1.0 (Laura international clients): emit Branch.timezone alongside
        // wall-clock startAt/endAt so the frontend can render dual ("15:00 BA = 13:00 NY").
        // Backend NEVER converts; conversion happens at render-time using Intl.DateTimeFormat.
        String branchTimezone = appointment.getBranch() != null
            ? appointment.getBranch().getTimezone()
            : null;
        
        Long roomId = appointment.getRoom() != null 
            ? appointment.getRoom().getId() 
            : null;
        String roomName = appointment.getRoom() != null 
            ? appointment.getRoom().getName() 
            : null;

        // V1.0: Capacidad
        Integer maxCapacity = appointment.getMaxCapacity();
        Integer currentParticipants = appointment.getCurrentParticipants();
        
        // Determinar el status REAL considerando capacidad grupal.
        // SOLO aplica a turnos en estados "activos" (AVAILABLE, CONFIRMED).
        // NO sobreescribir estados terminales (NO_SHOW, COMPLETED, CANCELLED, EMERGENCY_PENDING, PENDING_APPROVAL).
        AppointmentStatus effectiveStatus = appointment.getStatus();
        
        boolean isTerminalStatus = effectiveStatus == AppointmentStatus.NO_SHOW
                || effectiveStatus == AppointmentStatus.COMPLETED
                || effectiveStatus == AppointmentStatus.CANCELLED
                || effectiveStatus == AppointmentStatus.EMERGENCY_PENDING
                || effectiveStatus == AppointmentStatus.PENDING_APPROVAL
                || effectiveStatus == AppointmentStatus.PENDING_PROFESSIONAL_APPROVAL;
        
        if (!isTerminalStatus) {
            if (currentParticipants == null || currentParticipants == 0) {
                effectiveStatus = AppointmentStatus.AVAILABLE;
            } else if (currentParticipants > 0) {
                effectiveStatus = AppointmentStatus.CONFIRMED;
            }
        }

        // ✅ V19: Lista de profesionales asignados (aunque actualmente es solo 1)
        List<String> assignedProfessionalNames = new ArrayList<>();
        if (professionalName != null) {
            assignedProfessionalNames.add(professionalName);
        }

        return AppointmentResponseDTO.builder()
                .id(appointment.getId())
                .professionalId(professionalId)
                .professionalName(professionalName)
                .assignedProfessionalNames(assignedProfessionalNames)
                // V1.0: Clientes múltiples
                .clientIds(clientIds)
                .clientNames(clientNames)
                .clientEmails(clientEmails)
                // Compatibilidad (deprecated)
                .clientId(firstClientId)
                .clientName(firstClientName)
                // V1.0: Servicio
                .serviceId(serviceId)
                .serviceName(serviceName)
                .serviceDuration(serviceDuration)
                // V1.0: Capacidad
                .maxCapacity(maxCapacity)
                .currentParticipants(currentParticipants)
                .availableSpaces(appointment.getAvailableSpaces()) // ✅ FIX ERROR #18: Espacios disponibles
                // Tiempo
                .date(appointment.getDate())
                .startTime(appointment.getStartTime())
                .endTime(appointment.getEndTime())
                .startAt(appointment.getStartAt())
                .endAt(appointment.getEndAt())
                // Estado (con validación de consistencia)
                .status(effectiveStatus) // ✅ FIX: Usar el status efectivo, no el de BD directamente
                .modality(appointment.getModality())
                .streamingUrl(appointment.getStreamingUrl())
                .cancellationReason(appointment.getCancellationReason())
                .cancelledAt(appointment.getCancelledAt())
                .cancelledWithinPolicy(appointment.getCancelledWithinPolicy())
                .notes(appointment.getNotes())
                .createdByRole(appointment.getCreatedByRole())
                // Batch
                .batchId(appointment.getBatch() != null ? appointment.getBatch().getId() : null)
                .batchName(appointment.getBatch() != null ? appointment.getBatch().getName() : null)
                // Contexto
                .companyId(companyId)
                .companyName(companyName)
                .branchId(branchId)
                .branchName(branchName)
                .branchTimezone(branchTimezone)
                .roomId(roomId)
                .roomName(roomName)
                // Timestamps
                .createdAt(appointment.getCreatedAt())
                .updatedAt(appointment.getUpdatedAt())
                // ✅ V18: Turno huérfano
                .needsReassignment(appointment.getNeedsReassignment())
                // ✅ Emergencia (V1.1)
                .isEmergency(appointment.getIsEmergency())
                .emergencySurchargeApplied(appointment.getEmergencySurchargeApplied())
                // ✅ Familiar (#8 Hijos/Familiares)
                .bookedByUserId(appointment.getBookedByUser() != null
                        ? appointment.getBookedByUser().getId() : null)
                .bookedByUserName(appointment.getBookedByUser() != null
                        ? appointment.getBookedByUser().getFullName() : null)
                .bookedForFamilyMemberId(appointment.getBookedForFamilyMember() != null
                        ? appointment.getBookedForFamilyMember().getId() : null)
                .bookedForFamilyMemberName(appointment.getBookedForFamilyMember() != null
                        ? appointment.getBookedForFamilyMember().getFullName() : null)
                // R-PERF-01: reuse strikePolicy local variable (fetched once at top of toDTO)
                .minHoursBeforeCancel(strikePolicy.map(StrikePolicy::getMinHoursBeforeCancel).orElse(null))
                .changesCount(appointment.getChangesCount() != null ? appointment.getChangesCount() : 0)
                .maxChangesBeforeStrike(strikePolicy.map(StrikePolicy::getMaxChangesBeforeStrike).orElse(null))
                .noShowJustified(appointment.getNoShowJustified())
                .noShowNote(appointment.getNoShowNote())
                // POST-05: Walk-in
                .walkInClientIds(walkInClientIds)
                .walkInClientNames(walkInClientNames)
                .participantIsWalkIn(participantIsWalkIn)
                .isWalkInBooking(hasWalkIn)
                // PAGO-01: Registro de pago manual
                .isPaid(appointment.getIsPaid())
                .manualPaymentMethod(appointment.getManualPaymentMethod())
                .paidAmount(appointment.getPaidAmount())
                .paidAt(appointment.getPaidAt())
                // Billing integrity: precio capturado al momento de la reserva
                .priceAtBooking(appointment.getPriceAtBooking())
                // LF-1 Snapshot: monto de seña capturado al momento de la reserva (2026-04-28)
                .depositAmountAtBooking(appointment.getDepositAmountAtBooking())
                .fixedClassEnrollmentId(appointment.getFixedClassEnrollmentId())
                .creditTransactionId(appointment.getCreditTransactionId())
                // Push Step 1: confirmación de asistencia
                .clientAttendanceConfirmed(appointment.getClientAttendanceConfirmed())
                .clientAttendanceConfirmedAt(appointment.getClientAttendanceConfirmedAt())
                // WhatsApp: client phone for direct reminder link (privileged viewers only)
                .clientPhone(resolveClientPhone(appointment))
                // ---- Confirmación manual / Flujo Laura (V1.0 2026-05-21) ----
                // FIX-B (2026-05-22 Agent C — decisión PO Sub-D 2026-05-22):
                // coordinatorWhatsapp SÍ se expone al CLIENT post-reserva con turno PENDING manual
                // (BookingSuccessTentative). UX: el cliente necesita saber cómo lo contactarán.
                // El comment previo "Security R1 — filtrar por rol antes de exponer" quedó
                // OBSOLETO por la decisión UX. Ver AppointmentResponseDTO.coordinatorWhatsapp
                // para el detalle completo de qué endpoints exponen el campo y cuáles no.
                .manualPendingConfirm(appointment.isManualPendingConfirm())
                .coordinatorName(appointment.getCompany() != null
                        ? appointment.getCompany().getCoordinatorName() : null)
                .coordinatorWhatsapp(appointment.getCompany() != null
                        ? appointment.getCompany().getCoordinatorWhatsapp() : null)
                .postBookingMessage(appointment.getCompany() != null
                        ? appointment.getCompany().getPostBookingMessage() : null)
                // Manual payment fields (D1 prefix convention)
                .manualDepositAmount(appointment.getManualDepositAmount())
                .manualDepositPaidAt(appointment.getManualDepositPaidAt())
                .manualRemainingAmount(appointment.getManualRemainingAmount())
                .manualRemainingPaidAt(appointment.getManualRemainingPaidAt())
                .manualPaymentMethodDeposit(appointment.getManualPaymentMethodDeposit())
                .manualPaymentMethodRemaining(appointment.getManualPaymentMethodRemaining())
                // EJE E15 (2026-05-22): URL click-to-WA pre-rellena para que el coordinador
                // contacte al cliente desde el panel pending-manual. Solo owner/supervisor.
                // clientPhone resuelto arriba — reutilizar para no doble-lookup.
                .prefilledWhatsAppUrl(buildPrefilledWaUrl(appointment))
                .build();
    }

    /**
     * Resolves the primary client phone from the appointment.
     * Priority: ClientProfile.phone > FamilyMember.phone
     * Returns null when unavailable.
     */
    private String resolveClientPhone(Appointment appointment) {
        if (appointment.getClient() != null
                && appointment.getClient().getPhone() != null
                && !appointment.getClient().getPhone().isBlank()) {
            return appointment.getClient().getPhone();
        }
        if (appointment.getBookedForFamilyMember() != null
                && appointment.getBookedForFamilyMember().getPhone() != null
                && !appointment.getBookedForFamilyMember().getPhone().isBlank()) {
            return appointment.getBookedForFamilyMember().getPhone();
        }
        // N-39: WalkInClient fallback via AppointmentClient participants
        if (appointment.getAppointmentClients() != null) {
            for (com.vinda.vinda.model.entity.AppointmentClient ac : appointment.getAppointmentClients()) {
                String phone = ac.getParticipantPhone();
                if (phone != null && !phone.isBlank()) {
                    return phone;
                }
            }
        }
        return null;
    }

    /**
     * Construye la URL click-to-WhatsApp pre-rellena para el coordinador → cliente.
     *
     * EJE E15 (2026-05-22): solo se construye si el cliente tiene teléfono registrado.
     * El phone se obtiene via resolveClientPhone() (misma prioridad: ClientProfile > FamilyMember > WalkIn).
     * El mensaje incluye nombre, empresa, fecha, hora, profesional y servicio del turno.
     *
     * Null si no hay número de teléfono disponible.
     * Security: este campo solo llega al owner/supervisor — nunca al cliente.
     */
    private String buildPrefilledWaUrl(Appointment appointment) {
        String clientPhone = resolveClientPhone(appointment);
        if (clientPhone == null || clientPhone.isBlank()) {
            return null;
        }
        String message = WhatsAppUrlBuilder.buildPrefilledMessage(appointment);
        return WhatsAppUrlBuilder.buildClickToWaUrl(clientPhone, message);
    }
}
