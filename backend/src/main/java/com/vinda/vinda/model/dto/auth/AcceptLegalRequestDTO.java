package com.vinda.vinda.model.dto.auth;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request body for POST /api/auth/accept-legal.
 *
 * Used when an existing user is presented with the LegalReacceptModal (412 flow)
 * and re-accepts the current ToS and Privacy Policy versions.
 *
 * Ley 25.326 Art 5.2: versioned acceptance ensures future ToS changes require
 * explicit re-consent rather than silently assuming consent on continued use.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AcceptLegalRequestDTO {

    /**
     * Current Terms of Service version the user is accepting.
     * Must match or exceed the CURRENT_TOS_VERSION constant in TermsOfService.jsx.
     */
    @NotNull(message = "Versión de Términos y Condiciones es obligatoria")
    @Min(value = 1, message = "Versión de Términos inválida")
    private Integer tosVersion;

    /**
     * Current Privacy Policy version the user is accepting.
     * Must match or exceed the CURRENT_PRIVACY_VERSION constant in PrivacyPolicy.jsx.
     */
    @NotNull(message = "Versión de Política de Privacidad es obligatoria")
    @Min(value = 1, message = "Versión de Política de Privacidad inválida")
    private Integer privacyVersion;
}
