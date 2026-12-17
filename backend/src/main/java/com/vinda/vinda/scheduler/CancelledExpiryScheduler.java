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
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Daily scheduler that enforces the CANCELLED → SUSPENDED transition once the owner's
 * paid period ends.
 *
 * Lifecycle (from SubscriptionStatus javadoc):
 *   Owner cancels voluntarily: ACTIVE → CANCELLED (access until end of paid period).
 *   Paid period ends: CANCELLED → SUSPENDED (CancelledExpiryScheduler — this class).
 *
 * subscriptionPeriodEnd is set by OwnerBillingController#cancel at the moment of cancellation.
 * It marks the end of the last paid billing cycle — after this timestamp the owner no longer
 * has paid access.
 *
 * Testability: processCompany(company, now) is package-private and accepts an explicit
 * LocalDateTime parameter so unit tests can inject any fixed time without needing a
 * Spring context or Clock bean (same pattern as TrialExpiryScheduler).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CancelledExpiryScheduler {

    private final CompanyRepository companyRepository;

    /**
     * Runs at 3 AM Buenos Aires time daily.
     * 3 AM avoids collision with TrialExpiryScheduler which runs at 2 AM — both schedulers
     * query all companies and write to Company entity; staggering prevents lock contention
     * and makes logs distinguishable per run (D-F5 2026-04-20).
     *
     * Global billing scheduler: intentionally queries ALL CANCELLED companies regardless of
     * tenant context. Billing lifecycle enforcement is a platform-level concern, not tenant-scoped.
     * (R-04 applies to tenant data access; scheduler is internal platform operation.)
     */
    @Scheduled(cron = "0 0 3 * * *", zone = "America/Argentina/Buenos_Aires")
    @Transactional
    public void processCancelledExpiry() {
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        LocalDateTime now = TimezoneUtils.nowDateTimeFallback();
        List<Company> cancelledCompanies = companyRepository.findBySubscriptionStatus(SubscriptionStatus.CANCELLED);

        log.info("[CancelledExpiryScheduler] Processing {} CANCELLED companies at {}", cancelledCompanies.size(), now);

        for (Company company : cancelledCompanies) {
            try {
                processCompany(company, now);
            } catch (Exception e) {
                // Non-propagating — scheduler must continue processing remaining companies
                // even if a single company throws (same pattern as TrialExpiryScheduler).
                log.error("[CancelledExpiryScheduler] Error processing companyId={}: {}",
                        company.getId(), e.getMessage(), e);
            }
        }

        log.info("[CancelledExpiryScheduler] Cancelled expiry run complete");
    }

    /**
     * Evaluates a single company's cancelled status and transitions to SUSPENDED if the
     * paid period has ended.
     *
     * Package-private for unit testing — tests inject an explicit LocalDateTime without
     * needing a Spring context (no Clock bean required, same pattern as TrialExpiryScheduler).
     *
     * @param company the CANCELLED company to evaluate
     * @param now     the reference "current" time (injected for testability)
     */
    void processCompany(Company company, LocalDateTime now) {
        if (company.getSubscriptionPeriodEnd() == null) {
            // Legacy companies cancelled before F5 (2026-04-20) have no periodEnd set.
            // Skip rather than auto-suspend — suspending on null would incorrectly penalize
            // companies that cancelled before the field existed (data integrity guard).
            log.warn("[CancelledExpiryScheduler] companyId={} has null subscriptionPeriodEnd — skipping",
                    company.getId());
            return;
        }

        // PENTEST-B05: Data integrity check — detect cancel+reactivate loop exploitation.
        // Normal billing cycle: subscriptionPeriodEnd = subscriptionStartedAt + 30 days.
        // If periodEnd > startedAt + 30d, indicates manipulated cycle (likely B04 exploit:
        // user cancelled, then reactivated without payment, gaining +30d free access, repeat).
        // This does NOT block suspension — just flags the anomaly for investigation.
        if (company.getSubscriptionStartedAt() != null) {
            long daysSinceStart = ChronoUnit.DAYS.between(company.getSubscriptionStartedAt(), company.getSubscriptionPeriodEnd());
            if (daysSinceStart > 30) {
                log.warn("[CancelledExpiryScheduler] DATA INTEGRITY WARNING: companyId={} has subscriptionPeriodEnd {} days after subscriptionStartedAt — possible cancel+reactivate loop (PENTEST-B05). startedAt={}, periodEnd={}",
                        company.getId(), daysSinceStart, company.getSubscriptionStartedAt(), company.getSubscriptionPeriodEnd());
            }
        }

        if (now.isAfter(company.getSubscriptionPeriodEnd())) {
            // Paid period has ended — suspend.
            // Idempotency: once flipped to SUSPENDED this company is excluded from future
            // CANCELLED scans — findBySubscriptionStatus(CANCELLED) will not return it again.
            company.setSubscriptionStatus(SubscriptionStatus.SUSPENDED);
            companyRepository.save(company);
            log.info("[CancelledExpiryScheduler] companyId={} SUSPENDED (subscriptionPeriodEnd={})",
                    company.getId(), company.getSubscriptionPeriodEnd());
        } else {
            // Paid period still active — owner still has valid access. No action needed.
            log.debug("[CancelledExpiryScheduler] companyId={} still within paid period (ends {}), no action",
                    company.getId(), company.getSubscriptionPeriodEnd());
        }
    }
}
