package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalCompanyAssignment;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.enums.UserRole;

import java.util.List;

/**
 * Servicio para gestionar asignaciones de profesionales a empresas.
 * 
 * Aplica Single Responsibility Principle - solo maneja lógica de asignaciones.
 */
public interface ProfessionalCompanyAssignmentService {

    /**
     * Crea una nueva asignación de profesional a empresa.
     * 
     * @param professional Profesional
     * @param company Empresa
     * @param branch Sucursal (opcional)
     * @param role Rol del profesional en la empresa
     * @return Asignación creada
     */
    ProfessionalCompanyAssignment create(
            ProfessionalProfile professional,
            Company company,
            com.vinda.vinda.model.entity.Branch branch,
            UserRole role);

    /**
     * Obtiene una asignación por ID.
     * 
     * @param id ID de la asignación
     * @return Asignación encontrada
     * @throws com.vinda.vinda.exception.EntityNotFoundException si no existe
     */
    ProfessionalCompanyAssignment findById(Long id);

    /**
     * Obtiene todas las asignaciones de un profesional.
     * 
     * @param professional Profesional
     * @return Lista de asignaciones
     */
    List<ProfessionalCompanyAssignment> findByProfessional(ProfessionalProfile professional);

    /**
     * Obtiene todas las asignaciones activas de un profesional.
     * 
     * @param professional Profesional
     * @return Lista de asignaciones activas
     */
    List<ProfessionalCompanyAssignment> findActiveByProfessional(ProfessionalProfile professional);

    /**
     * Obtiene todas las asignaciones de una empresa.
     * 
     * @param company Empresa
     * @return Lista de asignaciones
     */
    List<ProfessionalCompanyAssignment> findByCompany(Company company);

    /**
     * Obtiene una asignación específica de un profesional en una empresa.
     * 
     * @param professional Profesional
     * @param company Empresa
     * @return Asignación si existe
     */
    java.util.Optional<ProfessionalCompanyAssignment> findByProfessionalAndCompany(
            ProfessionalProfile professional,
            Company company);

    /**
     * Desactiva una asignación (soft delete).
     * 
     * @param assignmentId ID de la asignación
     */
    void deactivate(Long assignmentId);

    /**
     * Activa una asignación.
     * 
     * @param assignmentId ID de la asignación
     */
    void activate(Long assignmentId);

    /**
     * Returns true if the professional has an active assignment to the given company.
     */
    boolean isActiveForCompany(ProfessionalProfile professional, Company company);
}

