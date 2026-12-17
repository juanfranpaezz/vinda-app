package com.vinda.vinda.model.dto.onboarding;

import com.vinda.vinda.model.enums.SubscriptionPlan;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * DTO de salida del wizard step 3: tier deducido + precio mensual + precio anual + ahorro.
 * (Pricing V4 — D6.1 2026-04-28).
 *
 * <p>Producido por {@code TierDeductionService.deduceTier(CapacitiesDTO)} (Fase C).
 *
 * <p>Sobre {@link #enterpriseRecommended}: Decisión §9 #4 voto B — modal soft. Si la
 * capacidad del wizard excede el threshold (>30 profes / >5 sucursales), {@code recommendedPlan}
 * sigue siendo {@code OFICINA} (compra técnica) pero el flag {@code true} le dice al frontend
 * que muestre el banner "te recomendamos plan custom" con CTA "hablar con vos".
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlanRecommendationDTO {

    /** Plan deducido por el algoritmo (puede ser overrideado por el usuario en step 3). */
    private SubscriptionPlan recommendedPlan;

    /** Precio mensual ARS del plan recomendado. */
    private BigDecimal monthlyPriceArs;

    /** Precio anual ARS (12 meses con 20% off — Bloque I-A 2026-04-27). */
    private BigDecimal annualPriceArs;

    /** Ahorro absoluto eligiendo anual sobre 12 meses sueltos. */
    private BigDecimal annualSavingsArs;

    /**
     * Precio mensualizado bajo ciclo anual (anual / 12), para mostrar en UI:
     * "Asistente $23.920/mes (anual) — ahorrá $71.760".
     */
    private BigDecimal annualEffectiveMonthlyArs;

    /**
     * {@code true} si el tamaño del negocio excede el threshold Enterprise interno
     * (Decisión §9 #5 voto a: >30 profes O >5 sucursales). UI muestra banner soft
     * "te contactamos para plan custom" + CTA secundario.
     */
    private boolean enterpriseRecommended;
}
