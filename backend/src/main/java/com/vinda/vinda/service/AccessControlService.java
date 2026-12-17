package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;

/**
 * Servicio centralizado para validación de acceso y autorización.
 * 
 * Aplica Single Responsibility Principle - solo maneja validación de acceso.
 * Aplica DRY - centraliza lógica de validación que se repite en múltiples controladores.
 * 
 * Este servicio valida que un usuario tenga acceso a una empresa con un rol específico,
 * usando UserRoleAssignment en lugar de solo verificar el owner directo.
 */
public interface AccessControlService {

    /**
     * Valida que un usuario tenga un rol específico en una empresa.
     * 
     * @param userAccount Usuario a validar
     * @param company Empresa
     * @param requiredRole Rol requerido (OWNER, SUPERVISOR, o PROFESSIONAL)
     * @throws com.vinda.vinda.exception.UnauthorizedException si no tiene el rol
     */
    void validateRoleInCompany(UserAccount userAccount, Company company, UserRole requiredRole);

    /**
     * Valida que un usuario tenga al menos uno de los roles especificados en una empresa.
     * Útil para endpoints que aceptan múltiples roles (ej: OWNER o SUPERVISOR).
     * 
     * @param userAccount Usuario a validar
     * @param company Empresa
     * @param allowedRoles Roles permitidos (al menos uno debe estar presente)
     * @throws com.vinda.vinda.exception.UnauthorizedException si no tiene ninguno de los roles
     */
    void validateAnyRoleInCompany(UserAccount userAccount, Company company, UserRole... allowedRoles);

    /**
     * Valida que un usuario sea OWNER de una empresa.
     * Equivalente a validateRoleInCompany(userAccount, company, UserRole.OWNER).
     * 
     * @param userAccount Usuario a validar
     * @param company Empresa
     * @throws com.vinda.vinda.exception.UnauthorizedException si no es OWNER
     */
    void validateOwnership(UserAccount userAccount, Company company);

    /**
     * Verifica si un usuario tiene un rol específico en una empresa (sin lanzar excepción).
     * 
     * @param userAccount Usuario
     * @param company Empresa
     * @param role Rol a verificar
     * @return true si tiene el rol activo, false en caso contrario
     */
    boolean hasRoleInCompany(UserAccount userAccount, Company company, UserRole role);

    /**
     * Verifica si un usuario tiene al menos uno de los roles especificados en una empresa.
     * 
     * @param userAccount Usuario
     * @param company Empresa
     * @param roles Roles a verificar
     * @return true si tiene al menos uno de los roles activos, false en caso contrario
     */
    boolean hasAnyRoleInCompany(UserAccount userAccount, Company company, UserRole... roles);

    /**
     * Valida que un usuario tenga el rol mínimo requerido o superior en la jerarquía.
     * Jerarquía: OWNER (nivel 3) > SUPERVISOR (nivel 2) > PROFESSIONAL (nivel 1)
     * 
     * Ejemplo: Si requiere PROFESSIONAL, acepta PROFESSIONAL, SUPERVISOR u OWNER.
     *          Si requiere SUPERVISOR, acepta SUPERVISOR u OWNER.
     *          Si requiere OWNER, solo acepta OWNER.
     * 
     * @param userAccount Usuario a validar
     * @param company Empresa
     * @param minRequiredRole Rol mínimo requerido
     * @throws com.vinda.vinda.exception.UnauthorizedException si no tiene el rol o superior
     */
    void validateRoleOrHigherInCompany(UserAccount userAccount, Company company, UserRole minRequiredRole);

    /**
     * Verifica si un usuario tiene el rol mínimo requerido o superior en la jerarquía (sin lanzar excepción).
     * 
     * @param userAccount Usuario
     * @param company Empresa
     * @param minRequiredRole Rol mínimo requerido
     * @return true si tiene el rol o superior, false en caso contrario
     */
    boolean hasRoleOrHigher(UserAccount userAccount, Company company, UserRole minRequiredRole);

    /**
     * Obtiene la primera empresa donde el usuario tiene el rol especificado.
     * Útil para obtener la empresa actual del usuario cuando solo trabaja en una.
     * 
     * @param userAccount Usuario
     * @param role Rol requerido
     * @return Primera empresa donde tiene el rol, o null si no tiene ninguna
     */
    Company getFirstCompanyWithRole(UserAccount userAccount, UserRole role);
}

