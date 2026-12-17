package com.vinda.vinda.monitoring.metrics;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;
import io.micrometer.core.instrument.Timer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Search instrumentation per Vector DB Analysis 2026-04-25 Recommendation 2 (ICE 280).
 *
 * Goal: capture per-search signals so the team can DECIDE post-launch whether a vector DB
 * is justified. Without this data, the decision would be opinion. With it, we can quantify
 * triggers from {@code .planning/VECTOR_DB_ANALYSIS_VINDA_2026-04-25.md} section 6.
 *
 * Cardinality discipline (R-04 of metrics design): NEVER tag with raw query text — that explodes
 * Prometheus series cardinality. Buckets are tags; raw query is hashed for log correlation only.
 *
 * Metrics emitted (prefix {@code vinda.search.*}):
 * <ul>
 *   <li>{@code vinda.search.queries.total} Counter, tags: result_count_bucket, top_score_bucket, type</li>
 *   <li>{@code vinda.search.latency.ms} Timer (histogram-enabled)</li>
 *   <li>{@code vinda.search.low_score.total} Counter (top_score &lt; 20)</li>
 *   <li>{@code vinda.search.reformulation.total} Counter (same query within 2min from same client)</li>
 *   <li>{@code vinda.search.clicks.total} Counter, tags: position_bucket, result_type</li>
 *   <li>{@code vinda.search.low_score_rate} Gauge (rolling rate, see {@link #lowScoreRate()})</li>
 * </ul>
 *
 * Reformulation tracking is in-process (Caffeine, no Redis) keyed by clientId+query-fingerprint
 * with 2-minute TTL — captures user frustration pattern without exposing PII to monitoring layer.
 */
@Slf4j
@Service
public class SearchMetrics {

    // Whitelists for Micrometer tag values — prevent cardinality injection via attacker-controlled strings
    // (R-phase FINDING-01/FINDING-04: public endpoints accept these as free-form input; unwhitelisted
    // values create unbounded Prometheus series, leading to TSDB growth and potential OOM on scrape).
    private static final Set<String> VALID_RESULT_TYPES = Set.of("BRANCH", "PROFESSIONAL", "COMPANY");
    private static final Set<String> VALID_SEARCH_TYPES = Set.of("ALL", "BRANCH", "PROFESSIONAL", "COMPANY");

    /** Vector-DB analysis trigger 2: 15% threshold of low-score queries to reconsider semantic search. */
    public static final double LOW_SCORE_RATE_TRIGGER = 0.15;

    /** Score below this counts as "lexical search probably failed to satisfy user intent". */
    public static final double LOW_SCORE_THRESHOLD = 20.0;

    /** Window for considering a repeated query as a "reformulation" (frustration signal). */
    private static final long REFORMULATION_WINDOW_MIN = 2;

    private final MeterRegistry meterRegistry;

    private final Counter queriesTotalLowScore;
    private final Counter reformulationsTotal;
    private final Timer searchLatency;

    // Atomic accumulators for the gauge — reset hourly, queried by Prometheus continuously.
    // Use AtomicLong (not Counter.count()) to allow exact rolling reset without losing increments.
    private final AtomicLong rollingTotalQueries = new AtomicLong(0);
    private final AtomicLong rollingLowScoreQueries = new AtomicLong(0);

    /**
     * In-memory cache of recent queries per client to detect reformulations.
     * Key: {@code clientId + ":" + queryFingerprint}, value: timestamp ms (unused, presence-only).
     * - maximumSize(50_000): caps memory; LRU eviction protects under load.
     * - expireAfterWrite(2min): aligns with REFORMULATION_WINDOW_MIN.
     */
    private final Cache<String, Long> recentQueriesCache = Caffeine.newBuilder()
            .maximumSize(50_000)
            .expireAfterWrite(REFORMULATION_WINDOW_MIN, TimeUnit.MINUTES)
            .build();

    public SearchMetrics(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;

        this.queriesTotalLowScore = Counter.builder("vinda.search.low_score.total")
                .description("Search queries that returned a top score below LOW_SCORE_THRESHOLD")
                .tag("type", "search")
                .register(meterRegistry);

        this.reformulationsTotal = Counter.builder("vinda.search.reformulation.total")
                .description("Repeated queries from the same client within REFORMULATION_WINDOW_MIN")
                .tag("type", "search")
                .register(meterRegistry);

        this.searchLatency = Timer.builder("vinda.search.latency.ms")
                .description("Latency of UnifiedSearchService.search() end-to-end")
                .tag("type", "search")
                .publishPercentiles(0.5, 0.95, 0.99)
                .publishPercentileHistogram()
                .register(meterRegistry);

        // Gauge: low-score rate over the rolling counters. Prometheus polls; the value is
        // re-evaluated each scrape. Rolling reset is handled by an external scheduler (see
        // resetRollingCountersHourly() — caller wires it via @Scheduled at controller level if needed).
        meterRegistry.gauge("vinda.search.low_score_rate", this, SearchMetrics::lowScoreRate);
    }

    // ──────────────────────────────────────────────────────────────────────
    // RECORDING ENTRY POINTS — called from UnifiedSearchServiceImpl + controller
    // ──────────────────────────────────────────────────────────────────────

    /**
     * Record a completed search. Called once per search invocation, after results computed.
     *
     * @param queryRaw      raw user query (anonymized to fingerprint internally; never tagged)
     * @param typeFilter    "ALL" | "BRANCH" | "PROFESSIONAL" | "COMPANY"
     * @param resultCount   total results returned (pre-pagination)
     * @param topScore      maximum relevanceScore in results (0 if empty)
     * @param latencyMs     end-to-end latency in milliseconds
     * @param clientId      anonymized client identifier (IP or session) for reformulation detection
     */
    public void recordSearch(String queryRaw, String typeFilter, int resultCount,
                             double topScore, long latencyMs, String clientId) {
        try {
            String resultBucket = bucketResultCount(resultCount);
            String scoreBucket = bucketTopScore(topScore);
            // Whitelist: typeFilter comes from user query param — bind to known enum values before tagging (FINDING-04)
            // Null check required: Set.of() throws NPE on null key; null input safely maps to "OTHER"
            String safeType = typeFilter != null && VALID_SEARCH_TYPES.contains(typeFilter) ? typeFilter : "OTHER";

            // Tagged counter — bucketed labels keep cardinality bounded (3 result buckets × 4 score
            // buckets × 4 type filters = 48 series max, far below Prometheus health threshold).
            Counter.builder("vinda.search.queries.total")
                    .description("Total search queries, bucketed by result_count and top_score")
                    .tags(Tags.of(
                            "result_count_bucket", resultBucket,
                            "top_score_bucket", scoreBucket,
                            "type", safeType
                    ))
                    .register(meterRegistry)
                    .increment();

            searchLatency.record(latencyMs, TimeUnit.MILLISECONDS);

            // Rolling accumulators for the gauge — independent of Counter so we can reset cleanly.
            rollingTotalQueries.incrementAndGet();
            if (topScore < LOW_SCORE_THRESHOLD && (queryRaw != null && !queryRaw.isBlank())) {
                rollingLowScoreQueries.incrementAndGet();
                queriesTotalLowScore.increment();
            }

            // Reformulation detection: if same (clientId, queryFingerprint) seen within window → reformulation.
            // This isolates the frustration signal from the broader low-score signal.
            if (clientId != null && queryRaw != null && !queryRaw.isBlank()) {
                String fingerprint = clientId + ":" + queryFingerprint(queryRaw);
                Long previous = recentQueriesCache.getIfPresent(fingerprint);
                if (previous != null) {
                    reformulationsTotal.increment();
                }
                recentQueriesCache.put(fingerprint, System.currentTimeMillis());
            }

            // Hashed fingerprint goes to logs for offline correlation (PII-safe).
            log.debug("[SEARCH METRIC] qHash={} type={} results={} topScore={} latencyMs={} client={}",
                    queryFingerprint(queryRaw), safeType, resultCount, topScore, latencyMs,
                    clientId != null ? clientId.substring(0, Math.min(clientId.length(), 8)) : "anon");
        } catch (Exception e) {
            // Metrics MUST NOT break the request path. Swallow + log; missing data is acceptable,
            // a 500 from a metric bug is not.
            log.warn("[SEARCH METRIC] Failed to record search metric: {}", e.getMessage());
        }
    }

    /**
     * Record a click-through on a search result. Called from POST /api/search/click.
     *
     * @param position    1-based position of the clicked result
     * @param resultType  "BRANCH" | "PROFESSIONAL" | "COMPANY"
     */
    public void recordClick(int position, String resultType) {
        try {
            String posBucket = bucketPosition(position);
            // Whitelist: prevent cardinality injection — attacker-controlled resultType must not reach
            // Prometheus as a free-form tag (POST /api/search/click is public, rate-limited but injectable).
            // Null check required: Set.of() throws NPE on null key.
            String safeType = resultType != null && VALID_RESULT_TYPES.contains(resultType) ? resultType : "UNKNOWN";

            Counter.builder("vinda.search.clicks.total")
                    .description("Total click-throughs on search results, bucketed by position")
                    .tags(Tags.of(
                            "position_bucket", posBucket,
                            "result_type", safeType
                    ))
                    .register(meterRegistry)
                    .increment();
        } catch (Exception e) {
            log.warn("[SEARCH METRIC] Failed to record click: {}", e.getMessage());
        }
    }

    // ──────────────────────────────────────────────────────────────────────
    // QUERY API — used by AdminSearchMetricsController for trigger evaluation
    // ──────────────────────────────────────────────────────────────────────

    /** @return current rolling low-score rate [0.0, 1.0]. Returns 0.0 if no queries yet. */
    public double lowScoreRate() {
        long total = rollingTotalQueries.get();
        if (total == 0) return 0.0;
        return (double) rollingLowScoreQueries.get() / total;
    }

    /** @return total queries observed in the current rolling window. */
    public long rollingTotal() {
        return rollingTotalQueries.get();
    }

    /** @return total low-score queries observed in the current rolling window. */
    public long rollingLowScore() {
        return rollingLowScoreQueries.get();
    }

    /** @return total reformulations counted since process start (monotonic). */
    public double reformulationsTotal() {
        return reformulationsTotal.count();
    }

    /**
     * Reset the rolling counters used by {@link #lowScoreRate()}.
     * Intended to be invoked hourly by an @Scheduled job at the controller layer (kept out of this
     * service to preserve testability — production wiring decides cadence).
     */
    public void resetRollingCounters() {
        rollingTotalQueries.set(0);
        rollingLowScoreQueries.set(0);
    }

    // ──────────────────────────────────────────────────────────────────────
    // BUCKETING — keep tag cardinality bounded
    // ──────────────────────────────────────────────────────────────────────

    /** Buckets: zero | low (1-4) | medium (5-19) | high (20+). 4 values total. */
    static String bucketResultCount(int n) {
        if (n <= 0) return "zero";
        if (n < 5) return "low";
        if (n < 20) return "medium";
        return "high";
    }

    /** Buckets: zero | very_low (<20) | medium (20-49) | high (50+). 4 values total. */
    static String bucketTopScore(double score) {
        if (score <= 0) return "zero";
        if (score < LOW_SCORE_THRESHOLD) return "very_low";
        if (score < 50) return "medium";
        return "high";
    }

    /** Buckets: top1 | top3 | top10 | beyond. Click rank distribution. */
    static String bucketPosition(int pos) {
        if (pos <= 1) return "top1";
        if (pos <= 3) return "top3";
        if (pos <= 10) return "top10";
        return "beyond";
    }

    /**
     * Hash query to 8-char hex for log correlation. NOT used as a metric tag (cardinality risk).
     * SHA-256 → first 4 bytes hex. Collisions acceptable: this is for debugging, not auth.
     */
    static String queryFingerprint(String query) {
        if (query == null) return "null";
        String normalized = query.trim().toLowerCase();
        if (normalized.isEmpty()) return "empty";
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(normalized.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 4);
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 is mandated by the JVM spec — unreachable, but fail safe.
            return "noalg";
        }
    }
}
