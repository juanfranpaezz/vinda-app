package com.vinda.vinda.model.dto.plan;

import com.vinda.vinda.model.enums.SubscriptionPlan;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO público con capacidades cuantitativas de un plan (Pricing V4 — D6.1 2026-04-28).
 *
 * <p>Consumido por {@code GET /api/public/plans} (endpoint público para landing/wizard
 * — a crear en Fase F). Frontend lo usa en {@code ComparePlansModal} y la página de
 * pricing pública.
 *
 * <p>Convención: {@link Integer#MAX_VALUE} significa "ilimitado" (UI mapea a "∞").
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlanCapacityDTO {

    /** Plan al que corresponden estas capacidades. */
    private SubscriptionPlan plan;

    /** Display name castellanizado (Esencial / Asistente / Secretaria / Oficina). */
    private String displayName;

    /** Máximo de sucursales. */
    private int maxBranches;

    /** Máximo de salas por sucursal. */
    private int maxRoomsPerBranch;

    /** Máximo de profesionales activos. */
    private int maxProfessionals;

    /** Máximo de turnos por mes calendario. */
    private int maxMonthlyAppointments;
}
