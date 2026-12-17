package com.vinda.vinda.scheduler;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.enums.SubscriptionStatus;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.utils.TimezoneUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * B04 (2026-04-21): reverts PENDING_PAYMENT companies to CANCELLED when the MP webhook never
 * arrives (network partition, MP outage, webhook URL misconfigured).
 *
 * Why needed: the {@code /reactivate} endpoint sets PENDING_PAYMENT + kicks MP, then relies on
 * {@code preapproval.authorized} webhook to finish the transition. If that webhook is lost,
 * the company stays PENDING_PAYMENT forever — product access blocked by SuspensionGateFilter
 * and the owner cannot re-try reactivation (idempotency guard in reactivate() short-circuits).
 *
 * Threshold: 24h. MP webhooks typically arrive within minutes; a 24h silence means something
 * is broken. Reverting to CANCELLED unblocks the reactivate endpoint so the owner can retry.
 *
 * Safe to re-run: if the webhook arrives after revert, {@code handleWebhook#routeAction} sees
 * a CANCELLED company and logs a warning but still flips to ACTIVE (MP is source of truth for
 * payment). The only loss is a few seconds of ambiguity in the audit log.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PendingReactivationTimeoutScheduler {

    // 24h chosen as the timeout window. MP retry policy tops out much earlier (minutes -> hours),
    // so 24h guarantees the webhook is truly lost rather than just delayed. Shorter thresholds
    // (e.g. 1h) would racy with MP's own retry backoff.
    private static final long TIMEOUT_HOURS = 24;

    private final CompanyRepository companyRepository;

    /**
     * Runs daily at 04:00 BA time. Picked to be off-peak and outside the TrialExpiryScheduler
     * slot (02:00) so DB contention on the Company table is minimal.
     */
    @Scheduled(cron = "0 0 4 * * *", zone = "America/Argentina/Buenos_Aires")
    @Transactional
    public void revertStalePending() {
        LocalDateTime now = TimezoneUtils.nowDateTimeFallback();
        LocalDateTime cutoff = now.minusHours(TIMEOUT_HOURS);

        // Single query: find PENDING_PAYMENT companies with pendingReactivationAt < cutoff.
        // Using findBySubscriptionStatus + filter in Java — the set is expected to be tiny
        // (handful of companies mid-reactivate), so no index-specific query is needed.
        List<Company> pending = companyRepository.findBySubscriptionStatus(SubscriptionStatus.PENDING_PAYMENT);
        int reverted = 0;

        for (Company c : pending) {
            try {
                if (c.getPendingReactivationAt() != null && c.getPendingReactivationAt().isBefore(cutoff)) {
                    log.warn("[PendingReactivationTimeout] companyId={} stuck PENDING_PAYMENT since {} — reverting to CANCELLED",
                            c.getId(), c.getPendingReactivationAt());
                    c.setSubscriptionStatus(SubscriptionStatus.CANCELLED);
                    c.setPendingReactivationAt(null);
                    companyRepository.save(c);
                    reverted++;
                }
            } catch (Exception e) {
                // Continue on per-company failure — one stuck row must not block the whole run.
                log.error("[PendingReactivationTimeout] Error reverting companyId={}: {}",
                        c.getId(), e.getMessage(), e);
            }
        }

        log.info("[PendingReactivationTimeout] Run complete — reverted {} companies (scanned {})",
                reverted, pending.size());
    }
}
