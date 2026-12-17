package com.vinda.vinda.service;

import com.vinda.vinda.exception.AnthropicMonthlyCapException;
import com.vinda.vinda.model.dto.owner.AIUsageDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.repository.CompanyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests para AnthropicCostTracker — implementa Q5=B (CEO 2026-05-11).
 *
 * Cobertura:
 *  - assertWithinMonthlyCap: cap excedido → throw, dentro del cap → OK.
 *  - assertWithinMonthlyCap: reset lazy al cambio de mes (idempotente).
 *  - recordUsage: cálculo del costo y atomic increment.
 *  - recordUsage: no-op para zero tokens / null companyId.
 *  - getUsageForCompany: DTO con cost, cap, %, days remaining, blocked flag.
 *
 * Pure Mockito unit test — no Spring context.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AnthropicCostTracker — cap mensual Anthropic Q5=B")
class AnthropicCostTrackerTest {

    @Mock
    private CompanyRepository companyRepository;

    @InjectMocks
    private AnthropicCostTracker tracker;

    private static final Long COMPANY_ID = 42L;
    private static final BigDecimal CAP_USD = new BigDecimal("10.00");

    @BeforeEach
    void setUp() {
        // Default cap $10 USD para todos los tests (matches @Value default).
        tracker.setMonthlyCapUsd(CAP_USD);
        // Wave 9-SecLLM (LLM10): @Value defaults are NOT injected by @InjectMocks (no Spring context).
        // Set the defaults here to match application.properties defaults.
        // dailyTokenCapEnabled default = true (application.properties: vinda.ai.token-cap.enabled:true)
        // dailyTokenLimitPerCompany default = 200_000 (vinda.ai.token-cap.daily-limit-tokens:200000)
        tracker.setDailyTokenCapEnabled(true);
        tracker.setDailyTokenLimitPerCompany(200_000L);
    }

    @Test
    @DisplayName("assertWithinMonthlyCap permite llamada cuando costo < cap")
    void assertWithinCap_allowsCallBelowCap() {
        Company company = newCompanyWithCost(new BigDecimal("5.00"), YearMonth.now().atDay(1));
        when(companyRepository.findById(COMPANY_ID)).thenReturn(Optional.of(company));

        tracker.assertWithinMonthlyCap(COMPANY_ID);
        // No exception → OK
    }

    @Test
    @DisplayName("assertWithinMonthlyCap throws cuando costo >= cap")
    void assertWithinCap_throwsWhenAtOrOverCap() {
        Company company = newCompanyWithCost(new BigDecimal("10.0000"), YearMonth.now().atDay(1));
        when(companyRepository.findById(COMPANY_ID)).thenReturn(Optional.of(company));

        assertThatThrownBy(() -> tracker.assertWithinMonthlyCap(COMPANY_ID))
                .isInstanceOf(AnthropicMonthlyCapException.class)
                .matches(e -> ((AnthropicMonthlyCapException) e).getCapUsd().compareTo(CAP_USD) == 0)
                .matches(e -> ((AnthropicMonthlyCapException) e).getCurrentCostUsd()
                        .compareTo(new BigDecimal("10.0000")) == 0);
    }

    @Test
    @DisplayName("assertWithinMonthlyCap dispara reset lazy cuando periodStart es del mes anterior")
    void assertWithinCap_lazyResetOnMonthChange() {
        // Empresa con costo $12 (sobre cap) pero del mes anterior → debería resetearse a 0 y permitir.
        LocalDate lastMonth = YearMonth.now().minusMonths(1).atDay(1);
        Company stale = newCompanyWithCost(new BigDecimal("12.00"), lastMonth);
        when(companyRepository.findById(COMPANY_ID)).thenReturn(Optional.of(stale));

        // Mock del reset atómico — devuelve 1 (fila actualizada).
        when(companyRepository.resetAiCostIfPeriodOutdated(eq(COMPANY_ID), any(LocalDate.class)))
                .thenReturn(1);

        // Después del reset, re-leemos y debería ver costo 0.
        Company reset = newCompanyWithCost(BigDecimal.ZERO, YearMonth.now().atDay(1));
        when(companyRepository.findById(COMPANY_ID))
                .thenReturn(Optional.of(stale))
                .thenReturn(Optional.of(reset));

        tracker.assertWithinMonthlyCap(COMPANY_ID);

        verify(companyRepository).resetAiCostIfPeriodOutdated(eq(COMPANY_ID), eq(YearMonth.now().atDay(1)));
    }

    @Test
    @DisplayName("assertWithinMonthlyCap permite llamada cuando aiCostPeriodStart es null (empresa pre-Q5=B)")
    void assertWithinCap_allowsCallWhenPeriodStartNull() {
        Company company = newCompanyWithCost(BigDecimal.ZERO, null);
        when(companyRepository.findById(COMPANY_ID)).thenReturn(Optional.of(company));
        when(companyRepository.resetAiCostIfPeriodOutdated(eq(COMPANY_ID), any(LocalDate.class)))
                .thenReturn(1);

        tracker.assertWithinMonthlyCap(COMPANY_ID);
        // No exception
        verify(companyRepository).resetAiCostIfPeriodOutdated(eq(COMPANY_ID), any(LocalDate.class));
    }

    @Test
    @DisplayName("assertWithinMonthlyCap no-opea con companyId null (defensive)")
    void assertWithinCap_skipsForNullCompany() {
        tracker.assertWithinMonthlyCap(null);
        verify(companyRepository, never()).findById(any());
    }

    @Test
    @DisplayName("recordUsage calcula costo Sonnet correctamente y llama atomic increment")
    void recordUsage_calculatesSonnetPricing() {
        // 1000 input tokens × $3 / 1M = $0.003
        // 500 output tokens × $15 / 1M = $0.0075
        // Total: $0.0105 → escala 4 decimales = $0.0105
        tracker.recordUsage(COMPANY_ID, 1000L, 500L, "claude-sonnet-4-6");

        ArgumentCaptor<BigDecimal> costCaptor = ArgumentCaptor.forClass(BigDecimal.class);
        verify(companyRepository, times(1)).incrementMonthlyAiCost(eq(COMPANY_ID), costCaptor.capture());

        BigDecimal cost = costCaptor.getValue();
        assertThat(cost).isEqualByComparingTo(new BigDecimal("0.0105"));
    }

    @Test
    @DisplayName("recordUsage calcula costo Haiku correctamente (Wave 8-AICost — MAS-31 fix)")
    void recordUsage_calculatesHaikuPricing() {
        // Haiku 4.5: $0.25/$1.25 per 1M tokens (12x más barato que Sonnet en input)
        // 1000 input tokens × $0.25 / 1M = $0.00025 → escala 4 = $0.0003 (HALF_UP)
        // 500 output tokens × $1.25 / 1M = $0.000625 → escala 4 = $0.0006 (HALF_UP)
        // Total: $0.0009
        tracker.recordUsage(COMPANY_ID, 1000L, 500L, "claude-haiku-4-5-20251001");

        ArgumentCaptor<BigDecimal> costCaptor = ArgumentCaptor.forClass(BigDecimal.class);
        verify(companyRepository, times(1)).incrementMonthlyAiCost(eq(COMPANY_ID), costCaptor.capture());

        BigDecimal cost = costCaptor.getValue();
        // Haiku debe ser significativamente más barato que Sonnet (para misma cantidad de tokens)
        assertThat(cost).isLessThan(new BigDecimal("0.002")); // Sonnet hubiera cobrado $0.0105
        // Precio mínimo esperado: $0.0003 + $0.0006 = $0.0009 (con rounding HALF_UP)
        assertThat(cost).isGreaterThanOrEqualTo(new BigDecimal("0.0003"));
        // No debe ser 0
        assertThat(cost).isGreaterThan(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("recordUsage Haiku es ~12x más barato que Sonnet para el mismo volumen de tokens")
    void recordUsage_haikuIsSignificantlyCheaperThanSonnet() {
        // Misma cantidad de tokens, ambos modelos
        long inputTokens = 10_000L;
        long outputTokens = 2_000L;

        tracker.recordUsage(COMPANY_ID, inputTokens, outputTokens, "claude-sonnet-4-6");
        tracker.recordUsage(COMPANY_ID, inputTokens, outputTokens, "claude-haiku-4-5-20251001");

        ArgumentCaptor<BigDecimal> costCaptor = ArgumentCaptor.forClass(BigDecimal.class);
        verify(companyRepository, times(2)).incrementMonthlyAiCost(eq(COMPANY_ID), costCaptor.capture());

        List<BigDecimal> capturedCosts = costCaptor.getAllValues();
        BigDecimal sonnetCost = capturedCosts.get(0);
        BigDecimal haikuCost = capturedCosts.get(1);

        // Haiku debe costar menos que Sonnet (ratio esperado ~10-12x en input, similar en output)
        assertThat(haikuCost).isLessThan(sonnetCost);
        // Ratio input: Sonnet $3 / Haiku $0.25 = 12x. Ratio output: $15 / $1.25 = 12x.
        // Para 10K input + 2K output: Sonnet = $0.03 + $0.03 = $0.06; Haiku = $0.0025 + $0.0025 = $0.005
        // El ratio global debe ser aproximadamente 12x (toleramos 10x por rounding).
        BigDecimal ratio = sonnetCost.divide(haikuCost, 2, java.math.RoundingMode.HALF_UP);
        assertThat(ratio).isGreaterThanOrEqualTo(new BigDecimal("10"));
    }

    @Test
    @DisplayName("recordUsage suma input + output correctamente para llamadas grandes")
    void recordUsage_largeCall() {
        // 1M input tokens × $3 = $3.00
        // 500K output tokens × $15 / 1M = $7.50
        // Total: $10.50
        tracker.recordUsage(COMPANY_ID, 1_000_000L, 500_000L, "claude-sonnet-4-6");

        ArgumentCaptor<BigDecimal> costCaptor = ArgumentCaptor.forClass(BigDecimal.class);
        verify(companyRepository).incrementMonthlyAiCost(eq(COMPANY_ID), costCaptor.capture());
        assertThat(costCaptor.getValue()).isEqualByComparingTo(new BigDecimal("10.5000"));
    }

    @Test
    @DisplayName("recordUsage no-op cuando ambos token counts son 0")
    void recordUsage_skipsZeroTokens() {
        tracker.recordUsage(COMPANY_ID, 0L, 0L, "claude-sonnet-4-6");
        verify(companyRepository, never()).incrementMonthlyAiCost(any(), any());
    }

    @Test
    @DisplayName("recordUsage no-op con companyId null (defensive)")
    void recordUsage_skipsNullCompany() {
        tracker.recordUsage(null, 1000L, 500L, "claude-sonnet-4-6");
        verify(companyRepository, never()).incrementMonthlyAiCost(any(), any());
    }

    @Test
    @DisplayName("getUsageForCompany devuelve DTO con costo, cap, porcentaje y blocked=false")
    void getUsageForCompany_returnsDtoUnderCap() {
        Company company = newCompanyWithCost(new BigDecimal("2.50"), YearMonth.now().atDay(1));
        when(companyRepository.findById(COMPANY_ID)).thenReturn(Optional.of(company));

        AIUsageDTO dto = tracker.getUsageForCompany(COMPANY_ID);

        assertThat(dto.getCompanyId()).isEqualTo(COMPANY_ID);
        assertThat(dto.getCostUsd()).isEqualByComparingTo(new BigDecimal("2.50"));
        assertThat(dto.getCapUsd()).isEqualByComparingTo(CAP_USD);
        assertThat(dto.getPercentUsed()).isEqualByComparingTo(new BigDecimal("25.00"));
        assertThat(dto.isBlocked()).isFalse();
        assertThat(dto.getPeriodStart()).isEqualTo(YearMonth.now().atDay(1));
        assertThat(dto.getDaysRemaining()).isBetween(0, 31);
    }

    @Test
    @DisplayName("getUsageForCompany devuelve blocked=true cuando costo >= cap")
    void getUsageForCompany_blockedWhenAtCap() {
        Company company = newCompanyWithCost(new BigDecimal("10.00"), YearMonth.now().atDay(1));
        when(companyRepository.findById(COMPANY_ID)).thenReturn(Optional.of(company));

        AIUsageDTO dto = tracker.getUsageForCompany(COMPANY_ID);

        assertThat(dto.isBlocked()).isTrue();
        assertThat(dto.getPercentUsed()).isEqualByComparingTo(new BigDecimal("100.00"));
    }

    @Test
    @DisplayName("getUsageForCompany reporta 0 cuando aiCostPeriodStart está en mes anterior (stale)")
    void getUsageForCompany_zeroWhenPeriodStale() {
        LocalDate lastMonth = YearMonth.now().minusMonths(1).atDay(1);
        Company stale = newCompanyWithCost(new BigDecimal("8.00"), lastMonth);
        when(companyRepository.findById(COMPANY_ID)).thenReturn(Optional.of(stale));

        AIUsageDTO dto = tracker.getUsageForCompany(COMPANY_ID);

        // El UI debe ver 0 (el reset ocurrirá al primer call IA del mes), no el valor stale.
        assertThat(dto.getCostUsd()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(dto.isBlocked()).isFalse();
        assertThat(dto.getPeriodStart()).isEqualTo(YearMonth.now().atDay(1));
    }

    @Test
    @DisplayName("Race-condition simulada: 2 increments paralelos llaman el atomic UPDATE 2 veces")
    void recordUsage_parallelIncrementsCallUpdateTwice() {
        // Verifica que cada call genera SU OWN UPDATE — no hay read-modify-save que pueda perder uno.
        tracker.recordUsage(COMPANY_ID, 1000L, 500L, "claude-sonnet-4-6");
        tracker.recordUsage(COMPANY_ID, 2000L, 1000L, "claude-sonnet-4-6");

        verify(companyRepository, times(2)).incrementMonthlyAiCost(eq(COMPANY_ID), any(BigDecimal.class));
    }

    // ────────────────────────── Wave 9-SecLLM (LLM10) tests ──────────────────────────
    //
    // Tests for resolveModelWithBudget() — daily token budget circuit breaker.
    // Caffeine cache is in-memory; tests manipulate it via recordUsage() calls to
    // simulate a company that has consumed various fractions of the daily limit.
    //
    // Strategy: inject a very low dailyTokenLimitPerCompany (200 tokens) so we can
    // trigger degradation with small recordUsage() calls, without needing to send
    // 200K tokens per test. The @Value field is set via tracker.setDailyTokenLimit().

    @Test
    @DisplayName("Wave 9-SecLLM (LLM10) — resolveModelWithBudget returns preferredModel when budget is clear")
    void resolveModelWithBudget_returnsPreferredModel_whenBudgetClear() {
        String preferred = "claude-sonnet-4-6";
        // No token usage yet — company is at 0 / 200_000 (0%)
        String resolved = tracker.resolveModelWithBudget(COMPANY_ID, preferred);
        assertThat(resolved).isEqualTo(preferred);
    }

    @Test
    @DisplayName("Wave 9-SecLLM (LLM10) — resolveModelWithBudget returns Haiku when daily budget ≥80%")
    void resolveModelWithBudget_returnsHaiku_whenBudgetExceeded80Percent() {
        // Set a very low daily limit so our recordUsage() calls can trip the threshold.
        tracker.setDailyTokenLimitPerCompany(100L); // 100 token/day limit for this test

        // Record 80+ tokens to hit the 80% threshold (80/100 = 80%)
        tracker.recordUsage(COMPANY_ID, 80L, 1L, "claude-sonnet-4-6");

        String preferred = "claude-sonnet-4-6";
        String resolved = tracker.resolveModelWithBudget(COMPANY_ID, preferred);

        // Model must be downgraded to Haiku
        assertThat(resolved).contains("haiku");
        assertThat(resolved).isNotEqualTo(preferred);
    }

    @Test
    @DisplayName("Wave 9-SecLLM (LLM10) — resolveModelWithBudget returns preferredModel when below 80%")
    void resolveModelWithBudget_returnsPreferred_whenBelowThreshold() {
        tracker.setDailyTokenLimitPerCompany(100L);

        // Record only 79 tokens (79% — just below the 80% threshold)
        tracker.recordUsage(COMPANY_ID, 79L, 0L, "claude-sonnet-4-6");

        String preferred = "claude-sonnet-4-6";
        String resolved = tracker.resolveModelWithBudget(COMPANY_ID, preferred);

        // Must NOT degrade — 79% < 80%
        assertThat(resolved).isEqualTo(preferred);
    }

    @Test
    @DisplayName("Wave 9-SecLLM (LLM10) — resolveModelWithBudget returns preferredModel when feature flag OFF")
    void resolveModelWithBudget_returnsPreferred_whenFlagOff() {
        tracker.setDailyTokenCapEnabled(false);
        tracker.setDailyTokenLimitPerCompany(100L);

        // Even at 100% usage, flag OFF = no degradation
        tracker.recordUsage(COMPANY_ID, 100L, 0L, "claude-sonnet-4-6");

        String resolved = tracker.resolveModelWithBudget(COMPANY_ID, "claude-sonnet-4-6");
        assertThat(resolved).isEqualTo("claude-sonnet-4-6");

        // Restore default
        tracker.setDailyTokenCapEnabled(true);
    }

    @Test
    @DisplayName("Wave 9-SecLLM (LLM10) — resolveModelWithBudget returns preferredModel when companyId is null")
    void resolveModelWithBudget_returnsPreferred_whenCompanyIdNull() {
        String preferred = "claude-sonnet-4-6";
        String resolved = tracker.resolveModelWithBudget(null, preferred);
        assertThat(resolved).isEqualTo(preferred);
    }

    @Test
    @DisplayName("Wave 9-SecLLM (LLM10) — getDailyTokenCount returns 0 for unknown company")
    void getDailyTokenCount_returnsZero_forUnknownCompany() {
        assertThat(tracker.getDailyTokenCount(999L)).isZero();
    }

    @Test
    @DisplayName("Wave 9-SecLLM (LLM10) — getDailyTokenCount accumulates across multiple recordUsage calls")
    void getDailyTokenCount_accumulates_acrossMultipleCalls() {
        // 3 calls with 100 input + 50 output each
        tracker.recordUsage(COMPANY_ID, 100L, 50L, "claude-sonnet-4-6");
        tracker.recordUsage(COMPANY_ID, 100L, 50L, "claude-sonnet-4-6");
        tracker.recordUsage(COMPANY_ID, 100L, 50L, "claude-sonnet-4-6");

        long daily = tracker.getDailyTokenCount(COMPANY_ID);
        // 3 × (100 + 50) = 450 tokens
        assertThat(daily).isEqualTo(450L);
    }

    @Test
    @DisplayName("Wave 9-SecLLM (LLM10) — different companies have ISOLATED daily token counts (multi-tenant)")
    void resolveModelWithBudget_isIsolatedPerCompany_multiTenantInvariant() {
        // R-04: multi-tenant invariant — company B's usage must NOT affect company A
        Long companyA = 100L;
        Long companyB = 200L;

        tracker.setDailyTokenLimitPerCompany(100L);

        // Company B hits 100% of daily limit
        tracker.recordUsage(companyB, 100L, 0L, "claude-sonnet-4-6");

        // Company A has 0 usage — must NOT be degraded
        String resolvedA = tracker.resolveModelWithBudget(companyA, "claude-sonnet-4-6");
        assertThat(resolvedA).isEqualTo("claude-sonnet-4-6");

        // Company B must be degraded
        String resolvedB = tracker.resolveModelWithBudget(companyB, "claude-sonnet-4-6");
        assertThat(resolvedB).contains("haiku");
    }

    @Test
    @DisplayName("Wave 9-SecLLM (LLM10) — degradation scenario: company at 80%+ gets Haiku then returns to normal description")
    void resolveModelWithBudget_degrades_scenarioDocumented() {
        // Scenario for MI-5 documentation:
        // Company X consumes 160K tokens today (80% of 200K default limit).
        // Next call → resolveModelWithBudget returns Haiku.
        // Monthly cap is NOT hit — only the daily circuit breaker fires.
        tracker.setDailyTokenLimitPerCompany(200_000L);

        // Simulate 160_000 tokens consumed (80% exactly)
        tracker.recordUsage(COMPANY_ID, 160_000L, 0L, "claude-sonnet-4-6");

        String resolved = tracker.resolveModelWithBudget(COMPANY_ID, "claude-sonnet-4-6");

        // At exactly 80%, the threshold fires (≥0.80 in the check)
        assertThat(resolved).contains("haiku");

        // Counter is at 160_000
        assertThat(tracker.getDailyTokenCount(COMPANY_ID)).isEqualTo(160_000L);
    }

    // ────────────────────────── helpers ──────────────────────────

    private Company newCompanyWithCost(BigDecimal cost, LocalDate periodStart) {
        Company c = new Company();
        c.setId(COMPANY_ID);
        c.setMonthlyAiCostUsd(cost);
        c.setAiCostPeriodStart(periodStart);
        return c;
    }
}
