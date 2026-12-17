package com.vinda.vinda.model.dto.onboarding;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * DTO de entrada del wizard de pricing V4 (Pricing V4 — D6.1 2026-04-28).
 *
 * <p>Capacidades declared por el owner en el step 2 del wizard. Sirve para:
 * <ul>
 *   <li>Calcular tier deducido ({@code TierDeductionService.deduceTier} — Fase C).</li>
 *   <li>Persistir como {@code Company.*AtSignup} para análisis post-launch.</li>
 * </ul>
 *
 * <p>Reglas (UX wizard 5.10 + 5.9):
 * <ul>
 *   <li>{@code profesionales}: TOTAL único del negocio, NO multiplicar por sucursales.</li>
 *   <li>{@code salasPorSucursal}: array con una entrada por sucursal. El plan se ajusta a
 *       {@code MAX(salasPorSucursal)} (la sucursal más cargada).</li>
 *   <li>Mínimos: 1 sucursal, 1 sala por sucursal, 1 profesional. (Decisión §9 #1 voto a:
 *       1 sucursal virtual cubre el caso "atiende online".)</li>
 * </ul>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CapacitiesDTO {

    /** Cantidad de sucursales del negocio. Mínimo 1, máximo 9999 (anti-abuso). */
    @NotNull(message = "La cantidad de sucursales es requerida")
    @Min(value = 1, message = "Tenés que tener al menos 1 sucursal (puede ser virtual si atendés online)")
    @Max(value = 9999, message = "Máximo 9999 sucursales permitidas")
    private Integer sucursales;

    /**
     * Salas por cada sucursal (array del mismo tamaño que {@link #sucursales}).
     * Cada entrada >= 1, <= 9999 (anti-abuso).
     */
    @NotNull(message = "El detalle de salas por sucursal es requerido")
    @Size(min = 1, message = "Tenés que indicar al menos una sucursal")
    private List<@NotNull @Min(value = 1, message = "Cada sucursal necesita al menos 1 sala (puede ser virtual)") @Max(value = 9999, message = "Máximo 9999 salas permitidas") Integer> salasPorSucursal;

    /** Cantidad TOTAL de profesionales del negocio (no per-sucursal). Mínimo 1, máximo 9999 (anti-abuso). */
    @NotNull(message = "La cantidad de profesionales es requerida")
    @Min(value = 1, message = "Tenés que tener al menos 1 profesional")
    @Max(value = 9999, message = "Máximo 9999 profesionales permitidas")
    private Integer profesionales;

    /**
     * Helper: máximo de salas en una sola sucursal (peor caso).
     * Se usa para deducir el tier (UX wizard 5.9).
     *
     * @return max salas, o 1 si la lista está vacía/null (defensivo)
     */
    public int maxSalasInAnyBranch() {
        if (salasPorSucursal == null || salasPorSucursal.isEmpty()) return 1;
        return salasPorSucursal.stream().filter(java.util.Objects::nonNull).mapToInt(Integer::intValue).max().orElse(1);
    }
}
