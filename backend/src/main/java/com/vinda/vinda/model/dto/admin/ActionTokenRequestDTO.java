package com.vinda.vinda.model.dto.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request body for POST /api/admin/action-token/request.
 *
 * The admin supplies their current password for re-authentication.
 * Password is verified against the BCrypt hash in UserAccount.passwordHash
 * and never persisted or logged.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ActionTokenRequestDTO {

    /** The action the admin intends to perform (e.g. "SUSPEND_COMPANY", "TOGGLE_USER_ACTIVE"). */
    @NotBlank(message = "La acción es requerida")
    @Size(max = 80, message = "El nombre de acción no puede superar 80 caracteres")
    private String action;

    /**
     * Admin's current password for re-authentication step-up.
     * Not logged anywhere — cleared from heap after BCrypt.matches().
     */
    @NotBlank(message = "La contraseña es requerida para confirmar la acción")
    @Size(max = 128, message = "Contraseña inválida")
    private String password;
}
