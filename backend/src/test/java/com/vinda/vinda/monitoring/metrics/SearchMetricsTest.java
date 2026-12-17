package com.vinda.vinda.monitoring.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for SearchMetrics — Vector-DB Analysis 2026-04-25 Rec 2 instrumentation.
 *
 * Focus: bucketing functions stay low-cardinality, low-score rate computes correctly,
 * reformulation detection triggers on repeat queries within window. We do NOT test the
 * Caffeine TTL expiry (that would require thread-sleep — out of scope; trust the library).
 */
class SearchMetricsTest {

    private MeterRegistry registry;
    private SearchMetrics metrics;

    @BeforeEach
    void setUp() {
        registry = new SimpleMeterRegistry();
        metrics = new SearchMetrics(registry);
    }

    @Test
    @DisplayName("bucketResultCount classifies into 4 stable buckets")
    void bucketResultCount_returnsBoundedSet() {
        assertThat(SearchMetrics.bucketResultCount(0)).isEqualTo("zero");
        assertThat(SearchMetrics.bucketResultCount(1)).isEqualTo("low");
        assertThat(SearchMetrics.bucketResultCount(4)).isEqualTo("low");
        assertThat(SearchMetrics.bucketResultCount(5)).isEqualTo("medium");
        assertThat(SearchMetrics.bucketResultCount(19)).isEqualTo("medium");
        assertThat(SearchMetrics.bucketResultCount(20)).isEqualTo("high");
        assertThat(SearchMetrics.bucketResultCount(1000)).isEqualTo("high");
    }

    @Test
    @DisplayName("bucketTopScore classifies into 4 stable buckets aligned with LOW_SCORE_THRESHOLD")
    void bucketTopScore_returnsBoundedSet() {
        assertThat(SearchMetrics.bucketTopScore(0)).isEqualTo("zero");
        assertThat(SearchMetrics.bucketTopScore(10)).isEqualTo("very_low");
        assertThat(SearchMetrics.bucketTopScore(SearchMetrics.LOW_SCORE_THRESHOLD - 0.1)).isEqualTo("very_low");
        assertThat(SearchMetrics.bucketTopScore(SearchMetrics.LOW_SCORE_THRESHOLD)).isEqualTo("medium");
        assertThat(SearchMetrics.bucketTopScore(49.9)).isEqualTo("medium");
        assertThat(SearchMetrics.bucketTopScore(50)).isEqualTo("high");
        assertThat(SearchMetrics.bucketTopScore(100)).isEqualTo("high");
    }

    @Test
    @DisplayName("bucketPosition classifies clicks into 4 ranks")
    void bucketPosition_returnsBoundedSet() {
        assertThat(SearchMetrics.bucketPosition(1)).isEqualTo("top1");
        assertThat(SearchMetrics.bucketPosition(2)).isEqualTo("top3");
        assertThat(SearchMetrics.bucketPosition(3)).isEqualTo("top3");
        assertThat(SearchMetrics.bucketPosition(4)).isEqualTo("top10");
        assertThat(SearchMetrics.bucketPosition(10)).isEqualTo("top10");
        assertThat(SearchMetrics.bucketPosition(11)).isEqualTo("beyond");
    }

    @Test
    @DisplayName("queryFingerprint is stable, non-PII, and 8-char hex")
    void queryFingerprint_isDeterministicHex() {
        String hash1 = SearchMetrics.queryFingerprint("masajes en palermo");
        String hash2 = SearchMetrics.queryFingerprint("MASAJES EN PALERMO");  // case-insensitive
        String hash3 = SearchMetrics.queryFingerprint("  masajes en palermo  "); // trim
        assertThat(hash1).hasSize(8).matches("[0-9a-f]+");
        assertThat(hash1).isEqualTo(hash2).isEqualTo(hash3);
        assertThat(SearchMetrics.queryFingerprint(null)).isEqualTo("null");
        assertThat(SearchMetrics.queryFingerprint("")).isEqualTo("empty");
    }

    @Test
    @DisplayName("recordSearch increments totalQueries counter and registers tagged metrics")
    void recordSearch_emitsCounter() {
        metrics.recordSearch("yoga", "BRANCH", 5, 30.0, 120, "client-a");

        Counter c = registry.find("vinda.search.queries.total")
                .tag("result_count_bucket", "medium")
                .tag("top_score_bucket", "medium")
                .tag("type", "BRANCH")
                .counter();
        assertThat(c).isNotNull();
        assertThat(c.count()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("low score query increments rolling low-score counter and lowScoreRate reflects it")
    void recordSearch_lowScore_incrementsRollingRate() {
        metrics.recordSearch("xyzzz", "ALL", 0, 0.0, 50, "client-a");
        metrics.recordSearch("yoga", "ALL", 5, 30.0, 100, "client-a");
        metrics.recordSearch("aaaaa", "ALL", 1, 5.0, 80, "client-b");
        // 3 total, 2 low-score (xyzzz=0 and aaaaa=5 → both below threshold 20)
        assertThat(metrics.rollingTotal()).isEqualTo(3);
        assertThat(metrics.rollingLowScore()).isEqualTo(2);
        assertThat(metrics.lowScoreRate()).isEqualTo(2.0 / 3.0);
    }

    @Test
    @DisplayName("blank query does NOT count as low-score (no user intent to satisfy)")
    void recordSearch_emptyQuery_skippedFromLowScore() {
        metrics.recordSearch("", "ALL", 0, 0.0, 50, "client-a");
        metrics.recordSearch(null, "ALL", 0, 0.0, 50, "client-a");
        assertThat(metrics.rollingTotal()).isEqualTo(2);
        assertThat(metrics.rollingLowScore()).isZero();
    }

    @Test
    @DisplayName("repeat query within window is counted as reformulation")
    void recordSearch_repeatQuery_countsReformulation() {
        metrics.recordSearch("yoga palermo", "ALL", 5, 30.0, 100, "client-a");
        assertThat(metrics.reformulationsTotal()).isZero();
        // same client + same query → reformulation
        metrics.recordSearch("yoga palermo", "ALL", 5, 30.0, 100, "client-a");
        assertThat(metrics.reformulationsTotal()).isEqualTo(1.0);
        // different client, same query → not a reformulation (different user)
        metrics.recordSearch("yoga palermo", "ALL", 5, 30.0, 100, "client-b");
        assertThat(metrics.reformulationsTotal()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("recordClick emits tagged counter for click instrumentation")
    void recordClick_emitsCounter() {
        metrics.recordClick(1, "BRANCH");
        metrics.recordClick(5, "PROFESSIONAL");
        Counter c1 = registry.find("vinda.search.clicks.total")
                .tag("position_bucket", "top1")
                .tag("result_type", "BRANCH")
                .counter();
        assertThat(c1).isNotNull();
        assertThat(c1.count()).isEqualTo(1.0);
        Counter c2 = registry.find("vinda.search.clicks.total")
                .tag("position_bucket", "top10")
                .tag("result_type", "PROFESSIONAL")
                .counter();
        assertThat(c2).isNotNull();
        assertThat(c2.count()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("resetRollingCounters clears the gauge accumulators but leaves Micrometer counters intact")
    void resetRollingCounters_clearsRollingButPreservesMonotonic() {
        metrics.recordSearch("xyz", "ALL", 0, 0.0, 50, "client-a");
        assertThat(metrics.rollingTotal()).isEqualTo(1);
        metrics.resetRollingCounters();
        assertThat(metrics.rollingTotal()).isZero();
        assertThat(metrics.rollingLowScore()).isZero();
        // The Micrometer counter is monotonic and is NOT reset.
        Counter c = registry.find("vinda.search.low_score.total").counter();
        assertThat(c).isNotNull();
        assertThat(c.count()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("lowScoreRate returns 0 when no queries observed")
    void lowScoreRate_zeroOnEmptyState() {
        assertThat(metrics.lowScoreRate()).isZero();
    }

    @Test
    @DisplayName("recordSearch swallows exceptions internally (must never break the request path)")
    void recordSearch_safeOnNullEverything() {
        // Should not throw — metrics path is best-effort.
        metrics.recordSearch(null, null, 0, 0.0, 0, null);
        assertThat(metrics.rollingTotal()).isEqualTo(1);
    }
}
