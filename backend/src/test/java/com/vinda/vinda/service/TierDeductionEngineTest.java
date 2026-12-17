package com.vinda.vinda.service;

import com.vinda.vinda.model.enums.SubscriptionPlan;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.*;

/**
 * Unit tests para {@link TierDeductionEngine}.
 *
 * Cubre los 4 tiers normales, el edge Enterprise, el flag planeaCrecer (E-16),
 * la asimetría de salas (E-10), validación defensiva de entradas inválidas,
 * y el parseo de plan string.
 *
 * Replica exacta del algoritmo en businessOnboardingAPI.js computeTierLocally.
 */
@DisplayName("TierDeductionEngine — algoritmo de deducción tier")
class TierDeductionEngineTest {

    private final TierDeductionEngine engine = new TierDeductionEngine();

    // ── Tests de los 4 tiers ──────────────────────────────────────────────────

    @Test
    @DisplayName("1 sucursal, 1 sala, 1 profesional → ESENCIAL")
    void deducesEsencial() {
        TierDeductionEngine.TierResult result = engine.computeTier(1, List.of(1), 1, false);
        assertThat(result.plan()).isEqualTo(SubscriptionPlan.ESENCIAL);
        assertThat(result.isEnterprise()).isFalse();
    }

    @Test
    @DisplayName("1 sucursal, 2 salas, 2 profesionales → ASISTENTE")
    void deducesAsistente() {
        TierDeductionEngine.TierResult result = engine.computeTier(1, List.of(2), 2, false);
        assertThat(result.plan()).isEqualTo(SubscriptionPlan.ASISTENTE);
        assertThat(result.isEnterprise()).isFalse();
    }

    @Test
    @DisplayName("1 sucursal, 3 salas, 3 profesionales → ASISTENTE (techo exacto)")
    void deducesAsistenteAtCap() {
        TierDeductionEngine.TierResult result = engine.computeTier(1, List.of(3), 3, false);
        assertThat(result.plan()).isEqualTo(SubscriptionPlan.ASISTENTE);
    }

    @Test
    @DisplayName("2 sucursales, 4 salas, 5 profesionales → SECRETARIA")
    void deducesSecretaria() {
        TierDeductionEngine.TierResult result = engine.computeTier(2, List.of(4, 3), 5, false);
        assertThat(result.plan()).isEqualTo(SubscriptionPlan.SECRETARIA);
        assertThat(result.isEnterprise()).isFalse();
    }

    @Test
    @DisplayName("3 sucursales, 5 salas, 10 profesionales → SECRETARIA (techo exacto)")
    void deducesSecretariaAtCap() {
        TierDeductionEngine.TierResult result = engine.computeTier(3, List.of(5, 5, 5), 10, false);
        assertThat(result.plan()).isEqualTo(SubscriptionPlan.SECRETARIA);
    }

    @Test
    @DisplayName("1 sucursal, 1 sala, 11 profesionales → OFICINA (supera SECRETARIA)")
    void deducesOficina() {
        TierDeductionEngine.TierResult result = engine.computeTier(1, List.of(1), 11, false);
        assertThat(result.plan()).isEqualTo(SubscriptionPlan.OFICINA);
    }

    // ── Enterprise threshold Q-D5-5=A ─────────────────────────────────────────

    @Test
    @DisplayName("> 5 sucursales → OFICINA + isEnterprise=true")
    void enterpriseByBranches() {
        TierDeductionEngine.TierResult result = engine.computeTier(6, List.of(1, 1, 1, 1, 1, 1), 1, false);
        assertThat(result.plan()).isEqualTo(SubscriptionPlan.OFICINA);
        assertThat(result.isEnterprise()).isTrue();
    }

    @Test
    @DisplayName("> 30 profesionales → isEnterprise=true (Q-D5-5=A)")
    void enterpriseByProfessionals() {
        TierDeductionEngine.TierResult result = engine.computeTier(1, List.of(1), 31, false);
        assertThat(result.plan()).isEqualTo(SubscriptionPlan.OFICINA);
        assertThat(result.isEnterprise()).isTrue();
    }

    @Test
    @DisplayName("exactamente 30 profesionales y 5 sucursales → NO es Enterprise")
    void notEnterpriseAtThreshold() {
        // Q-D5-5=A: > 30, no >= 30. El techo es estricto.
        TierDeductionEngine.TierResult result = engine.computeTier(5, List.of(1), 30, false);
        assertThat(result.isEnterprise()).isFalse();
    }

    // ── E-16: planeaCrecer ────────────────────────────────────────────────────

    @Test
    @DisplayName("planeaCrecer=true: 3 profes evalúa como 4 → empuja a SECRETARIA")
    void planeaCrecer_pushesToNextTier() {
        // ASISTENTE max = 3 profes. Con planeaCrecer se evalúa como 4 → SECRETARIA.
        TierDeductionEngine.TierResult result = engine.computeTier(1, List.of(1), 3, true);
        assertThat(result.plan()).isEqualTo(SubscriptionPlan.SECRETARIA);
    }

    @Test
    @DisplayName("planeaCrecer=true: Enterprise threshold usa profesionales ORIGINAL (no +1)")
    void planeaCrecer_enterpriseUsesOriginalCount() {
        // 30 profes + planeaCrecer → efectivo=31 pero Enterprise check usa 30 (ORIGINAL).
        // 30 <= ENTERPRISE_MAX_PROFESSIONALS (30) → isEnterprise=false.
        TierDeductionEngine.TierResult result = engine.computeTier(1, List.of(1), 30, true);
        assertThat(result.isEnterprise()).isFalse();
        // El plan sí sube: efectiveProfes=31 → OFICINA (supera SECRETARIA max=10).
        assertThat(result.plan()).isEqualTo(SubscriptionPlan.OFICINA);
    }

    // ── E-10: asimetría salas ─────────────────────────────────────────────────

    @Test
    @DisplayName("salas asimétricas [4,3] → usa max=4 para el cálculo")
    void asymmetricRooms_usesMax() {
        // ASISTENTE tiene maxRoomsPerBranch=3. Con max=4, necesita SECRETARIA.
        TierDeductionEngine.TierResult result = engine.computeTier(1, List.of(4, 3), 1, false);
        assertThat(result.plan()).isEqualTo(SubscriptionPlan.SECRETARIA);
    }

    @Test
    @DisplayName("lista salas vacía → asume 1 sala por sucursal (Q-D5-1=A)")
    void emptySalasList_assumesOneSala() {
        TierDeductionEngine.TierResult result = engine.computeTier(1, List.of(), 1, false);
        assertThat(result.plan()).isEqualTo(SubscriptionPlan.ESENCIAL);
    }

    @Test
    @DisplayName("salas=null → asume 1 sala por sucursal (Q-D5-1=A)")
    void nullSalasList_assumesOneSala() {
        TierDeductionEngine.TierResult result = engine.computeTier(1, null, 1, false);
        assertThat(result.plan()).isEqualTo(SubscriptionPlan.ESENCIAL);
    }

    // ── Validación defensiva ─────────────────────────────────────────────────

    @Test
    @DisplayName("sucursales < 1 → IllegalArgumentException")
    void invalidSucursales_throws() {
        assertThatThrownBy(() -> engine.computeTier(0, List.of(1), 1, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("sucursales");
    }

    @Test
    @DisplayName("profesionales < 1 → IllegalArgumentException")
    void invalidProfesionales_throws() {
        assertThatThrownBy(() -> engine.computeTier(1, List.of(1), 0, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("profesionales");
    }

    // ── parsePlan ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("parsePlan: valores válidos y case-insensitive")
    void parsePlan_validCases() {
        assertThat(engine.parsePlan("ESENCIAL")).isEqualTo(SubscriptionPlan.ESENCIAL);
        assertThat(engine.parsePlan("asistente")).isEqualTo(SubscriptionPlan.ASISTENTE);
        assertThat(engine.parsePlan("SECRETARIA")).isEqualTo(SubscriptionPlan.SECRETARIA);
        assertThat(engine.parsePlan("oficina")).isEqualTo(SubscriptionPlan.OFICINA);
    }

    @Test
    @DisplayName("parsePlan: valor inválido → ESENCIAL (fallback seguro)")
    void parsePlan_invalid_fallbacksToEsencial() {
        assertThat(engine.parsePlan("PREMIUM")).isEqualTo(SubscriptionPlan.ESENCIAL);
        assertThat(engine.parsePlan(null)).isEqualTo(SubscriptionPlan.ESENCIAL);
        assertThat(engine.parsePlan("")).isEqualTo(SubscriptionPlan.ESENCIAL);
    }
}
