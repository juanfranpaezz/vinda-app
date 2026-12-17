package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.calendar.CompanyCalendarViewDTO;
import com.vinda.vinda.model.dto.calendar.UnifiedCalendarEventDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Servicio para gestionar calendarios unificados.
 * 
 * Responsabilidades:
 * - Calendario unificado de profesionales (turnos como profesional y como cliente)
 * - Calendario de empresa (para dueños y supervisores)
 * 
 * Aplica Single Responsibility Principle - solo maneja lógica de calendarios.
 */
public interface UnifiedCalendarService {

    /**
     * Obtiene el calendario unificado de un profesional.
     * Incluye:
     * - Turnos donde el profesional actúa como PROFESSIONAL
     * - Turnos donde el profesional actúa como CLIENT
     * 
     * @param professional Profesional
     * @param startDate Fecha de inicio del rango
     * @param endDate Fecha de fin del rango
     * @return Lista de eventos de calendario unificado
     */
    List<UnifiedCalendarEventDTO> getProfessionalUnifiedCalendar(
            ProfessionalProfile professional,
            LocalDate startDate,
            LocalDate endDate);

    /**
     * Obtiene el calendario de una empresa (vista de dueño).
     * Incluye todos los turnos de la empresa, con información de profesionales y clientes.
     * 
     * @param company Empresa
     * @param startDate Fecha de inicio del rango
     * @param endDate Fecha de fin del rango
     * @return Lista de eventos de calendario de empresa
     */
    List<CompanyCalendarViewDTO> getOwnerCompanyCalendar(
            Company company,
            LocalDate startDate,
            LocalDate endDate);

    /**
     * Obtiene el calendario de una empresa (vista de supervisor).
     * Similar a getOwnerCompanyCalendar pero sin permisos de gestión.
     * 
     * @param company Empresa
     * @param startDate Fecha de inicio del rango
     * @param endDate Fecha de fin del rango
     * @return Lista de eventos de calendario de empresa
     */
    List<CompanyCalendarViewDTO> getSupervisorCompanyCalendar(
            Company company,
            LocalDate startDate,
            LocalDate endDate);
}

