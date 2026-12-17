package com.vinda.vinda.utils;

import com.vinda.vinda.config.JwtUserDetails;
import com.vinda.vinda.exception.UnauthorizedException;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.multitenancy.TenantFilterManager;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Utilidad para operaciones de seguridad.
 *
 * V14 Refactor (2026-01-14):
 * - Agregado validateCompanyAccess() para prevenir multi-tenant leakage
 * - Validación centralizada de acceso a recursos scoped por empresa
 *
 * V15 Refactor (2026-04-01):
 * - Added getCurrentUserAccount() and getCurrentOwnerCompany() helpers
 *   to eliminate 8-line owner-context boilerplate from controllers.
 */
@Component
@RequiredArgsConstructor
public class SecurityUtils {

    private final UserCompanyContextService userCompanyContextService;
    private final UserAccountService userAccountService;
    private final TenantFilterManager tenantFilterManager;

    public String getCurrentUserEmail() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()) {
            return authentication.getName();
        }
        return null;
    }

    public Long getCurrentProfileId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated() && authentication.getDetails() instanceof JwtUserDetails) {
            JwtUserDetails details = (JwtUserDetails) authentication.getDetails();
            return details.getProfileId();
        }
        return null;
    }

    public Long getCurrentUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated() && authentication.getDetails() instanceof JwtUserDetails) {
            JwtUserDetails details = (JwtUserDetails) authentication.getDetails();
            return details.getUserId();
        }
        return null;
    }
    
    /**
     * Valida que el usuario autenticado tenga acceso a una empresa específica.
     * 
     * V14: Método crítico para prevenir data leakage multi-tenant.
     * 
     * @param user Usuario autenticado
     * @param companyId ID de la empresa a validar
     * @throws UnauthorizedException si el usuario NO tiene acceso a la empresa
     */
    public void validateCompanyAccess(UserAccount user, Long companyId) {
        if (user == null) {
            throw new UnauthorizedException("User not authenticated");
        }

        if (companyId == null) {
            // Recurso no tiene company (ej: profesional independiente)
            return;
        }

        // C-phase CR-2 (2026-04-27): bypass ADMIN ELIMINADO. Decisión CEO Bloque H #3:
        // "RoleHierarchy ELIMINADA. SIN bypass ADMIN. ADMIN y USER son disjuntos
        // (no jerárquicos). Jerarquía intra-empresa OWNER>SUPERVISOR>PROFESSIONAL solo
        // en service layer." Si un ADMIN necesita actuar sobre una company, debe tener
        // un UserRoleAssignment explícito (futuro: endpoint admin de impersonate/sudo).
        // Antes había:  if (user.getRole() == AccountRole.ADMIN) return;

        // Verificar si usuario tiene algún rol en la empresa
        boolean hasAccess = userCompanyContextService.getAllUserCompanies(user)
                .stream()
                .anyMatch(company -> company.getId().equals(companyId));

        if (!hasAccess) {
            throw new UnauthorizedException(
                String.format("User %d does not have access to company %d",
                            user.getId(), companyId)
            );
        }
    }
    
    /**
     * Valida que el usuario autenticado tenga acceso a una empresa.
     * 
     * @param user Usuario autenticado
     * @param company Company a validar
     * @throws UnauthorizedException si el usuario NO tiene acceso
     */
    public void validateCompanyAccess(UserAccount user, Company company) {
        if (company != null) {
            validateCompanyAccess(user, company.getId());
        }
    }
    
    /**
     * Verifica si el usuario tiene un rol específico en una empresa.
     *
     * @param user Usuario
     * @param company Company
     * @param role Rol requerido
     * @return TRUE si tiene el rol
     */
    public boolean hasRoleInCompany(UserAccount user, Company company, UserRole role) {
        if (user == null || company == null) {
            return false;
        }

        // C-phase CR-2 (2026-04-27): bypass ADMIN ELIMINADO. Decisión CEO Bloque H #3:
        // ADMIN y USER son disjuntos. ADMIN no tiene rol intra-empresa salvo que tenga
        // un UserRoleAssignment explícito. Si un ADMIN necesita ejecutar un check rol-en-company,
        // debe tener el assignment correspondiente (igual que cualquier USER).
        // Antes había:  if (user.getRole() == AccountRole.ADMIN) return true;

        return userCompanyContextService.hasRole(user, company, role);
    }

    /**
     * Returns the UserAccount for the currently authenticated user.
     * Eliminates boilerplate: userAccountService.findById(securityUtils.getCurrentUserId())
     *
     * @throws IllegalStateException if user is not authenticated
     */
    public UserAccount getCurrentUserAccount() {
        Long userId = getCurrentUserId();
        if (userId == null) {
            throw new IllegalStateException("User not authenticated");
        }
        return userAccountService.findById(userId);
    }

    /**
     * Returns the Company owned (or supervised) by the current user,
     * and enables the tenant filter for that company.
     *
     * Replaces the 8-line owner-context pattern in controllers:
     * <pre>
     *   UserAccount user = userAccountService.findByEmail(auth.getName());
     *   Company company = userCompanyContextService.getOwnerCompany(user)
     *       .or(...)
     *       .orElseThrow(...);
     *   tenantFilterManager.enableFilter(company.getId());
     * </pre>
     *
     * @throws IllegalStateException if current user is not owner/supervisor of any company
     */
    public Company getCurrentOwnerCompany() {
        UserAccount user = getCurrentUserAccount();
        Company company = userCompanyContextService.getOwnerCompany(user)
                .or(() -> userCompanyContextService.getCompaniesByRole(user, UserRole.SUPERVISOR)
                        .stream().findFirst())
                .orElseThrow(() -> new IllegalStateException("El usuario no es owner ni supervisor de ninguna empresa"));
        tenantFilterManager.enableFilter(company.getId());
        return company;
    }
}

