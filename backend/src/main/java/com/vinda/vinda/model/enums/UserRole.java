package com.vinda.vinda.model.enums;

/**
 * Roles dentro de una empresa (modelados en UserRoleAssignment).
 *
 * Refactor 2026-04-27 (REFACTOR_ROLES_PLAN_2026-04-27): se eliminaron los valores
 * CLIENT y ADMINISTRATOR. El rol global de cuenta vive ahora en {@link AccountRole}
 * (USER/ADMIN). Este enum mantiene su nombre histórico {@code UserRole} para minimizar
 * el blast radius del refactor en filenames/imports; el nombre semánticamente correcto
 * sería {@code CompanyRole}, renombrado a futuro si conviene.
 *
 * Una persona (UserAccount con AccountRole=USER) puede tener N UserRoleAssignment en
 * N empresas distintas, p.ej. OWNER de Empresa A y PROFESSIONAL en Empresa B.
 *
 * Jerarquía intra-empresa: OWNER > SUPERVISOR > PROFESSIONAL. Vive en el service layer
 * (AccessControlServiceImpl), NO en Spring RoleHierarchy.
 */
public enum UserRole {
    /**
     * Dueño de empresa.
     * Asignado al crear la empresa via /api/auth/owner/complete-setup.
     * Puede gestionar branches, profesionales, billing, agenda, etc.
     */
    OWNER,

    /**
     * Supervisor de empresa.
     * Puede ver y gestionar turnos pero no crear/editar sucursales ni billing.
     */
    SUPERVISOR,

    /**
     * Profesional en una empresa.
     * Puede gestionar su agenda y atender clientes.
     */
    PROFESSIONAL
}
