package com.vinda.vinda.config;

/**
 * Constantes de roles para usar en {@code @PreAuthorize} y {@code SecurityConfig}.
 *
 * Refactor 2026-04-27 (REFACTOR_ROLES_PLAN_2026-04-27 Fase 5): el modelo cambió.
 * Antes existían 5 valores en el JWT (CLIENT/PROFESSIONAL/SUPERVISOR/OWNER/ADMINISTRATOR)
 * y se chequeaban con {@code hasRole(...)} via Spring authority {@code ROLE_X}. Post
 * refactor, el JWT lleva:
 *   - {@code accountRole}: USER o ADMIN (chequeado con {@code hasRole(...)} estándar Spring,
 *     porque sí son authority Spring flat ROLE_USER / ROLE_ADMIN).
 *   - {@code companies[]}: lista de roles intra-empresa (OWNER/SUPERVISOR/PROFESSIONAL),
 *     consultados via SpEL custom contra el bean {@code accountRoleChecker}.
 *
 * Las constantes IS_X mantienen su nombre histórico para minimizar el blast radius en los
 * controllers (~94 controllers que ya las usaban no requieren tocar el @PreAuthorize, solo
 * las definiciones acá apuntan al bean nuevo).
 *
 * Decisión CEO Bloque H #7: TODOS los controllers que reciben companyId path/body deben
 * usar las variantes _FOR_COMPANY (scoped por companyId concreto). Los que no reciben
 * companyId usan las variantes genéricas (chequeo "tiene rol X en alguna company").
 */
public final class SecurityRoles {

    private SecurityRoles() {}

    // ==================== NOMBRES DE ROL ====================
    // Roles globales (AccountRole — son authority Spring ROLE_X):
    public static final String USER  = "USER";
    public static final String ADMIN = "ADMIN";

    // Roles intra-empresa (UserRole — NO son authority Spring; viven en JwtUserDetails.companies):
    public static final String OWNER        = "OWNER";
    public static final String SUPERVISOR   = "SUPERVISOR";
    public static final String PROFESSIONAL = "PROFESSIONAL";

    // Compat alias del nombre viejo (deprecado — borrar cuando ningún caller lo use):
    @Deprecated public static final String ADMINISTRATOR = ADMIN;

    // ==================== EXPRESIONES SPEL PARA @PreAuthorize ====================

    // ── Rol global (Spring authority) ──────────────────────────────────────────
    public static final String IS_ADMIN = "hasRole('" + ADMIN + "')";
    /** Alias histórico — apunta al mismo SpEL que IS_ADMIN. */
    @Deprecated public static final String IS_ADMINISTRATOR = IS_ADMIN;

    /** Cualquier usuario autenticado (rol USER o ADMIN). */
    public static final String IS_AUTHENTICATED = "isAuthenticated()";

    /**
     * Refactor 2026-04-27: el rol "CLIENT" desapareció. Cualquier endpoint que requería
     * "ser CLIENT" ahora pide "estar autenticado" (todo USER autenticado puede ser
     * cliente de cualquier empresa via reservas — no es un rol formal).
     */
    public static final String IS_CLIENT = IS_AUTHENTICATED;

    // ── Roles intra-empresa GENÉRICOS (sin scope por companyId) ───────────────
    // Usar cuando el endpoint NO recibe companyId — el chequeo es "el usuario tiene
    // rol X en ALGUNA empresa". Para scope estricto, usar IS_X_FOR_COMPANY.
    public static final String IS_OWNER =
            "@accountRoleChecker.hasCompanyRole(authentication, '" + OWNER + "')";

    public static final String IS_SUPERVISOR =
            "@accountRoleChecker.hasCompanyRole(authentication, '" + SUPERVISOR + "')";

    public static final String IS_PROFESSIONAL =
            "@accountRoleChecker.hasCompanyRole(authentication, '" + PROFESSIONAL + "')";

    public static final String IS_OWNER_OR_SUPERVISOR =
            "@accountRoleChecker.hasAnyCompanyRole(authentication, '" + OWNER + "', '" + SUPERVISOR + "')";

    public static final String IS_PROFESSIONAL_OR_OWNER =
            "@accountRoleChecker.hasAnyCompanyRole(authentication, '" + PROFESSIONAL + "', '" + OWNER + "')";

    public static final String IS_OWNER_OR_SUPERVISOR_OR_PROFESSIONAL =
            "@accountRoleChecker.hasAnyCompanyRole(authentication, '" + OWNER + "', '"
                    + SUPERVISOR + "', '" + PROFESSIONAL + "')";

    // ── Roles intra-empresa SCOPED por companyId (decisión CEO Bloque H #7) ───
    // Usar cuando el endpoint recibe companyId path/query/body (#companyId en SpEL).
    // Defense-in-depth contra tenant-confusion: aunque el filtro multi-tenant de JPA
    // esté bien, este check valida que el caller realmente sea OWNER de ESA empresa.
    public static final String IS_OWNER_FOR_COMPANY =
            "@accountRoleChecker.hasCompanyRoleFor(authentication, '" + OWNER + "', #companyId)";

    public static final String IS_SUPERVISOR_FOR_COMPANY =
            "@accountRoleChecker.hasCompanyRoleFor(authentication, '" + SUPERVISOR + "', #companyId)";

    public static final String IS_PROFESSIONAL_FOR_COMPANY =
            "@accountRoleChecker.hasCompanyRoleFor(authentication, '" + PROFESSIONAL + "', #companyId)";

    public static final String IS_OWNER_OR_SUPERVISOR_FOR_COMPANY =
            "@accountRoleChecker.hasAnyCompanyRoleFor(authentication, #companyId, '"
                    + OWNER + "', '" + SUPERVISOR + "')";

    public static final String IS_OWNER_OR_SUPERVISOR_OR_PROFESSIONAL_FOR_COMPANY =
            "@accountRoleChecker.hasAnyCompanyRoleFor(authentication, #companyId, '"
                    + OWNER + "', '" + SUPERVISOR + "', '" + PROFESSIONAL + "')";

    /**
     * D2-cont-2 Bloque 1 (2026-04-28): nueva constante para endpoints scoped que aceptan
     * PROFESSIONAL O OWNER de la company específica (calendar integration, briefings, etc).
     * Subset semántico de IS_OWNER_OR_SUPERVISOR_OR_PROFESSIONAL_FOR_COMPANY (excluye SUPERVISOR).
     */
    public static final String IS_PROFESSIONAL_OR_OWNER_FOR_COMPANY =
            "@accountRoleChecker.hasAnyCompanyRoleFor(authentication, #companyId, '"
                    + PROFESSIONAL + "', '" + OWNER + "')";
}
