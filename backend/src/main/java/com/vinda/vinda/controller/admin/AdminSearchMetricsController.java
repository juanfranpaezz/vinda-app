package com.vinda.vinda.controller.admin;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.admin.SearchMetricsSummaryDTO;
import com.vinda.vinda.monitoring.metrics.SearchMetrics;
import com.vinda.vinda.repository.CompanyFAQRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Vector-DB adoption decision endpoint. Computes the three quantitative triggers from
 * {@code .planning/VECTOR_DB_ANALYSIS_VINDA_2026-04-25.md} section 6 against current
 * runtime state + persisted DB aggregates.
 *
 * Audience: founder + ops. NOT exposed to end-users — informs an internal decision only.
 *
 * Cost: one COUNT-with-subquery on company_faqs per call (acceptable since this endpoint is
 * called manually, not on hot paths). Other fields read from in-memory counters → near-zero.
 */
@RestController
@RequestMapping("/api/admin/search-metrics-summary")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_ADMIN)
public class AdminSearchMetricsController {

    /** Vector-DB analysis trigger 1: a single negocio with >100 active FAQs. */
    private static final long FAQ_COUNT_TRIGGER = 100L;

    private final SearchMetrics searchMetrics;
    private final CompanyFAQRepository companyFAQRepository;

    @GetMapping
    public ResponseEntity<SearchMetricsSummaryDTO> getSummary() {
        long faqHotCompanies = companyFAQRepository.countCompaniesWithActiveFAQsAbove(FAQ_COUNT_TRIGGER);
        boolean t1 = faqHotCompanies > 0;
        String t1Evidence = t1
                ? faqHotCompanies + " empresa(s) con > " + FAQ_COUNT_TRIGGER + " FAQs activas"
                : "Ninguna empresa supera el umbral de " + FAQ_COUNT_TRIGGER + " FAQs activas";

        long total = searchMetrics.rollingTotal();
        long lowScore = searchMetrics.rollingLowScore();
        double rate = searchMetrics.lowScoreRate();
        // Trigger 2 only meaningful with a minimum sample size — avoid false alarms during low-traffic windows.
        boolean t2 = total >= 50 && rate > SearchMetrics.LOW_SCORE_RATE_TRIGGER;
        String t2Evidence = total < 50
                ? "Datos insuficientes (solo " + total + " búsquedas en ventana actual; se necesitan ≥50)"
                : String.format("%.1f%% de %d búsquedas devuelven score bajo (umbral: %.0f%%)",
                        rate * 100, total, SearchMetrics.LOW_SCORE_RATE_TRIGGER * 100);

        // Trigger 3 stub: V2 cross-business not in V1; placeholder for monthly review.
        // When V2 ships, replace with a real query against ChatMessage filtered by cross-business sessions.
        boolean t3 = false;
        String t3Evidence = "V2 cross-business no lanzado todavía — re-evaluar al post-launch";

        String recommendation;
        if (t1 || t2 || t3) {
            recommendation = "REVISAR: al menos un trigger se activó — considerar Qdrant self-host o "
                    + "pgvector (si para entonces VINDA migró a Postgres). Ver "
                    + ".planning/VECTOR_DB_ANALYSIS_VINDA_2026-04-25.md sección 5.";
        } else {
            recommendation = "MANTENER status quo: lexical scoring + tool-use + system prompt cacheado "
                    + "siguen alcanzando para el use case actual. Próxima revisión: en 30 días.";
        }

        return ResponseEntity.ok(SearchMetricsSummaryDTO.builder()
                .totalQueriesObserved(total)
                .lowScoreQueriesObserved(lowScore)
                .lowScoreRate(rate)
                .reformulationsTotal(searchMetrics.reformulationsTotal())
                .companiesWithFAQsAbove100(faqHotCompanies)
                .trigger1_corpusVolume(t1)
                .trigger1_evidence(t1Evidence)
                .trigger2_lexicalUnderperforms(t2)
                .trigger2_evidence(t2Evidence)
                .trigger3_v2CrossBusiness(t3)
                .trigger3_evidence(t3Evidence)
                .overallRecommendation(recommendation)
                .build());
    }
}
