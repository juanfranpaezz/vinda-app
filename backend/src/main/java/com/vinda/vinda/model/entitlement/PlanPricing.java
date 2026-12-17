package com.vinda.vinda.model.entitlement;

import com.vinda.vinda.model.enums.BillingCycle;
import com.vinda.vinda.model.enums.SubscriptionPlan;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Precios canónicos del Pricing V4 (Bloque A + I CEO 2026-04-27).
 *
 * <p>Single source of truth: {@code MpPreapprovalServiceImpl.priceForPlan()} debe leer
 * de acá en lugar de hardcodear valores. Frontend público también consume vía
 * {@code GET /api/public/plans} (endpoint a crear en Fase F).
 *
 * <p>Mensual ARS por plan:
 * <pre>
 * | Plan       | Mensual    | Anual (20% off) | Anual mensualizado |
 * |------------|-----------:|----------------:|-------------------:|
 * | ESENCIAL   |   $9.900   |        $95.040  |          $7.920    |
 * | ASISTENTE  |  $29.900   |       $287.040  |         $23.920    |
 * | SECRETARIA |  $59.900   |       $575.040  |         $47.920    |
 * | OFICINA    |  $99.900   |       $959.040  |         $79.920    |
 * </pre>
 *
 * <p>Anual = mensual × 12 × (1 - 0.20). Se cobra de una sola vez al inicio del ciclo.
 *
 * @param monthlyPriceArs precio mensual en ARS (entero, sin decimales — pesos completos)
 */
public record PlanPricing(int monthlyPriceArs) {

    /** Discount aplicado al ciclo anual (Bloque I-A 2026-04-27). */
    public static final BigDecimal ANNUAL_DISCOUNT = new BigDecimal("0.20");

    /** Construye los precios canónicos del plan (Bloque A 2026-04-27). */
    public static PlanPricing forPlan(SubscriptionPlan plan) {
        return switch (plan) {
            case ESENCIAL   -> new PlanPricing(9_900);
            case ASISTENTE  -> new PlanPricing(29_900);
            case SECRETARIA -> new PlanPricing(59_900);
            case OFICINA    -> new PlanPricing(99_900);
        };
    }

    /**
     * Precio total a cobrar al inicio del ciclo (mensual = mismo, anual = 12 meses con 20% off).
     *
     * @param cycle ciclo de facturación
     * @return precio en ARS (BigDecimal sin decimales)
     */
    public BigDecimal totalForCycle(BillingCycle cycle) {
        BigDecimal monthly = BigDecimal.valueOf(monthlyPriceArs);
        return switch (cycle) {
            case MONTHLY -> monthly;
            case ANNUAL -> monthly.multiply(BigDecimal.valueOf(12))
                    .multiply(BigDecimal.ONE.subtract(ANNUAL_DISCOUNT))
                    .setScale(0, RoundingMode.HALF_UP);
        };
    }

    /**
     * Precio efectivo MENSUALIZADO bajo el ciclo (anual mensualizado = anual / 12).
     * Útil para mostrar "$23.920/mes (anual)" vs "$29.900/mes (mensual)" en UI.
     */
    public BigDecimal effectiveMonthlyForCycle(BillingCycle cycle) {
        return switch (cycle) {
            case MONTHLY -> BigDecimal.valueOf(monthlyPriceArs);
            case ANNUAL -> totalForCycle(BillingCycle.ANNUAL)
                    .divide(BigDecimal.valueOf(12), 0, RoundingMode.HALF_UP);
        };
    }

    /**
     * Ahorro absoluto al elegir anual vs pagar 12 meses sueltos.
     * Útil para "Ahorrá $X eligiendo anual" en UI.
     */
    public BigDecimal annualSavings() {
        BigDecimal twelveMonthsOfMonthly = BigDecimal.valueOf(monthlyPriceArs).multiply(BigDecimal.valueOf(12));
        return twelveMonthsOfMonthly.subtract(totalForCycle(BillingCycle.ANNUAL));
    }
}
