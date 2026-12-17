package com.vinda.vinda.model.dto.user;

import com.vinda.vinda.model.dto.security.CompanyRoleEntry;
import com.vinda.vinda.model.enums.AccountRole;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Respuesta del endpoint de login.
 *
 * Refactor 2026-04-27 (REFACTOR_ROLES_PLAN_2026-04-27 Fase 4): el campo {@code role}
 * fue reemplazado por {@code accountRole} ({@link AccountRole} USER/ADMIN) y se agregó
 * {@code companies} ({@code List<CompanyRoleEntry>}) que enumera los roles intra-empresa
 * del usuario para que el frontend resuelva permisos sin extra round-trips.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LoginResponseDTO {
    private String token;
    private String refreshToken;
    private String email;

    /** Rol global de la cuenta: USER (default) o ADMIN (staff VINDA). */
    private AccountRole accountRole;

    /** Roles intra-empresa del usuario. Vacío si no participa en ninguna empresa. */
    @Builder.Default
    private List<CompanyRoleEntry> companies = List.of();

    private Long userId;
    private Long profileId; // ClientProfile ID (todos los usuarios tienen ClientProfile)
    private String firstName;
    private String lastName;
    // fullName: convenience field = firstName + " " + lastName (trimmed); avoids client-side concatenation
    private String fullName;
    private String error; // Mensaje de error opcional

    /**
     * First-login routing hint (2026-04-25, unified register).
     *
     * Computed by AuthenticationFacade when this is the user's first authenticated
     * session post email/OTP verification. Frontend uses it to skip the manual
     * "where do I go?" decision after signup. Null on subsequent logins.
     *
     * Possible values:
     *   /owner/checkout?plan={INTENDED_PLAN}  — OWNER intent + plan pre-selected
     *   /owner/setup-company?trial=30d        — OWNER intent without plan ("aún no decido")
     *   /consumer/home                        — CONSUMER intent (default consumer landing)
     */
    private String redirectAfterLogin;
}
