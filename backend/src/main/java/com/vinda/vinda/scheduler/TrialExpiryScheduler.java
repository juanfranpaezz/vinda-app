package com.vinda.vinda.scheduler;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.enums.SubscriptionStatus;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.service.EmailNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.vinda.vinda.utils.TimezoneUtils;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Daily scheduler that enforces trial expiry (suspension) per D3 (2026-04-19).
 *
 * Responsibility: ONLY handles the TRIAL → SUSPENDED transition (day 31+).
 * Reminder emails (7d / 3d / 1d before expiry) are handled by TrialReminderScheduler
 * which runs separately at 8 AM Buenos Aires time (business hours, higher open rate).
 *
 * Separation rationale (2026-04-21):
 *   - Scheduler cron staggering avoids simultaneous TRIAL table scans (lock contention).
 *   - Reminders at 8AM (business hours) see higher open rates than 2AM technical crons.
 *   - Single-responsibility: expiry vs notification concerns are independent failure modes.
 *
 * Testability: processCompany(company, now) is package-private and accepts
 * an explicit LocalDateTime parameter so unit tests can inject any fixed time
 * without needing a Spring context or Clock bean.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TrialExpiryScheduler {

    private final CompanyRepository companyRepository;
    private final EmailNotificationService emailNotificationService;

    /**
     * Runs at 2 AM Buenos Aires time daily.
     * 2 AM ensures the day has fully rolled over before we evaluate expiry —
     * prevents borderline midnight race conditions for day-31 suspension (D3 2026-04-19).
     */
    @Scheduled(cron = "0 0 2 * * *", zone = "America/Argentina/Buenos_Aires")
    @Transactional
    public void processTrialExpiry() {
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        // @Scheduled already uses zone=AR, but LocalDateTime.now() would still use JVM UTC
        LocalDateTime now = TimezoneUtils.nowDateTimeFallback();
        List<Company> trialingCompanies = companyRepository.findBySubscriptionStatus(SubscriptionStatus.TRIAL);

        log.info("[TrialExpiryScheduler] Processing {} TRIAL companies at {}", trialingCompanies.size(), now);

        for (Company company : trialingCompanies) {
            try {
                processCompany(company, now);
            } catch (Exception e) {
                // Non-propagating per email service pattern — scheduler must continue processing remaining companies
                log.error("[TrialExpiryScheduler] Error processing companyId={}: {}", company.getId(), e.getMessage(), e);
            }
        }

        log.info("[TrialExpiryScheduler] Trial expiry run complete");
    }

    /**
     * Evaluates a single company's trial status and suspends if expired.
     * Reminder emails (7d/3d/1d) are NOT sent here — see TrialReminderScheduler.
     *
     * Package-private for unit testing — tests inject an explicit LocalDateTime
     * without needing a Spring context (no Clock bean required).
     */
    void processCompany(Company company, LocalDateTime now) {
        if (company.getTrialEndsAt() == null) {
            // Defensive: companies created before billing system had trialEndsAt; skip silently
            log.warn("[TrialExpiryScheduler] companyId={} has null trialEndsAt — skipping", company.getId());
            return;
        }

        long daysUntilExpiry = ChronoUnit.DAYS.between(now, company.getTrialEndsAt());

        if (daysUntilExpiry < 0) {
            // Day 31+: suspend immediately.
            // No grace period per D3 2026-04-19 — hard suspension. Login allowed but UI
            // blocked via SuspendedAccountModal on the frontend (Fase H).
            // Idempotency: once flipped to SUSPENDED this company is excluded from future
            // TRIAL scans — findBySubscriptionStatus(TRIAL) will not return it again.
            company.setSubscriptionStatus(SubscriptionStatus.SUSPENDED);
            companyRepository.save(company);
            emailNotificationService.sendTrialSuspended(company);
            log.info("[TrialExpiryScheduler] companyId={} SUSPENDED (trialEndsAt={})", company.getId(), company.getTrialEndsAt());
        }
        // Reminders handled by TrialReminderScheduler (8AM) — not duplicated here.
    }
}
