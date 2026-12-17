package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.entity.UserRoleAssignment;
import com.vinda.vinda.model.enums.UserRole;

import java.util.List;

/**
 * Servicio para gestionar asignaciones de roles de usuarios.
 * 
 * Aplica Single Responsibility Principle - solo maneja lógica de asignaciones de roles.
 */
public interface UserRoleAssignmentService {

    /**
     * Crea una nueva asignación de rol dentro de una empresa.
     * 
     * @param userAccount Usuario (debe ser CLIENT, no ADMINISTRATOR)
     * @param company Empresa (requerida, no puede ser null)
     * @param role Rol a asignar (debe ser OWNER, SUPERVISOR, o PROFESSIONAL)
     * @return Asignación creada
     * @throws com.vinda.vinda.exception.InvalidEntityException si el usuario no es CLIENT,
     *         si la empresa es null, o si el rol no es válido para asignaciones dentro de empresas
     */
    UserRoleAssignment create(UserAccount userAccount, Company company, UserRole role);

    /**
     * Obtiene una asignación por ID.
     * 
     * @param id ID de la asignación
     * @return Asignación encontrada
     * @throws com.vinda.vinda.exception.EntityNotFoundException si no existe
     */
    UserRoleAssignment findById(Long id);

    /**
     * Obtiene todas las asignaciones de un usuario.
     * 
     * @param userAccount Usuario
     * @return Lista de asignaciones
     */
    List<UserRoleAssignment> findByUserAccount(UserAccount userAccount);

    /**
     * Obtiene todas las asignaciones activas de un usuario.
     * 
     * @param userAccount Usuario
     * @return Lista de asignaciones activas
     */
    List<UserRoleAssignment> findActiveByUserAccount(UserAccount userAccount);

    /**
     * Obtiene todas las asignaciones de un usuario en una empresa.
     * 
     * @param userAccount Usuario
     * @param company Empresa
     * @return Lista de asignaciones
     */
    List<UserRoleAssignment> findByUserAccountAndCompany(UserAccount userAccount, Company company);

    /**
     * Obtiene todas las asignaciones de un rol específico para un usuario.
     * 
     * @param userAccount Usuario
     * @param role Rol
     * @return Lista de asignaciones
     */
    List<UserRoleAssignment> findByUserAccountAndRole(UserAccount userAccount, UserRole role);

    /**
     * Obtiene una asignación específica de rol para un usuario en una empresa.
     * 
     * @param userAccount Usuario
     * @param company Empresa
     * @param role Rol
     * @return Asignación si existe
     */
    java.util.Optional<UserRoleAssignment> findByUserAccountAndCompanyAndRole(
            UserAccount userAccount,
            Company company,
            UserRole role);

    /**
     * Verifica si un usuario tiene un rol específico en una empresa.
     * 
     * @param userAccount Usuario
     * @param company Empresa
     * @param role Rol
     * @return true si tiene el rol
     */
    boolean hasRoleInCompany(UserAccount userAccount, Company company, UserRole role);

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
     * Returns all role assignments for a given company.
     * Used for broadcasting notifications to all members of a company.
     *
     * @param company Empresa
     * @return Lista de asignaciones
     */
    List<UserRoleAssignment> findByCompany(Company company);
}

