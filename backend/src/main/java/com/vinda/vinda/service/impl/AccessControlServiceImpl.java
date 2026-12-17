package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.UnauthorizedException;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.service.AccessControlService;
import com.vinda.vinda.service.UserRoleAssignmentService;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/**
 * Implementación del servicio de control de acceso.
 * 
 * Centraliza toda la lógica de validación de acceso a empresas.
 * Usa UserRoleAssignment para validar roles, no solo el owner directo.
 * 
 * ✅ MEJORA: Implementa jerarquía de roles.
 * Jerarquía: OWNER (nivel 3) > SUPERVISOR (nivel 2) > PROFESSIONAL (nivel 1)
 * 
 * Esto significa que:
 * - OWNER tiene permisos de SUPERVISOR y PROFESSIONAL
 * - SUPERVISOR tiene permisos de PROFESSIONAL
 * - PROFESSIONAL solo tiene sus propios permisos
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccessControlServiceImpl implements AccessControlService {

    private final UserRoleAssignmentService userRoleAssignmentService;
    
    /**
     * Jerarquía de roles (orden descendente de privilegios).
     * OWNER (3) > SUPERVISOR (2) > PROFESSIONAL (1)
     */
    private static final Map<UserRole, Integer> ROLE_HIERARCHY = Map.of(
        UserRole.OWNER, 3,
        UserRole.SUPERVISOR, 2,
        UserRole.PROFESSIONAL, 1
    );

    @Override
    @Transactional(readOnly = true)
    public void validateRoleInCompany(UserAccount userAccount, Company company, UserRole requiredRole) {
        log.debug("Validating role {} for user {} in company {}", 
                requiredRole, userAccount.getId(), company.getId());

        // Validar que la empresa esté activa
        if (!Boolean.TRUE.equals(company.getIsActive())) {
            log.warn("User {} attempted to access inactive company {}", 
                    userAccount.getId(), company.getId());
            throw new UnauthorizedException("La empresa no está activa");
        }

        // Validar que el usuario tenga el rol requerido en la empresa
        boolean hasRole = userRoleAssignmentService.hasRoleInCompany(userAccount, company, requiredRole);
        
        if (!hasRole) {
            log.warn("User {} does not have role {} in company {}", 
                    userAccount.getId(), requiredRole, company.getId());
            throw new UnauthorizedException(
                    String.format("No tienes permiso para acceder a esta empresa como %s", 
                            getRoleDisplayName(requiredRole)));
        }

        log.debug("Role validation successful for user {} in company {} with role {}", 
                userAccount.getId(), company.getId(), requiredRole);
    }

    @Override
    @Transactional(readOnly = true)
    public void validateAnyRoleInCompany(UserAccount userAccount, Company company, UserRole... allowedRoles) {
        log.debug("Validating any role from {} for user {} in company {}", 
                java.util.Arrays.toString(allowedRoles), userAccount.getId(), company.getId());

        // Validar que la empresa esté activa
        if (!Boolean.TRUE.equals(company.getIsActive())) {
            log.warn("User {} attempted to access inactive company {}", 
                    userAccount.getId(), company.getId());
            throw new UnauthorizedException("La empresa no está activa");
        }

        // Validar que el usuario tenga al menos uno de los roles permitidos
        boolean hasAnyRole = hasAnyRoleInCompany(userAccount, company, allowedRoles);
        
        if (!hasAnyRole) {
            log.warn("User {} does not have any of the required roles {} in company {}", 
                    userAccount.getId(), java.util.Arrays.toString(allowedRoles), company.getId());
            throw new UnauthorizedException(
                    "No tienes permiso para acceder a esta empresa con ninguno de los roles requeridos");
        }

        log.debug("Role validation successful for user {} in company {} with one of roles {}", 
                userAccount.getId(), company.getId(), java.util.Arrays.toString(allowedRoles));
    }

    @Override
    @Transactional(readOnly = true)
    public void validateOwnership(UserAccount userAccount, Company company) {
        validateRoleInCompany(userAccount, company, UserRole.OWNER);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasRoleInCompany(UserAccount userAccount, Company company, UserRole role) {
        // Validar que la empresa esté activa
        if (!Boolean.TRUE.equals(company.getIsActive())) {
            return false;
        }

        return userRoleAssignmentService.hasRoleInCompany(userAccount, company, role);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasAnyRoleInCompany(UserAccount userAccount, Company company, UserRole... roles) {
        // Validar que la empresa esté activa
        if (!Boolean.TRUE.equals(company.getIsActive())) {
            return false;
        }

        for (UserRole role : roles) {
            if (userRoleAssignmentService.hasRoleInCompany(userAccount, company, role)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Obtiene el nombre legible de un rol para mensajes de error.
     */
    private String getRoleDisplayName(UserRole role) {
        return switch (role) {
            case OWNER -> "dueño";
            case SUPERVISOR -> "supervisor";
            case PROFESSIONAL -> "profesional";
            default -> role.name().toLowerCase();
        };
    }

    @Override
    @Transactional(readOnly = true)
    public void validateRoleOrHigherInCompany(UserAccount userAccount, Company company, UserRole minRequiredRole) {
        log.debug("Validating role {} or higher for user {} in company {}", 
                minRequiredRole, userAccount.getId(), company.getId());

        // Validar que la empresa esté activa
        if (!Boolean.TRUE.equals(company.getIsActive())) {
            log.warn("User {} attempted to access inactive company {}", 
                    userAccount.getId(), company.getId());
            throw new UnauthorizedException("La empresa no está activa");
        }

        // ✅ Validar que tenga el rol requerido O SUPERIOR en la jerarquía
        boolean hasAccess = hasRoleOrHigher(userAccount, company, minRequiredRole);
        
        if (!hasAccess) {
            log.warn("User {} does not have role {} or higher in company {}", 
                    userAccount.getId(), minRequiredRole, company.getId());
            throw new UnauthorizedException(
                    String.format("Necesitas ser %s o superior para realizar esta acción", 
                            getRoleDisplayName(minRequiredRole)));
        }

        log.debug("Role validation successful for user {} in company {} with role {} or higher", 
                userAccount.getId(), company.getId(), minRequiredRole);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasRoleOrHigher(UserAccount userAccount, Company company, UserRole minRequiredRole) {
        // Validar que la empresa esté activa
        if (!Boolean.TRUE.equals(company.getIsActive())) {
            return false;
        }

        // Obtener nivel mínimo requerido
        int minLevel = ROLE_HIERARCHY.getOrDefault(minRequiredRole, 0);
        
        if (minLevel == 0) {
            // Rol no está en jerarquía (ej: CLIENT, ADMINISTRATOR)
            // Fallback a validación exacta
            return userRoleAssignmentService.hasRoleInCompany(userAccount, company, minRequiredRole);
        }

        // Verificar si tiene algún rol con nivel mayor o igual
        for (Map.Entry<UserRole, Integer> entry : ROLE_HIERARCHY.entrySet()) {
            UserRole role = entry.getKey();
            int roleLevel = entry.getValue();
            
            // Si el nivel del rol es mayor o igual al mínimo requerido
            if (roleLevel >= minLevel && 
                userRoleAssignmentService.hasRoleInCompany(userAccount, company, role)) {
                log.debug("User {} has role {} (level {}) which satisfies requirement {} (level {})", 
                        userAccount.getId(), role, roleLevel, minRequiredRole, minLevel);
                return true;
            }
        }
        
        return false;
    }

    @Override
    @Transactional(readOnly = true)
    public Company getFirstCompanyWithRole(UserAccount userAccount, UserRole role) {
        log.debug("Getting first company where user {} has role {}", 
                PiiMaskUtil.maskEmail(userAccount.getEmail()), role);
        
        // Usar el servicio de UserRoleAssignment para obtener empresas
        java.util.List<com.vinda.vinda.model.entity.UserRoleAssignment> assignments = 
                userRoleAssignmentService.findByUserAccountAndRole(userAccount, role);
        
        // Filtrar activas y obtener primera empresa
        java.util.Optional<com.vinda.vinda.model.entity.UserRoleAssignment> activeAssignment = 
                assignments.stream()
                .filter(a -> Boolean.TRUE.equals(a.getIsActive()))
                .findFirst();
        
        if (activeAssignment.isPresent()) {
            Company company = activeAssignment.get().getCompany();
            log.debug("Found company {} for user {} with role {}", 
                    company.getName(), PiiMaskUtil.maskEmail(userAccount.getEmail()), role);
            return company;
        }
        
        log.debug("No company found for user {} with role {}", 
                PiiMaskUtil.maskEmail(userAccount.getEmail()), role);
        return null;
    }
}

