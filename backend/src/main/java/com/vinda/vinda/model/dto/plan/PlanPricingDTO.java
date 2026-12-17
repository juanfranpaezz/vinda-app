package com.vinda.vinda.model.dto.plan;

import com.vinda.vinda.model.enums.SubscriptionPlan;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * DTO público con precios de un plan en ambos ciclos (Pricing V4 — D6.1 2026-04-28).
 *
 * <p>Consumido por {@code GET /api/public/plans} (endpoint público a crear en Fase F).
 * Frontend lo usa en {@code PlanResultStep}, {@code ComparePlansModal}, página de pricing.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlanPricingDTO {

    /** Plan al que corresponden estos precios. */
    private SubscriptionPlan plan;

    /** Precio mensual ARS (cobro recurrente mensual). */
    private BigDecimal monthlyPriceArs;

    /** Precio total anual ARS (12 meses con 20% off — Bloque I-A 2026-04-27). */
    private BigDecimal annualPriceArs;

    /** Mensualizado bajo ciclo anual (anual / 12) — útil para UI "anual mensualizado". */
    private BigDecimal annualEffectiveMonthlyArs;

    /** Ahorro absoluto al elegir anual vs 12 meses sueltos. */
    private BigDecimal annualSavingsArs;
}
