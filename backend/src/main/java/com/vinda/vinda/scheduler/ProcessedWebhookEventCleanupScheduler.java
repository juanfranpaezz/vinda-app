package com.vinda.vinda.scheduler;

import com.vinda.vinda.repository.ProcessedWebhookEventRepository;
import com.vinda.vinda.utils.TimezoneUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * B04 adjustment #2 housekeeping (2026-04-21): deletes old ProcessedWebhookEvent rows.
 *
 * Why 30-day TTL: MP's webhook retry window is ~24h. Any webhook retried after 30 days is not
 * a legitimate retry — it would be a bug or replay attack, and the signature timestamp check
 * (5-min replay window in verifySignature) would reject it anyway. Keeping 30 days of rows
 * gives a comfortable audit buffer without the table growing unbounded.
 *
 * Volume estimate: ~1 webhook per company per month in steady state * hundreds of tenants
 * = low thousands of rows/month. Without cleanup the table would pass 100K rows/year,
 * making the uniqueness-lookup on every webhook progressively slower.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ProcessedWebhookEventCleanupScheduler {

    // Matches the "MP retry window of ~24h + generous buffer for audit" heuristic.
    // Tighter (7d) would lose audit trail too fast; looser (90d) grows the table unnecessarily.
    private static final long RETENTION_DAYS = 30;

    private final ProcessedWebhookEventRepository processedWebhookEventRepository;

    /**
     * Runs daily at 05:00 BA time — off-peak, after PendingReactivationTimeoutScheduler (04:00)
     * so log streams are easy to read chronologically during incidents.
     */
    @Scheduled(cron = "0 0 5 * * *", zone = "America/Argentina/Buenos_Aires")
    @Transactional
    public void cleanup() {
        LocalDateTime cutoff = TimezoneUtils.nowDateTimeFallback().minusDays(RETENTION_DAYS);
        try {
            int deleted = processedWebhookEventRepository.deleteByProcessedAtBefore(cutoff);
            log.info("[ProcessedWebhookEventCleanup] Deleted {} rows older than {} (retention={}d)",
                    deleted, cutoff, RETENTION_DAYS);
        } catch (Exception e) {
            // Do not throw — cleanup failures should not crash the scheduler thread.
            log.error("[ProcessedWebhookEventCleanup] Cleanup failed: {}", e.getMessage(), e);
        }
    }
}
