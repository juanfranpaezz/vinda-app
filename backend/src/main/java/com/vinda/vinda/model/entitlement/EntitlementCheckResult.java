package com.vinda.vinda.model.entitlement;

/**
 * Resultado de un check de entitlement. Pure value, sin side effects.
 *
 * <p>Se usa para gating en endpoints/UI: si {@code allowed=false}, el caller
 * debe abortar con {@code BadRequestException} (cuando aplica) o deshabilitar
 * el botón en frontend mostrando {@code reasonIfDenied}.
 *
 * @param allowed si la operación es permitida bajo el plan actual
 * @param currentUsage uso actual contado en DB (0 si la operación no aplica conteo, ej. features cualitativas)
 * @param limit límite máximo según plan; {@link PlanCapacityLimits#UNLIMITED} si ilimitado
 * @param reasonIfDenied mensaje en español listo-para-UI; {@code null} cuando {@code allowed=true}
 */
public record EntitlementCheckResult(
        boolean allowed,
        int currentUsage,
        int limit,
        String reasonIfDenied
) {

    /** Helper: resultado allow-all para features cualitativas en V1.0 (Variante A). */
    public static EntitlementCheckResult allowedUnlimited() {
        return new EntitlementCheckResult(true, 0, PlanCapacityLimits.UNLIMITED, null);
    }

    /** Helper: resultado allow con conteos reales (capacity check pasó). */
    public static EntitlementCheckResult allowedWithUsage(int currentUsage, int limit) {
        return new EntitlementCheckResult(true, currentUsage, limit, null);
    }

    /** Helper: resultado denied con mensaje en español. */
    public static EntitlementCheckResult denied(int currentUsage, int limit, String reasonInSpanish) {
        return new EntitlementCheckResult(false, currentUsage, limit, reasonInSpanish);
    }
}
