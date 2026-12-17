package com.vinda.vinda.model.dto.admin;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Summary of search instrumentation + Vector-DB adoption triggers.
 *
 * Returned by GET /api/admin/search-metrics-summary. Each {@code triggerN_fired} flag answers
 * one of the three quantitative gates from {@code .planning/VECTOR_DB_ANALYSIS_VINDA_2026-04-25.md}
 * section 6. When any trigger fires, the team should reconsider adopting a vector DB
 * (Qdrant or pgvector if MySQL→Postgres migration happens).
 *
 * Today (2026-04-25) all triggers are expected to be {@code false}. Re-evaluate monthly.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SearchMetricsSummaryDTO {

    // Raw observations — context for the trigger flags below.
    private long totalQueriesObserved;
    private long lowScoreQueriesObserved;
    private double lowScoreRate;             // 0.0 .. 1.0
    private double reformulationsTotal;
    private long companiesWithFAQsAbove100;

    // Trigger 1: any business cliente has > 100 active FAQs.
    private boolean trigger1_corpusVolume;
    private String  trigger1_evidence;

    // Trigger 2: > 15% of queries with score < 20 (lexical search underperforming).
    private boolean trigger2_lexicalUnderperforms;
    private String  trigger2_evidence;

    // Trigger 3: V2 cross-business assistant with > 100 conversations + free-form history.
    // Stub for V1 — V2 scope not defined; populate when ChatMessage cross-business volume is measurable.
    private boolean trigger3_v2CrossBusiness;
    private String  trigger3_evidence;

    // Recommendation derived from the trigger states (criollo for CEO consumption).
    private String overallRecommendation;
}
