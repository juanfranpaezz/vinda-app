package com.vinda.vinda.service;

import com.vinda.vinda.dto.*;
import com.vinda.vinda.model.dto.schedule.CompleteProfessionalScheduleDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;

import java.time.LocalDate;
import java.util.List;

/**
 * Servicio para gestionar horarios de profesionales desde la perspectiva del owner/supervisor.
 */
public interface ScheduleManagementService {

    /**
     * Verifica si el owner/supervisor puede gestionar los horarios de un profesional directamente
     * sin necesidad de aprobación.
     *
     * @param professional Profesional cuyos horarios se quieren gestionar
     * @param company Empresa del owner
     * @return true si tiene permisos completos, false si requiere aprobación
     */
    boolean canManageScheduleDirectly(ProfessionalProfile professional, Company company);

    /**
     * Actualiza los horarios de un profesional.
     * - Si allowsFullManagement = true: Actualiza directo
     * - Si allowsFullManagement = false: Crea ScheduleChangeRequest
     *
     * @param professional Profesional cuyos horarios se actualizan
     * @param company Empresa que solicita el cambio
     * @param requester Usuario que solicita el cambio (owner/supervisor)
     * @param newSchedule Nuevos bloques de horario
     * @return DTO con resultado de la operación (directo o solicitud creada)
     */
    ScheduleUpdateResultDTO updateProfessionalSchedule(
        ProfessionalProfile professional,
        Company company,
        UserAccount requester,
        List<ScheduleBlockDTO> newSchedule
    );

    /**
     * Obtiene resumen de horarios de un profesional en una empresa.
     * Incluye horarios disponibles y turnos reservados.
     *
     * @param professional Profesional
     * @param company Empresa
     * @param startDate Fecha de inicio del rango
     * @param endDate Fecha de fin del rango
     * @return Resumen de horarios
     */
    ScheduleOverviewDTO getProfessionalScheduleOverview(
        ProfessionalProfile professional,
        Company company,
        LocalDate startDate,
        LocalDate endDate
    );

    /**
     * Obtiene horarios completos de un profesional en una empresa específica.
     * Incluye:
     * - Horarios propios (ProfessionalSchedule) de la empresa
     * - Horarios de salas asignadas (via RoomScheduleTemplate)
     * - Appointments del profesional en el rango especificado
     * 
     * @param professional Profesional
     * @param company Empresa (filtra solo horarios de esta empresa)
     * @param startDate Fecha de inicio del rango
     * @param endDate Fecha de fin del rango
     * @return DTO completo con todos los horarios
     */
    CompleteProfessionalScheduleDTO getCompleteProfessionalSchedule(
        ProfessionalProfile professional,
        Company company,
        LocalDate startDate,
        LocalDate endDate
    );

    /**
     * Obtiene horarios completos de un profesional en TODAS las empresas donde trabaja.
     * Similar a getCompleteProfessionalSchedule pero retorna una lista, una por cada empresa.
     * 
     * @param professional Profesional
     * @param startDate Fecha de inicio del rango
     * @param endDate Fecha de fin del rango
     * @return Lista de DTOs completos, uno por cada empresa
     */
    List<CompleteProfessionalScheduleDTO> getAllSchedulesForProfessional(
        ProfessionalProfile professional,
        LocalDate startDate,
        LocalDate endDate
    );
    
    /**
     * Obtiene horarios completos de un profesional FILTRADO por empresa específica.
     * Retorna solo los horarios de UNA empresa en una lista (para mantener compatibilidad de interfaz).
     * 
     * @param professional Profesional
     * @param startDate Fecha de inicio del rango
     * @param endDate Fecha de fin del rango
     * @param companyId ID de la empresa a filtrar
     * @return Lista con un solo DTO de la empresa filtrada
     */
    List<CompleteProfessionalScheduleDTO> getAllSchedulesForProfessional(
        ProfessionalProfile professional,
        LocalDate startDate,
        LocalDate endDate,
        Long companyId
    );

    /**
     * Profesional aprueba una solicitud de cambio de horario.
     *
     * @param requestId ID de la solicitud
     * @param professionalId ID del profesional (para validación)
     * @param responseMessage Mensaje opcional del profesional
     */
    void approveScheduleChange(Long requestId, Long professionalId, String responseMessage);

    /**
     * Profesional rechaza una solicitud de cambio de horario.
     *
     * @param requestId ID de la solicitud
     * @param professionalId ID del profesional (para validación)
     * @param responseMessage Mensaje opcional del profesional
     */
    void rejectScheduleChange(Long requestId, Long professionalId, String responseMessage);

    /**
     * Obtiene solicitudes pendientes de un profesional.
     *
     * @param professionalId ID del profesional
     * @return Lista de solicitudes pendientes
     */
    List<ScheduleChangeRequestDTO> getPendingRequests(Long professionalId);

    /**
     * Obtiene detalles completos de un profesional (vista del owner).
     *
     * @param professionalId ID del profesional
     * @param companyId ID de la empresa del owner
     * @return Detalles del profesional
     */
    ProfessionalDetailDTO getProfessionalDetails(Long professionalId, Long companyId);

    /**
     * Obtiene los horarios ocupados (turnos reservados) de un profesional.
     *
     * @param professional Profesional
     * @param company Empresa
     * @param range Rango de fechas ('week', 'month', 'all')
     * @return Lista de turnos reservados
     */
    List<AppointmentSummaryDTO> getOccupiedSchedule(ProfessionalProfile professional, Company company, String range);

    /**
     * Obtiene la lista de profesionales de una empresa.
     *
     * @param companyId ID de la empresa
     * @return Lista de profesionales
     */
    List<ProfessionalListItemDTO> getCompanyProfessionals(Long companyId);

    /**
     * Job programado: marca como expiradas las solicitudes pendientes que ya pasaron su fecha límite.
     */
    void expirePendingRequests();

    /**
     * Genera bloques de horario desde un patrón recurrente.
     *
     * @param professional Profesional
     * @param company Empresa
     * @param requester Usuario que solicita (owner/supervisor)
     * @param pattern Patrón de horarios
     * @return Bloques generados y aplicados o en solicitud pendiente
     */
    SchedulePatternResponseDTO generateScheduleFromPattern(
        ProfessionalProfile professional,
        Company company,
        UserAccount requester,
        SchedulePatternRequestDTO pattern
    );
}

