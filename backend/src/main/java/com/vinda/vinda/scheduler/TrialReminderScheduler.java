package com.vinda.vinda.scheduler;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.enums.SubscriptionStatus;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.service.EmailNotificationService;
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
 * Daily scheduler that sends conversion reminder emails to TRIAL companies (2026-04-21).
 *
 * Reminder schedule:
 *   - Day 23 (7 days until expiry): informational nudge — plenty of time to decide
 *   - Day 28 (3 days until expiry): moderate urgency — configure payment or lose access
 *   - Day 30 (1 day until expiry): high urgency — last call, suspends tomorrow
 *
 * Cron: 8 AM Buenos Aires time (business hours).
 * Rationale: 8AM gives the highest email open rate vs the 2AM technical cron used by
 * TrialExpiryScheduler. Staggering the two schedulers also prevents simultaneous
 * TRIAL table scans and makes logs distinguishable per run.
 *
 * Idempotency: MVP uses exact-day matching (daysUntilExpiry == N). Since the cron is
 * daily, duplicate sends within the same day are not possible under normal operation.
 * Future improvement: add trialReminder7dSentAt / 3dSentAt / 1dSentAt timestamp fields
 * for explicit idempotency guard if the cron is ever made more frequent.
 *
 * Testability: processCompany(company, now) is package-private and accepts an explicit
 * LocalDateTime parameter so unit tests can inject any fixed time without needing a
 * Spring context or Clock bean (same pattern as TrialExpiryScheduler).
 *
 * Global billing scheduler: intentionally queries ALL TRIAL companies regardless of
 * tenant context. Billing lifecycle enforcement is a platform-level concern, not
 * tenant-scoped (R-04 applies to tenant data access; scheduler is internal platform operation).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TrialReminderScheduler {

    private final CompanyRepository companyRepository;
    private final EmailNotificationService emailNotificationService;

    /**
     * Runs at 8 AM Buenos Aires time daily.
     * 8AM: business hours ensure highest email open rate for conversion reminders.
     * Staggered from TrialExpiryScheduler (2AM) to avoid lock contention on the TRIAL scan.
     */
    @Scheduled(cron = "0 0 8 * * *", zone = "America/Argentina/Buenos_Aires")
    @Transactional
    public void processTrialReminders() {
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        LocalDateTime now = TimezoneUtils.nowDateTimeFallback();
        List<Company> trialCompanies = companyRepository.findBySubscriptionStatus(SubscriptionStatus.TRIAL);

        log.info("[TrialReminderScheduler] Processing {} TRIAL companies at {}", trialCompanies.size(), now);

        for (Company company : trialCompanies) {
            try {
                processCompany(company, now);
            } catch (Exception e) {
                // Non-propagating — scheduler must continue processing remaining companies
                // even if a single company throws (same pattern as TrialExpiryScheduler).
                log.error("[TrialReminderScheduler] Error processing companyId={}: {}",
                        company.getId(), e.getMessage(), e);
            }
        }

        log.info("[TrialReminderScheduler] Trial reminder run complete");
    }

    /**
     * Evaluates a single TRIAL company and sends the appropriate reminder email
     * based on how many days remain until trialEndsAt.
     *
     * Package-private for unit testing — tests inject an explicit LocalDateTime
     * without needing a Spring context (no Clock bean required).
     *
     * @param company the TRIAL company to evaluate
     * @param now     the reference "current" time (injected for testability)
     */
    void processCompany(Company company, LocalDateTime now) {
        if (company.getTrialEndsAt() == null) {
            // Defensive: companies created before billing system had trialEndsAt; skip silently.
            // Do NOT suspend here — that's TrialExpiryScheduler's responsibility.
            log.warn("[TrialReminderScheduler] companyId={} has null trialEndsAt — skipping",
                    company.getId());
            return;
        }

        long daysUntilExpiry = ChronoUnit.DAYS.between(now, company.getTrialEndsAt());

        // PENTEST-B10 fix: Changed from exact-day match (==) to range check (<=) with sent flags.
        // Old: daysUntilExpiry == 7 → if scheduler misses day 23 (downtime), email never sent.
        // New: daysUntilExpiry <= 7 && !sent7d → catch-up next day, guaranteed delivery.
        // Idempotency via DB flags prevents duplicate sends across scheduler runs.

        if (daysUntilExpiry <= 7 && !Boolean.TRUE.equals(company.getTrialReminderSent7d())) {
            // Day 23 or earlier: 7 days remaining — informational nudge with pricing summary.
            // Tone is soft: one week is plenty of time, no pressure language.
            emailNotificationService.sendTrialReminder7Days(company);
            company.setTrialReminderSent7d(true);
            companyRepository.save(company);
            log.info("[TrialReminderScheduler] 7-day reminder sent for companyId={} (trialEndsAt={})",
                    company.getId(), company.getTrialEndsAt());

        } else if (daysUntilExpiry <= 3 && !Boolean.TRUE.equals(company.getTrialReminderSent3d())
                && Boolean.TRUE.equals(company.getTrialReminderSent7d())) {
            // Day 28 or earlier: 3 days remaining — moderate urgency, configure payment or lose access.
            // Progression guard: requires 7d already sent to ensure correct email order.
            emailNotificationService.sendTrialReminder3Days(company);
            company.setTrialReminderSent3d(true);
            companyRepository.save(company);
            log.info("[TrialReminderScheduler] 3-day reminder sent for companyId={} (trialEndsAt={})",
                    company.getId(), company.getTrialEndsAt());

        } else if (daysUntilExpiry <= 1 && !Boolean.TRUE.equals(company.getTrialReminderSent1d())
                && Boolean.TRUE.equals(company.getTrialReminderSent3d())) {
            // Day 30 or earlier: tomorrow (or today) the trial ends — last call, suspension is imminent.
            // Progression guard: requires 3d already sent to ensure correct email order.
            emailNotificationService.sendTrialReminderLastDay(company);
            company.setTrialReminderSent1d(true);
            companyRepository.save(company);
            log.info("[TrialReminderScheduler] 1-day (last-day) reminder sent for companyId={} (trialEndsAt={})",
                    company.getId(), company.getTrialEndsAt());

        } else if (daysUntilExpiry < 0) {
            // Already expired — TrialExpiryScheduler handles suspension at 2AM.
            // No reminder to send; log at debug to avoid noise.
            log.debug("[TrialReminderScheduler] companyId={} already past trialEndsAt — no reminder sent",
                    company.getId());
        }
        // All other days: no reminder scheduled. No action needed.
    }
}
