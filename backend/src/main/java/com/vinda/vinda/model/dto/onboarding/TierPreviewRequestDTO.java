package com.vinda.vinda.model.dto.onboarding;

import jakarta.validation.constraints.*;
import lombok.*;

import java.util.List;

/**
 * Payload de POST /api/public/business-onboarding/tier-preview.
 *
 * <p>No crea ningún recurso. Solo ejecuta el algoritmo de deducción de tier en el
 * backend y retorna el resultado. Usado como cross-check del cálculo local del
 * frontend (computeTierLocally en businessOnboardingAPI.js).
 *
 * <p>Si el backend está caído, el frontend usa su cálculo local como fallback
 * silente (sin error visible al usuario).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TierPreviewRequestDTO {

    @NotNull(message = "El número de sucursales es obligatorio")
    @Min(value = 1, message = "Debe tener al menos 1 sucursal")
    @Max(value = 9999, message = "Número de sucursales fuera de rango")
    private Integer sucursales;

    /**
     * Salas por sucursal. Vacío = asumir 1 sala (Q-D5-1=A).
     *
     * SEC-WIZARD-VALIDATION (2026-05-06): @Max(999) previene Integer.MAX_VALUE bypass.
     * Sin @Max, salasPorSucursal=[2147483647] fuerza maxSalas=MAX_VALUE en TierDeductionEngine
     * causando que todos los tiers fallen el check y se elija OFICINA (bypass de tier).
     * 999 es el threshold práctico del tier ENTERPRISE (sin límite definido, 999 > todos los caps).
     */
    private List<@Min(value = 1, message = "Cada sala debe ser al menos 1")
                  @Max(value = 999, message = "Número de salas fuera de rango (máximo 999)")
                  Integer> salasPorSucursal;

    @NotNull(message = "El número de profesionales es obligatorio")
    @Min(value = 1, message = "Debe tener al menos 1 profesional")
    @Max(value = 9999, message = "Número de profesionales fuera de rango")
    private Integer profesionales;

    /** E-16: suma 1 profesional al cálculo si el owner planea crecer este año. */
    private Boolean planeaCrecer;
}
