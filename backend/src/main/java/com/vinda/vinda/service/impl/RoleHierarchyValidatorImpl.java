package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.UnauthorizedException;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.service.AccessControlService;
import com.vinda.vinda.service.RoleHierarchyValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Implementación del validador de jerarquía de roles.
 * 
 * Centraliza la lógica para verificar si un usuario tiene los permisos adecuados
 * basándose en la jerarquía: OWNER > SUPERVISOR > PROFESSIONAL > CLIENT.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RoleHierarchyValidatorImpl implements RoleHierarchyValidator {

    private final AccessControlService accessControlService;

    @Override
    @Transactional(readOnly = true)
    public void validateCompanyAccess(UserAccount currentUser, Company company, UserRole requiredRole) {
        log.debug("Validating company access for user {} in company {} with required role {}",
                currentUser.getId(), company.getId(), requiredRole);

        if (!accessControlService.hasRoleOrHigher(currentUser, company, requiredRole)) {
            log.warn("User {} does not have required permission {} for company {}",
                    currentUser.getId(), requiredRole, company.getId());
            throw new UnauthorizedException(
                    String.format("No tienes permiso para acceder a recursos de la empresa %s con el rol %s o superior",
                            company.getName(), getRoleDisplayName(requiredRole)));
        }
        
        log.debug("Company access granted for user {} in company {}", currentUser.getId(), company.getId());
    }

    @Override
    @Transactional(readOnly = true)
    public void validateUserOwnership(UserAccount currentUser, Long resourceOwnerId) {
        log.debug("Validating user ownership for user {} against owner ID {}",
                currentUser.getId(), resourceOwnerId);

        if (!currentUser.getId().equals(resourceOwnerId)) {
            log.warn("User {} attempted to access resource owned by {}",
                    currentUser.getId(), resourceOwnerId);
            throw new UnauthorizedException("No tienes permiso para acceder a este recurso.");
        }
        
        log.debug("User ownership validated for user {}", currentUser.getId());
    }

    @Override
    @Transactional(readOnly = true)
    public void validateProfessionalResourceAccess(UserAccount currentUser, Company company, UserAccount professionalUserAccount) {
        log.debug("Validating professional resource access for user {} in company {} for professional {}",
                currentUser.getId(), company.getId(), professionalUserAccount.getId());

        // Un profesional siempre puede acceder a sus propios recursos
        if (currentUser.getId().equals(professionalUserAccount.getId())) {
            log.debug("User {} is accessing their own professional resources.", currentUser.getId());
            return;
        }

        // Si no es el propio profesional, debe tener rol SUPERVISOR o superior
        // (la jerarquía ya está manejada por hasRoleOrHigher)
        if (!accessControlService.hasRoleOrHigher(currentUser, company, UserRole.SUPERVISOR)) {
            log.warn("User {} does not have sufficient role to access professional {}'s resources in company {}",
                    currentUser.getId(), professionalUserAccount.getId(), company.getId());
            throw new UnauthorizedException(
                    String.format("No tienes permiso para acceder a los recursos del profesional %s en la empresa %s",
                            professionalUserAccount.getEmail(), company.getName()));
        }
        
        log.debug("Professional resource access granted for user {} to professional {}'s resources in company {}",
                currentUser.getId(), professionalUserAccount.getId(), company.getId());
    }

    private String getRoleDisplayName(UserRole role) {
        // Refactor 2026-04-27: UserRole ya solo tiene OWNER/SUPERVISOR/PROFESSIONAL.
        // Los antiguos CLIENT/ADMINISTRATOR se eliminaron — ahora viven como
        // AccountRole.USER/ADMIN. Este switch es exhaustivo del enum nuevo.
        return switch (role) {
            case OWNER -> "dueño";
            case SUPERVISOR -> "supervisor";
            case PROFESSIONAL -> "profesional";
        };
    }
}

