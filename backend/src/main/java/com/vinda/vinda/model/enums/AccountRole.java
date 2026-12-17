package com.vinda.vinda.model.enums;

/**
 * Rol global de la cuenta del usuario en el sistema VINDA.
 *
 * Solo dos valores: USER (default cuando alguien se registra) y ADMIN (staff VINDA,
 * por ejemplo vindaappteam@gmail.com). Reemplaza los antiguos valores CLIENT y
 * ADMINISTRATOR del enum {@link UserRole} (refactor 2026-04-27 — REFACTOR_ROLES_PLAN_2026-04-27).
 *
 * Los roles dentro de empresas (OWNER, SUPERVISOR, PROFESSIONAL) NO se modelan aquí —
 * viven en {@link com.vinda.vinda.model.entity.UserRoleAssignment} y se consultan via
 * {@link com.vinda.vinda.service.UserCompanyContextService} o el bean de seguridad
 * {@code AccountRoleChecker} para checks SpEL en @PreAuthorize.
 *
 * Decisión CEO (Bloque H): ADMIN y USER son disjuntos (no jerárquicos). NO hay bypass
 * automático ADMIN -> USER en Spring RoleHierarchy. La jerarquía intra-empresa
 * OWNER > SUPERVISOR > PROFESSIONAL vive solo en el service layer
 * (AccessControlServiceImpl).
 */
public enum AccountRole {
    /**
     * Usuario default cuando se registra. Sin privilegios globales especiales.
     * Cualquier USER puede convertirse en OWNER de una empresa via
     * /api/auth/owner/complete-setup, lo cual NO cambia su AccountRole — solo crea
     * un UserRoleAssignment(role=OWNER, companyId=...). Lo mismo aplica a
     * PROFESSIONAL y SUPERVISOR (asignados por el OWNER de su empresa).
     */
    USER,

    /**
     * Administrador global VINDA (staff). Bypass para endpoints /api/admin/**.
     * Promovido idempotentemente por AdminSeeder al detectar el email canonical
     * vindaappteam@gmail.com (decision CEO Bloque H #4).
     */
    ADMIN
}
