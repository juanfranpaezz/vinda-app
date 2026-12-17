package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.ai.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Service layer for the AI receptionist.
 * Wraps existing VINDA services to expose data to Claude tool_use.
 * All methods are multi-tenant safe (companyId filter enforced).
 */
public interface AIChatService {

    /**
     * Returns company info + services + branches for the AI to introduce the business.
     *
     * @param companyId company identifier
     * @return aggregated company info or null if not found / inactive
     */
    AICompanyInfoDTO getCompanyInfo(Long companyId);

    /**
     * Returns active services offered by the company.
     *
     * @param companyId company identifier
     * @return list of active services
     */
    List<AIServiceDTO> getServices(Long companyId);

    /**
     * Returns available appointment slots for a given company, optional service and date range.
     * If serviceId is null, returns slots for all services.
     * If startDate is null, defaults to today; endDate defaults to today + 7 days.
     *
     * @param companyId company identifier
     * @param serviceId optional service filter
     * @param startDate start of date range (inclusive)
     * @param endDate   end of date range (inclusive)
     * @return list of available slots
     */
    List<AIAvailableSlotDTO> getAvailableSlots(Long companyId, Long serviceId,
                                                LocalDate startDate, LocalDate endDate);

    /**
     * Creates a real appointment by booking an existing AVAILABLE slot.
     * If senderPhone is provided AND matches a user with phoneVerified=true,
     * the booking is linked to the user's ClientProfile (appears in "Mis Turnos").
     * Otherwise creates a WalkInClient as before.
     *
     * @param companyId    company identifier
     * @param request      booking request with appointmentId + client data
     * @param senderPhone  normalized WA sender phone (E.164 digits only), or null for non-WA bookings
     * @return confirmation with appointment details
     */
    AIAppointmentConfirmationDTO createAppointment(Long companyId, AICreateAppointmentRequestDTO request,
                                                    String senderPhone);

    /**
     * Returns basic stats for the company for the given period.
     * Used by the AI for owner analytics queries via natural language.
     *
     * @param companyId company identifier
     * @param period    "week", "month" or "year" (defaults to "month")
     * @return stats summary
     */
    AIStatsDTO getStats(Long companyId, String period);

    /**
     * Looks up upcoming booked appointments for a client by name and/or phone.
     * Used by the AI receptionist for the cancellation flow (client says "cancel my appointment").
     * Multi-tenant safe: always filters by companyId.
     *
     * SEC-PII-LEAK (PENTEST-4, 2026-05-06): when senderPhone is non-null (WA session),
     * only appointments whose client phone matches senderPhone are returned.
     * A name-only search without phone verification would expose PII of other clients.
     *
     * @param companyId   company identifier
     * @param clientName  client name (partial match, case-insensitive — secondary filter)
     * @param clientPhone client phone as provided by Claude tool input (may be overridden by senderPhone)
     * @param senderPhone authenticated WA sender phone (E.164 digits-only); when non-null, enforces
     *                    ownership check — only appointments with matching client phone are returned.
     *                    Null for web-chat paths where no WA session is available.
     * @return list of upcoming booked appointments belonging to the authenticated sender
     */
    List<AIClientAppointmentDTO> getClientAppointments(Long companyId, String clientName,
                                                        String clientPhone, String senderPhone);

    /**
     * Cancels an appointment by ID through the AI receptionist (WhatsApp bot).
     * Only cancels if the appointment belongs to the given company and is in a cancellable state.
     * Multi-tenant safe: always validates companyId ownership.
     *
     * D-SEC-4 FIX: senderPhone es el teléfono autenticado del solicitante (extraído de la sesión WA,
     * no del input de Claude). Si el appointment tiene cliente asignado, se verifica que su teléfono
     * coincida con senderPhone antes de cancelar. null = llamada sin contexto WA (ej: admin/test),
     * en cuyo caso se omite la verificación de ownership del consumidor.
     *
     * @param companyId     company identifier
     * @param appointmentId appointment to cancel
     * @param senderPhone   teléfono autenticado del solicitante (puede ser null si no es sesión WA)
     * @return confirmation with cancellation details
     */
    AIAppointmentConfirmationDTO cancelAppointment(Long companyId, Long appointmentId, String senderPhone);
}
