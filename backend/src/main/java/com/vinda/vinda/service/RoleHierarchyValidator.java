package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;

/**
 * Servicio para validar acceso basado en la jerarquía de roles.
 * 
 * Utiliza AccessControlService.hasPermission() que implementa la jerarquía:
 * OWNER > SUPERVISOR > PROFESSIONAL > CLIENT
 * 
 * Esto centraliza las validaciones de acceso a recursos de empresa basándose
 * en la jerarquía de roles, eliminando validaciones manuales en controllers.
 * 
 * Ejemplo de uso:
 * <pre>
 * // Validar que el usuario tenga rol SUPERVISOR o superior
 * roleHierarchyValidator.validateCompanyAccess(currentUser, company, UserRole.SUPERVISOR);
 * </pre>
 * 
 * Aplica Single Responsibility Principle - solo valida jerarquía de roles.
 */
public interface RoleHierarchyValidator {

    /**
     * Valida que el usuario tenga el rol requerido (o superior) en la empresa.
     * 
     * Usa la jerarquía de roles: OWNER > SUPERVISOR > PROFESSIONAL > CLIENT
     * Un OWNER puede acceder a recursos que requieren SUPERVISOR o PROFESSIONAL.
     *
     * @param currentUser Usuario actual
     * @param company Empresa del recurso
     * @param requiredRole Rol mínimo requerido
     * @throws com.vinda.vinda.exception.UnauthorizedException si no tiene el permiso
     */
    void validateCompanyAccess(UserAccount currentUser, Company company, UserRole requiredRole);

    /**
     * Valida que el usuario sea el propietario del recurso.
     * Útil para recursos personales que solo puede acceder su creador.
     * 
     * @param currentUser Usuario actual
     * @param resourceOwnerId ID del propietario del recurso
     * @throws com.vinda.vinda.exception.UnauthorizedException si no es el propietario
     */
    void validateUserOwnership(UserAccount currentUser, Long resourceOwnerId);

    /**
     * Valida que el usuario pueda acceder a recursos de otro profesional.
     * 
     * Permite acceso si:
     * - El usuario es el propio profesional, o
     * - El usuario tiene rol SUPERVISOR o superior en la empresa
     *
     * @param currentUser Usuario actual
     * @param company Empresa
     * @param professionalUserAccount Profesional cuyo recurso se intenta acceder
     * @throws com.vinda.vinda.exception.UnauthorizedException si no tiene permiso
     */
    void validateProfessionalResourceAccess(UserAccount currentUser, Company company, UserAccount professionalUserAccount);
}

