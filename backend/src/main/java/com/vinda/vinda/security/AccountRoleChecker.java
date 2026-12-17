package com.vinda.vinda.security;

import com.vinda.vinda.config.JwtUserDetails;
import com.vinda.vinda.model.dto.security.CompanyRoleEntry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;

/**
 * Bean SpEL para chequeos de rol intra-empresa en {@code @PreAuthorize}.
 *
 * Refactor 2026-04-27 (REFACTOR_ROLES_PLAN_2026-04-27 Fase 5): reemplaza el patrón
 * histórico {@code @PreAuthorize("hasRole('OWNER')")} por
 * {@code @PreAuthorize("@accountRoleChecker.hasCompanyRole(authentication, 'OWNER')")}.
 * Razón: post-refactor, los roles intra-empresa (OWNER/SUPERVISOR/PROFESSIONAL) NO viajan
 * como authorities Spring (esas son flat: ROLE_USER o ROLE_ADMIN solamente). Viajan en
 * {@link JwtUserDetails#getCompanies()}, que este bean consulta.
 *
 * Decisión CEO (Bloque H #3): NO hay bypass automático ADMIN. ADMIN y USER son disjuntos
 * — un ADMIN no es OWNER de ninguna empresa salvo que tenga el UserRoleAssignment explícito.
 * Si necesitamos que ADMIN pueda hacer support ops sobre una empresa, hay que crear un
 * UserRoleAssignment explícito (futuro: endpoint admin de impersonate / sudo).
 *
 * Decisión CEO (Bloque H #7): TODOS los controllers que reciben companyId path/body
 * usan {@link #hasCompanyRoleFor} (scoped). Los que NO reciben companyId usan
 * {@link #hasCompanyRole} (genérico — owner-default contextual).
 */
@Slf4j
@Component("accountRoleChecker")
@RequiredArgsConstructor
public class AccountRoleChecker {

    /**
     * Devuelve true si la authentication tiene el role indicado en CUALQUIER company.
     * Usar cuando el endpoint NO recibe companyId como parámetro y trabaja en el contexto
     * del owner-default del usuario (ej: GET /api/owner/billing/status — busca la company
     * dueña del usuario sin que el caller la especifique).
     *
     * Usar SpEL: {@code @PreAuthorize("@accountRoleChecker.hasCompanyRole(authentication, 'OWNER')")}.
     */
    public boolean hasCompanyRole(Authentication authentication, String role) {
        if (authentication == null || role == null || role.isBlank()) {
            return false;
        }
        List<CompanyRoleEntry> companies = extractCompanies(authentication);
        return companies.stream().anyMatch(entry -> role.equals(entry.role()));
    }

    /**
     * Devuelve true si la authentication tiene el role indicado para la company SPECIFIC.
     * Usar cuando el endpoint recibe companyId como path/query/body — el chequeo de tenancy
     * se valida vs ESE companyId concreto (defense-in-depth contra tenant-confusion).
     *
     * Ejemplo:
     * {@code @PreAuthorize("@accountRoleChecker.hasCompanyRoleFor(authentication, 'OWNER', #companyId)")}.
     *
     * Si {@code companyId} es null, falla CLOSED (devuelve false) para no abrir un loophole
     * silencioso si el caller olvida pasar el parámetro.
     */
    public boolean hasCompanyRoleFor(Authentication authentication, String role, Long companyId) {
        if (authentication == null || role == null || role.isBlank() || companyId == null) {
            return false;
        }
        List<CompanyRoleEntry> companies = extractCompanies(authentication);
        return companies.stream()
                .anyMatch(entry -> companyId.equals(entry.companyId()) && role.equals(entry.role()));
    }

    /**
     * Atajo lógico para múltiples roles aceptables (OR semántico).
     * Ejemplo: {@code hasAnyCompanyRole(auth, 'OWNER', 'SUPERVISOR')}.
     */
    public boolean hasAnyCompanyRole(Authentication authentication, String... roles) {
        if (authentication == null || roles == null || roles.length == 0) {
            return false;
        }
        List<CompanyRoleEntry> companies = extractCompanies(authentication);
        List<String> roleList = Arrays.asList(roles);
        return companies.stream().anyMatch(entry -> roleList.contains(entry.role()));
    }

    /**
     * Versión scoped por company de hasAnyCompanyRole.
     */
    public boolean hasAnyCompanyRoleFor(Authentication authentication, Long companyId, String... roles) {
        if (authentication == null || companyId == null || roles == null || roles.length == 0) {
            return false;
        }
        List<CompanyRoleEntry> companies = extractCompanies(authentication);
        List<String> roleList = Arrays.asList(roles);
        return companies.stream()
                .anyMatch(entry -> companyId.equals(entry.companyId()) && roleList.contains(entry.role()));
    }

    /**
     * Devuelve true si la authentication es ADMIN (rol global VINDA staff).
     * Útil para combinar en SpEL: {@code "isAdmin(authentication) or hasCompanyRoleFor(...)"}.
     */
    public boolean isAdmin(Authentication authentication) {
        if (authentication == null) {
            return false;
        }
        if (authentication.getDetails() instanceof JwtUserDetails details) {
            return "ADMIN".equals(details.getAccountRole());
        }
        return authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    /**
     * Extrae los companies[] del JwtUserDetails. Devuelve lista vacía si no está
     * presente — es defensa contra autenticaciones que no pasan por JwtAuthenticationFilter
     * (tests con mock auth, edge cases).
     */
    private List<CompanyRoleEntry> extractCompanies(Authentication authentication) {
        Object details = authentication.getDetails();
        if (details instanceof JwtUserDetails jwtDetails && jwtDetails.getCompanies() != null) {
            return jwtDetails.getCompanies();
        }
        return List.of();
    }
}
