package com.vinda.vinda.monitoring;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.CacheManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.sql.Connection;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Runs a set of lightweight synthetic checks to verify VINDA's critical dependencies.
 *
 * Checks:
 *   1. Database — SELECT 1 via JdbcTemplate
 *   2. Cache — put + get + evict via CacheManager
 *   3. Email — TCP socket to configured SMTP host:port
 *
 * Intentionally does NOT create real appointments or users to avoid polluting DB.
 * UptimeRobot should monitor GET /api/health/synthetic and look for HTTP 200.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SyntheticHealthService {

    private static final String CACHE_TEST_KEY   = "__synthetic_health_probe__";
    private static final String CACHE_TEST_VALUE = "ok";
    private static final int    SMTP_CONNECT_TIMEOUT_MS = 3000;

    private final JdbcTemplate jdbcTemplate;
    private final DataSource   dataSource;
    private final CacheManager cacheManager;

    @Value("${spring.mail.host:smtp.resend.com}")
    private String mailHost;

    @Value("${spring.mail.port:587}")
    private int mailPort;

    /**
     * Runs all synthetic checks and returns an aggregated result.
     *
     * @return SyntheticHealthResult with per-check status and latencies
     */
    public SyntheticHealthResult runChecks() {
        long overallStart = System.currentTimeMillis();
        Map<String, CheckResult> checks = new LinkedHashMap<>();

        checks.put("database", checkDatabase());
        checks.put("cache",    checkCache());
        checks.put("email",    checkEmail());

        long totalLatencyMs = System.currentTimeMillis() - overallStart;
        boolean allUp = checks.values().stream().allMatch(r -> "UP".equals(r.status()));

        return new SyntheticHealthResult(
                allUp ? "UP" : "DEGRADED",
                Instant.now().toString(),
                checks,
                totalLatencyMs
        );
    }

    // -------------------------------------------------------------------------
    // Individual checks
    // -------------------------------------------------------------------------

    private CheckResult checkDatabase() {
        long start = System.currentTimeMillis();
        try (Connection conn = dataSource.getConnection()) {
            if (!conn.isValid(5)) {
                return CheckResult.down("Connection isValid() returned false", System.currentTimeMillis() - start);
            }
            Integer result = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            if (result == null || result != 1) {
                return CheckResult.down("SELECT 1 returned unexpected result", System.currentTimeMillis() - start);
            }
            return CheckResult.up(System.currentTimeMillis() - start);
        } catch (Exception e) {
            log.warn("[SyntheticHealth] database check failed: {}", e.getMessage());
            return CheckResult.down(e.getMessage(), System.currentTimeMillis() - start);
        }
    }

    private CheckResult checkCache() {
        long start = System.currentTimeMillis();
        try {
            // Use the first available cache; if none configured, skip gracefully
            var cache = cacheManager.getCacheNames().stream()
                    .findFirst()
                    .map(cacheManager::getCache)
                    .orElse(null);

            if (cache == null) {
                // No cache configured — not a failure, just skip
                return new CheckResult("SKIP", null, System.currentTimeMillis() - start);
            }

            cache.put(CACHE_TEST_KEY, CACHE_TEST_VALUE);
            var wrapper = cache.get(CACHE_TEST_KEY);
            cache.evict(CACHE_TEST_KEY);

            if (wrapper == null || !CACHE_TEST_VALUE.equals(wrapper.get())) {
                return CheckResult.down("Cache put/get round-trip failed", System.currentTimeMillis() - start);
            }
            return CheckResult.up(System.currentTimeMillis() - start);
        } catch (Exception e) {
            log.warn("[SyntheticHealth] cache check failed: {}", e.getMessage());
            return CheckResult.down(e.getMessage(), System.currentTimeMillis() - start);
        }
    }

    private CheckResult checkEmail() {
        long start = System.currentTimeMillis();
        if (mailHost == null || mailHost.isBlank()) {
            return new CheckResult("SKIP", "MAIL_HOST not configured", System.currentTimeMillis() - start);
        }
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(mailHost, mailPort), SMTP_CONNECT_TIMEOUT_MS);
            return CheckResult.up(System.currentTimeMillis() - start);
        } catch (Exception e) {
            log.warn("[SyntheticHealth] email check failed ({}:{}): {}", mailHost, mailPort, e.getMessage());
            return CheckResult.down(e.getMessage(), System.currentTimeMillis() - start);
        }
    }

    // -------------------------------------------------------------------------
    // Result DTOs (records — Java 17)
    // -------------------------------------------------------------------------

    public record CheckResult(String status, String error, long latencyMs) {
        static CheckResult up(long latencyMs) {
            return new CheckResult("UP", null, latencyMs);
        }
        static CheckResult down(String error, long latencyMs) {
            return new CheckResult("DOWN", error, latencyMs);
        }
    }

    public record SyntheticHealthResult(
            String status,
            String timestamp,
            Map<String, CheckResult> checks,
            long totalLatencyMs
    ) {}
}
