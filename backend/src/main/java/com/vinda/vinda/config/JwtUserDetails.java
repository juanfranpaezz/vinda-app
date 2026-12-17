package com.vinda.vinda.config;

import com.vinda.vinda.model.dto.security.CompanyRoleEntry;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Detalles del usuario autenticado almacenados en {@code Authentication.details}.
 *
 * Refactor 2026-04-27 (REFACTOR_ROLES_PLAN_2026-04-27 Fase 4): el campo {@code role}
 * (single string con UserRole.X) fue reemplazado por {@code accountRole} (USER/ADMIN)
 * + {@code companies[]} (List<CompanyRoleEntry> de roles intra-empresa).
 *
 * Usado por {@code AccountRoleChecker} (bean SpEL para @PreAuthorize) para chequear
 * permisos sin extra DB query — todo viaja en el JWT.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class JwtUserDetails {
    private Long userId;
    private Long profileId;
    /** USER o ADMIN — rol global. */
    private String accountRole;
    /** Roles intra-empresa del usuario. Vacío si no participa en ninguna empresa. */
    private List<CompanyRoleEntry> companies;
}
