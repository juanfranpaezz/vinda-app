package com.vinda.vinda.model.dto.user;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request body for POST /api/auth/verify-email-code.
 *
 * Replaces the legacy GET /api/auth/verify-email?token=X link-based flow.
 * The user types a 6-digit code from their email into the verification screen.
 *
 * Bean Validation enforces:
 *  - email present and well-formed (rejects garbage before service is invoked)
 *  - code is exactly 6 digits (Service layer enforces it again as defense-in-depth)
 *
 * 2026-05-16: created as part of the 6-digit code migration.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class VerifyEmailCodeRequestDTO {

    @NotBlank(message = "El email es obligatorio")
    @Email(message = "El email no tiene un formato válido")
    private String email;

    @NotBlank(message = "El código es obligatorio")
    // Pattern \d{6}: rejects letters/spaces/dashes before reaching the service.
    // Why also re-check in service: defense-in-depth — Bean Validation can be bypassed if a
    // future caller invokes the service directly (e.g. another controller, scheduled task).
    @Pattern(regexp = "\\d{6}", message = "El código debe tener exactamente 6 dígitos")
    private String code;
}
