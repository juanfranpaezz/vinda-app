package com.vinda.vinda.model.entitlement;

import com.vinda.vinda.model.enums.BillingCycle;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.*;

/**
 * Unit tests para {@link PlanPricing} (Pricing V4 — D6.1 2026-04-28).
 *
 * <p>Verifica:
 * <ul>
 *   <li>Mapping precio mensual canónico per plan (Bloque A 2026-04-27).</li>
 *   <li>Cálculo anual con 20% off (Bloque I-A 2026-04-27).</li>
 *   <li>Mensualizado anual + ahorro absoluto.</li>
 * </ul>
 */
@DisplayName("PlanPricing — mapping + cálculo cycle")
class PlanPricingTest {

    @Test
    @DisplayName("ESENCIAL: $9.900/mes")
    void esencial_monthly() {
        assertThat(PlanPricing.forPlan(SubscriptionPlan.ESENCIAL).monthlyPriceArs()).isEqualTo(9_900);
    }

    @Test
    @DisplayName("ASISTENTE: $29.900/mes")
    void asistente_monthly() {
        assertThat(PlanPricing.forPlan(SubscriptionPlan.ASISTENTE).monthlyPriceArs()).isEqualTo(29_900);
    }

    @Test
    @DisplayName("SECRETARIA: $59.900/mes")
    void secretaria_monthly() {
        assertThat(PlanPricing.forPlan(SubscriptionPlan.SECRETARIA).monthlyPriceArs()).isEqualTo(59_900);
    }

    @Test
    @DisplayName("OFICINA: $99.900/mes")
    void oficina_monthly() {
        assertThat(PlanPricing.forPlan(SubscriptionPlan.OFICINA).monthlyPriceArs()).isEqualTo(99_900);
    }

    @Test
    @DisplayName("totalForCycle MONTHLY = monthly")
    void totalMonthly_equalsMonthly() {
        PlanPricing p = PlanPricing.forPlan(SubscriptionPlan.ASISTENTE);
        assertThat(p.totalForCycle(BillingCycle.MONTHLY)).isEqualByComparingTo(BigDecimal.valueOf(29_900));
    }

    @Test
    @DisplayName("totalForCycle ANNUAL = monthly × 12 × 0.80 (20% off)")
    void totalAnnual_appliesDiscount() {
        // ESENCIAL: 9900 * 12 = 118800 → * 0.80 = 95040
        PlanPricing esencial = PlanPricing.forPlan(SubscriptionPlan.ESENCIAL);
        assertThat(esencial.totalForCycle(BillingCycle.ANNUAL))
                .isEqualByComparingTo(BigDecimal.valueOf(95_040));

        // ASISTENTE: 29900 * 12 = 358800 → * 0.80 = 287040
        PlanPricing asistente = PlanPricing.forPlan(SubscriptionPlan.ASISTENTE);
        assertThat(asistente.totalForCycle(BillingCycle.ANNUAL))
                .isEqualByComparingTo(BigDecimal.valueOf(287_040));

        // SECRETARIA: 59900 * 12 = 718800 → * 0.80 = 575040
        PlanPricing secretaria = PlanPricing.forPlan(SubscriptionPlan.SECRETARIA);
        assertThat(secretaria.totalForCycle(BillingCycle.ANNUAL))
                .isEqualByComparingTo(BigDecimal.valueOf(575_040));

        // OFICINA: 99900 * 12 = 1198800 → * 0.80 = 959040
        PlanPricing oficina = PlanPricing.forPlan(SubscriptionPlan.OFICINA);
        assertThat(oficina.totalForCycle(BillingCycle.ANNUAL))
                .isEqualByComparingTo(BigDecimal.valueOf(959_040));
    }

    @Test
    @DisplayName("effectiveMonthlyForCycle ANNUAL = anual / 12 (mensualizado)")
    void effectiveMonthlyAnnual() {
        // ASISTENTE: 287040 / 12 = 23920
        PlanPricing asistente = PlanPricing.forPlan(SubscriptionPlan.ASISTENTE);
        assertThat(asistente.effectiveMonthlyForCycle(BillingCycle.ANNUAL))
                .isEqualByComparingTo(BigDecimal.valueOf(23_920));
    }

    @Test
    @DisplayName("annualSavings = (12 × monthly) - annualTotal")
    void annualSavings() {
        // ASISTENTE: 358800 - 287040 = 71760
        PlanPricing asistente = PlanPricing.forPlan(SubscriptionPlan.ASISTENTE);
        assertThat(asistente.annualSavings()).isEqualByComparingTo(BigDecimal.valueOf(71_760));
    }
}
