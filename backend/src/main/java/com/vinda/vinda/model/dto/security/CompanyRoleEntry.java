package com.vinda.vinda.model.dto.security;

/**
 * Entry serializable usado en el JWT claim {@code companies[]} y en
 * {@link com.vinda.vinda.model.dto.user.LoginResponseDTO#getCompanies()}.
 *
 * Refactor 2026-04-27 (REFACTOR_ROLES_PLAN_2026-04-27 Fase 4): representa el role
 * intra-empresa del usuario para una company concreta. El JWT lleva un array de
 * estos entries para que el frontend pueda decidir permisos sin extra round-trips.
 *
 * El {@code role} se almacena como String (no como UserRole enum) para evitar
 * acoplamiento del JWT con cambios futuros del enum, y porque al deserializar el JWT
 * desde Jackson lo recibimos como String/Map plano. Los valores válidos son
 * {@code "OWNER"}, {@code "SUPERVISOR"}, {@code "PROFESSIONAL"}.
 *
 * Implementado como record (Java 17) — inmutable, equals/hashCode/toString automáticos,
 * y constructor canónico jugoso para Jackson sin extra config.
 */
public record CompanyRoleEntry(Long companyId, String role) {

    /**
     * Constructor con validación básica (no nulls). Útil para fallar rápido si un
     * caller crea un entry mal formado en código nuestro; el deserializer de Jackson
     * tira su propio error si falta un campo.
     */
    public CompanyRoleEntry {
        if (companyId == null) {
            throw new IllegalArgumentException("companyId no puede ser null en CompanyRoleEntry");
        }
        if (role == null || role.isBlank()) {
            throw new IllegalArgumentException("role no puede ser null/vacío en CompanyRoleEntry");
        }
    }
}
