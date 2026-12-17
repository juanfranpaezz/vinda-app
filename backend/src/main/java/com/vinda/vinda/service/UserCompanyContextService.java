package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;

import java.util.List;
import java.util.Optional;

/**
 * Servicio helper para obtener el contexto de company de un usuario.
 * 
 * Arquitectura:
 * - UserAccount NO tiene relación directa con Company
 * - Los roles OWNER/SUPERVISOR/PROFESSIONAL se asignan vía UserRoleAssignment
 * - Este servicio centraliza la lógica para obtener companies de un usuario
 * 
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 */
public interface UserCompanyContextService {

    /**
     * Obtiene la primera company donde el usuario tiene rol OWNER.
     * Útil para controllers donde se asume que el usuario es owner de UNA empresa.
     * 
     * @param user Usuario
     * @return Company si es owner, Optional.empty() si no
     */
    Optional<Company> getOwnerCompany(UserAccount user);

    /**
     * Obtiene todas las companies donde el usuario tiene un rol específico.
     * 
     * @param user Usuario
     * @param role Rol (OWNER, SUPERVISOR, PROFESSIONAL)
     * @return Lista de companies
     */
    List<Company> getCompaniesByRole(UserAccount user, UserRole role);

    /**
     * Obtiene todas las companies donde el usuario tiene algún rol.
     * 
     * @param user Usuario
     * @return Lista de companies
     */
    List<Company> getAllUserCompanies(UserAccount user);

    /**
     * Verifica si el usuario tiene un rol específico en una company.
     * 
     * @param user Usuario
     * @param company Company
     * @param role Rol
     * @return TRUE si tiene el rol
     */
    boolean hasRole(UserAccount user, Company company, UserRole role);

    /**
     * Verifica si el usuario es owner de una company.
     * 
     * @param user Usuario
     * @param company Company
     * @return TRUE si es owner
     */
    boolean isOwner(UserAccount user, Company company);

    /**
     * Verifica si el usuario es supervisor de una company.
     * 
     * @param user Usuario
     * @param company Company
     * @return TRUE si es supervisor
     */
    boolean isSupervisor(UserAccount user, Company company);
}

