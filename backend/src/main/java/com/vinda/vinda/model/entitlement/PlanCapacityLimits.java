package com.vinda.vinda.model.entitlement;

import com.vinda.vinda.model.enums.SubscriptionPlan;

/**
 * Límites de capacidad asociados a un {@link SubscriptionPlan} (Pricing V4 Bloque A — 2026-04-27).
 *
 * <p>Single source of truth para el mapping plan → capacities. Consumido por
 * {@code EntitlementService} y opcional por wizard de onboarding (preview tier).
 *
 * <p>Mapping V1.0 (Bloque A CEO 2026-04-27):
 * <pre>
 * | Plan       | maxBranches | maxRoomsPerBranch | maxProfessionals | maxMonthlyAppointments |
 * |------------|-------------|-------------------|------------------|------------------------|
 * | ESENCIAL   |           1 |                 1 |                1 |                     50 |
 * | ASISTENTE  |           1 |                 3 |                3 |        Integer.MAX_VAL |
 * | SECRETARIA |           3 |                 5 |               10 |        Integer.MAX_VAL |
 * | OFICINA    | Integer.MAX |       Integer.MAX |      Integer.MAX |        Integer.MAX_VAL |
 * </pre>
 *
 * <p>{@link Integer#MAX_VALUE} = ilimitado (convención compartida con
 * {@code PlanLimitService.UNLIMITED}).
 *
 * @param maxBranches máximo de sucursales (Branch) — 1 para ESENCIAL/ASISTENTE
 * @param maxRoomsPerBranch máximo de salas (Room) por cada Branch
 * @param maxProfessionals máximo de profesionales activos en la empresa
 * @param maxMonthlyAppointments máximo de turnos por mes calendario (ESENCIAL=50, resto ∞)
 */
public record PlanCapacityLimits(
        int maxBranches,
        int maxRoomsPerBranch,
        int maxProfessionals,
        int maxMonthlyAppointments
) {

    /** Constante de "ilimitado" — alias de {@link Integer#MAX_VALUE} para legibilidad. */
    public static final int UNLIMITED = Integer.MAX_VALUE;

    /**
     * Construye los límites canónicos del plan según Bloque A CEO 2026-04-27.
     *
     * @param plan plan de suscripción (no-null)
     * @return record con los 4 límites poblados
     */
    public static PlanCapacityLimits forPlan(SubscriptionPlan plan) {
        return switch (plan) {
            // ESENCIAL: encaje exacto Laura (1 sucursal × 1 sala × 1 profe).
            case ESENCIAL   -> new PlanCapacityLimits(1, 1, 1, 50);
            // ASISTENTE: 1 sucursal pero hasta 3 salas y 3 profes (clínicas chicas).
            case ASISTENTE  -> new PlanCapacityLimits(1, 3, 3, UNLIMITED);
            // SECRETARIA: hasta 3 sucursales × 5 salas × 10 profes (multi-sede mediano).
            case SECRETARIA -> new PlanCapacityLimits(3, 5, 10, UNLIMITED);
            // OFICINA: ilimitado simbólico (UI muestra "ilimitado", banner Enterprise si excede §10).
            case OFICINA    -> new PlanCapacityLimits(UNLIMITED, UNLIMITED, UNLIMITED, UNLIMITED);
        };
    }

    /** Indica si el límite es ilimitado (alias semántico). */
    public boolean isBranchesUnlimited() { return maxBranches == UNLIMITED; }
    public boolean isRoomsPerBranchUnlimited() { return maxRoomsPerBranch == UNLIMITED; }
    public boolean isProfessionalsUnlimited() { return maxProfessionals == UNLIMITED; }
    public boolean isMonthlyAppointmentsUnlimited() { return maxMonthlyAppointments == UNLIMITED; }
}
