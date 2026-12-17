package com.vinda.vinda.model.dto.consumer;

import com.vinda.vinda.model.enums.ConsentAction;
import com.vinda.vinda.model.enums.ConsentChannel;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO para crear un ConsentRecord (endpoint C.3.a).
 *
 * D-SEC-3: Solo el consumer puede crear ConsentRecords.
 * @PreAuthorize("hasRole('CLIENT') and @consentSecurity.isOwnLink(#linkId, authentication)")
 *
 * El field recordedByUserId NO está en este DTO — el service lo establece
 * automáticamente desde el JWT subject (previene impersonation).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateConsentDTO {

    /**
     * Tipo de acción: GRANT | REVOKE | UPDATE.
     */
    @NotNull(message = "action is required")
    private ConsentAction action;

    /**
     * Canal a través del cual se registra el consentimiento.
     */
    @NotNull(message = "channel is required")
    private ConsentChannel channel;

    /**
     * Versión de Privacy Policy vigente (ej: "v1.0").
     */
    @NotNull(message = "consentVersion is required")
    private String consentVersion;

    /**
     * Tipo de permiso afectado (opcional para action=GRANT inicial con "ALL_DEFAULTS").
     * Valores: "ALL_DEFAULTS" | "DIRECT_BOOKING" | "AI_PROPOSE" | "CANCEL" | ...
     */
    private String permissionType;
}
