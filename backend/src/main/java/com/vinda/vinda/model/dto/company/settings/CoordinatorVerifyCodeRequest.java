package com.vinda.vinda.model.dto.company.settings;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * Request del POST verify-code. Solo el código de 6 dígitos (numérico).
 * El service resuelve el token activo por companyId (path) — no hace falta tokenId.
 */
public record CoordinatorVerifyCodeRequest(

        @NotBlank(message = "Ingresá el código de 6 dígitos")
        @Pattern(regexp = "^[0-9]{6}$",
                message = "El código debe ser exactamente 6 dígitos numéricos")
        String code
) {}
