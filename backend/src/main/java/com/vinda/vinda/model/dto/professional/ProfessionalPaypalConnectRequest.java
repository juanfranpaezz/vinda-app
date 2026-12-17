package com.vinda.vinda.model.dto.professional;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Payload del endpoint de conexión PayPal del profesional.
 *
 * <p>Análogo al modelo "self-serve pegar credenciales" que ya usa la empresa, pero a nivel profesional.
 * El owner copia clientId + clientSecret del panel PayPal Developer del profesional y los pega aquí.
 *
 * <p>NO hay OAuth: PayPal Connect requiere certificación de la app (V1.5+).
 *
 * LF-7 (2026-05-16, Q3=B).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProfessionalPaypalConnectRequest {

    @NotBlank(message = "El Client ID es obligatorio")
    @Size(min = 60, max = 200, message = "El Client ID debe tener entre 60 y 200 caracteres")
    private String paypalClientId;

    @NotBlank(message = "El Client Secret es obligatorio")
    @Size(min = 60, max = 200, message = "El Client Secret debe tener entre 60 y 200 caracteres")
    private String paypalClientSecret;

    /**
     * Modo PayPal: LIVE o SANDBOX. Default LIVE si no se envía.
     */
    @Pattern(regexp = "^(LIVE|SANDBOX)?$", message = "El modo debe ser LIVE o SANDBOX")
    private String paypalMode;

    /**
     * Label informativo opcional (ej "barbie@gmail.com"). Máx 100 chars.
     */
    @Size(max = 100, message = "El alias no puede superar 100 caracteres")
    private String payoutAliasLabel;
}
