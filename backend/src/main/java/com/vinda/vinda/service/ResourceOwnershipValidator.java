package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.ProfessionalSchedule;

/**
 * Servicio para validar que los recursos pertenezcan a la empresa correcta.
 * 
 * ✅ NUEVO: Previene accesos no autorizados a recursos de otras empresas.
 * 
 * Escenario de riesgo:
 * - Usuario es PROFESSIONAL en Empresa A
 * - Usuario llama a /api/owner/companies/1/appointments/999/confirm
 * - Backend valida que usuario tenga rol en Empresa 1 ✅
 * - ❌ PERO NO valida que Appointment 999 pertenezca a Empresa 1
 * - Usuario puede confirmar turnos de OTRA empresa
 * 
 * Este servicio agrega esa validación faltante.
 * 
 * Aplica Single Responsibility Principle - solo valida ownership de recursos.
 * Aplica DRY - centraliza validaciones de ownership que se repiten.
 */
public interface ResourceOwnershipValidator {

    /**
     * Valida que un turno pertenezca a una empresa específica.
     * 
     * Validación: El profesional del turno debe pertenecer a la empresa.
     * 
     * @param appointment Turno
     * @param company Empresa
     * @throws com.vinda.vinda.exception.UnauthorizedException si el turno no pertenece a la empresa
     */
    void validateAppointmentBelongsToCompany(Appointment appointment, Company company);

    /**
     * Valida que un turno pertenezca a una empresa específica (por ID).
     * 
     * @param appointmentId ID del turno
     * @param companyId ID de la empresa
     * @throws com.vinda.vinda.exception.ResourceNotFoundException si el turno no existe
     * @throws com.vinda.vinda.exception.UnauthorizedException si el turno no pertenece a la empresa
     */
    void validateAppointmentBelongsToCompany(Long appointmentId, Long companyId);

    /**
     * Valida que un profesional pertenezca a una empresa específica.
     * 
     * @param professional Profesional
     * @param company Empresa
     * @throws com.vinda.vinda.exception.UnauthorizedException si el profesional no pertenece a la empresa
     */
    void validateProfessionalBelongsToCompany(ProfessionalProfile professional, Company company);

    /**
     * Valida que un profesional pertenezca a una empresa específica (por ID).
     * 
     * @param professionalId ID del profesional
     * @param companyId ID de la empresa
     * @throws com.vinda.vinda.exception.ResourceNotFoundException si el profesional no existe
     * @throws com.vinda.vinda.exception.UnauthorizedException si el profesional no pertenece a la empresa
     */
    void validateProfessionalBelongsToCompany(Long professionalId, Long companyId);

    /**
     * Valida que un horario pertenezca a un profesional de la empresa.
     * 
     * @param schedule Horario
     * @param company Empresa
     * @throws com.vinda.vinda.exception.UnauthorizedException si el horario no pertenece a un profesional de la empresa
     */
    void validateScheduleBelongsToCompany(ProfessionalSchedule schedule, Company company);

    /**
     * Valida que un horario pertenezca a un profesional de la empresa (por ID).
     * 
     * @param scheduleId ID del horario
     * @param companyId ID de la empresa
     * @throws com.vinda.vinda.exception.ResourceNotFoundException si el horario no existe
     * @throws com.vinda.vinda.exception.UnauthorizedException si el horario no pertenece a un profesional de la empresa
     */
    void validateScheduleBelongsToCompany(Long scheduleId, Long companyId);

    /**
     * Verifica si un turno pertenece a una empresa (sin lanzar excepción).
     * 
     * @param appointment Turno
     * @param company Empresa
     * @return true si el turno pertenece a la empresa, false en caso contrario
     */
    boolean appointmentBelongsToCompany(Appointment appointment, Company company);

    /**
     * Verifica si un profesional pertenece a una empresa (sin lanzar excepción).
     * 
     * @param professional Profesional
     * @param company Empresa
     * @return true si el profesional pertenece a la empresa, false en caso contrario
     */
    boolean professionalBelongsToCompany(ProfessionalProfile professional, Company company);
}

