package com.vinda.vinda.model.dto.professional;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * DTO de estado del OAuth de MercadoPago de un profesional.
 *
 * Expuesto al owner en:
 *   GET /api/owner/companies/{companyId}/professionals/{professionalId}/mp-oauth/status
 *
 * No incluye tokens ni datos sensibles — solo estado visible al owner.
 * (LF-6 2026-04-28)
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProfessionalMpOAuthStatusDTO {

    /** ID del profesional. */
    private Long professionalId;

    /**
     * TRUE si el profesional tiene OAuth de MP activo (mpAccessToken no nulo).
     * FALSE = Camino A fallback (el owner recibe todo el dinero).
     */
    private boolean mpConnected;

    /**
     * TRUE si el split marketplace está activo para este profesional.
     * Requiere mpConnected=true AND Company.marketplaceSplitEnabled=true (o flag global).
     */
    private boolean marketplaceSplitActive;

    /**
     * ID de usuario en MercadoPago del profesional (collector_id).
     * NULL si mpConnected=false.
     */
    private String mpUserId;

    /**
     * Label descriptivo del alias (e.g. "barbie.psi").
     * Puramente informativo — no es el alias CBU real.
     * NULL si el owner no lo configuró.
     */
    private String payoutAliasLabel;

    /**
     * Timestamp de expiración del access token MP del profesional.
     * NULL si mpConnected=false o el token no tiene fecha de expiración.
     * ProfessionalOAuthTokenRefreshScheduler renueva tokens 30d antes de esta fecha.
     */
    private LocalDateTime mpTokenExpiresAt;
}
