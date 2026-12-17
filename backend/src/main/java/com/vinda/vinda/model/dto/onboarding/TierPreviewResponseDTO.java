package com.vinda.vinda.model.dto.onboarding;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

/**
 * Respuesta de POST /api/public/business-onboarding/tier-preview.
 *
 * <p>Retorna el tier deducido por el backend según el algoritmo canónico
 * (réplica exacta de computeTierLocally del frontend).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TierPreviewResponseDTO {

    /** Tier deducido: ESENCIAL | ASISTENTE | SECRETARIA | OFICINA. */
    private String tier;

    /**
     * Indica si la capacidad declarada supera el threshold Enterprise.
     * Q-D5-5=A: > 30 profesionales OR > 5 sucursales → enterprise=true.
     *
     * Nota: usa profesionales ORIGINAL (sin planeaCrecer) para el check Enterprise —
     * el negocio ya existe con esa capacidad real; el margen de crecimiento no es Enterprise.
     *
     * Nota serialización: @JsonProperty fuerza nombre 'isEnterprise' en JSON
     * para coincidir con el contrato del frontend (businessOnboardingAPI.js).
     */
    @JsonProperty("isEnterprise")
    private boolean enterprise;
}
