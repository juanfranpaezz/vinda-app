package com.vinda.vinda.model.dto.professional;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO de estado del PayPal del profesional. Análogo a {@link ProfessionalMpOAuthStatusDTO}.
 *
 * <p>Diferencias vs MP:
 * <ul>
 *   <li>NO hay {@code mpUserId} equivalente al inicio: PayPal merchant_id se captura trust-on-first-use
 *       al primer webhook (igual que en la empresa).</li>
 *   <li>{@code clientIdMasked} expuesto en lugar del token: el clientId es público pero ofuscado por UX.</li>
 *   <li>NO hay {@code tokenExpiresAt}: PayPal client_credentials genera token por llamada (no persistido).</li>
 * </ul>
 *
 * LF-7 (2026-05-16, Q3=B).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProfessionalPaypalStatusDTO {
    /** Profesional al que pertenece el estado. */
    private Long professionalId;

    /** TRUE si tiene clientId + secret cargados (independiente de si fueron validados). */
    private boolean paypalConfigured;

    /** TRUE si el split está activo (paypalSplitActive=true). */
    private boolean paypalSplitActive;

    /** Modo declarado: LIVE o SANDBOX. */
    private String mode;

    /** clientId ofuscado (primeros 4 + "..." + últimos 3). Null si no configurado. */
    private String clientIdMasked;

    /** merchant_id de PayPal — null hasta que llegue el primer webhook. */
    private String merchantId;

    /** Label informativo del profesional (ej "barbie@gmail.com"). */
    private String payoutAliasLabel;
}
