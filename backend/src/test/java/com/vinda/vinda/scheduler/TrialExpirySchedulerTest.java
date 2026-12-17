package com.vinda.vinda.scheduler;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.SubscriptionStatus;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.service.EmailNotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for TrialExpiryScheduler — verifies suspension boundary behavior.
 *
 * After 2026-04-21 refactor: TrialExpiryScheduler only handles TRIAL → SUSPENDED transition.
 * Reminder emails (7d/3d/1d) are now handled by TrialReminderScheduler.
 * Tests verify that reminders are NOT sent from this class and suspension fires at daysUntil < 0.
 *
 * processCompany() is package-private and accepts an explicit LocalDateTime parameter,
 * so tests are fully deterministic without needing a Spring context or Clock bean (D3 2026-04-19).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("TrialExpiryScheduler — suspension boundary tests")
class TrialExpirySchedulerTest {

    @Mock private CompanyRepository companyRepository;
    @Mock private EmailNotificationService emailNotificationService;

    @InjectMocks
    private TrialExpiryScheduler scheduler;

    /** Canonical "now" for all tests: 2026-05-20T02:00:00 (scheduler run time at 2AM AR). */
    private static final LocalDateTime FIXED_NOW = LocalDateTime.of(2026, 5, 20, 2, 0, 0);

    private Company testCompany;

    @BeforeEach
    void setUp() {
        UserAccount owner = UserAccount.builder()
                .id(1L)
                .email("owner@example.com")
                .fullName("Test Owner")
                .passwordHash("hash")
                .isActive(true)
                .emailVerified(true)
                .build();

        testCompany = Company.builder()
                .id(100L)
                .name("Test Company")
                .owner(owner)
                .subscriptionStatus(SubscriptionStatus.TRIAL)
                .build();
    }

    // ── Test 1: Day 28 — 3 days remaining: no action (reminders in TrialReminderScheduler) ──

    @Test
    @DisplayName("Day 28 (daysUntil=3): no action — reminders are TrialReminderScheduler's job")
    void day28_noAction_remindersNotHere() {
        // Reminders for 3d/1d/7d were moved to TrialReminderScheduler (2026-04-21).
        // ExpiryScheduler must NOT send them to avoid duplicate emails.
        testCompany.setTrialEndsAt(FIXED_NOW.plusDays(3));

        scheduler.processCompany(testCompany, FIXED_NOW);

        verifyNoInteractions(emailNotificationService);
        verifyNoInteractions(companyRepository);
        assertEquals(SubscriptionStatus.TRIAL, testCompany.getSubscriptionStatus());
    }

    // ── Test 2: Day 30 — 1 day remaining: no action (reminder in TrialReminderScheduler) ────

    @Test
    @DisplayName("Day 30 (daysUntil=1): no action — last-day reminder is TrialReminderScheduler's job")
    void day30_noAction_lastDayReminderNotHere() {
        testCompany.setTrialEndsAt(FIXED_NOW.plusDays(1));

        scheduler.processCompany(testCompany, FIXED_NOW);

        verifyNoInteractions(emailNotificationService);
        verifyNoInteractions(companyRepository);
        assertEquals(SubscriptionStatus.TRIAL, testCompany.getSubscriptionStatus());
    }

    // ── Test 3: Day 31 — exactly 0 days until expiry (boundary) ─────────────

    @Test
    @DisplayName("Day 31 (daysUntil=0): no action — suspension triggers only when daysUntil < 0")
    void day31Boundary_noAction() {
        // trialEndsAt = now exactly → DAYS.between(now, now) = 0 → no branch matches.
        // D3 2026-04-19: cron at 2AM so trialEndsAt=midnight-of-day31 will have daysUntil=-1
        // when the scheduler runs. daysUntil=0 means expiry is today (within hours), not past.
        testCompany.setTrialEndsAt(FIXED_NOW);

        scheduler.processCompany(testCompany, FIXED_NOW);

        verifyNoInteractions(emailNotificationService);
        verifyNoInteractions(companyRepository);
        assertEquals(SubscriptionStatus.TRIAL, testCompany.getSubscriptionStatus());
    }

    // ── Test 4: Day 32 — -1 days (past expiry): suspend ─────────────────────

    @Test
    @DisplayName("Day 32 (daysUntil=-1): status flips to SUSPENDED and sendTrialSuspended called")
    void day32_suspendsAndSendsEmail() {
        // trialEndsAt = now - 1 day → daysUntilExpiry = -1 → suspension triggered
        testCompany.setTrialEndsAt(FIXED_NOW.minusDays(1));

        scheduler.processCompany(testCompany, FIXED_NOW);

        assertEquals(SubscriptionStatus.SUSPENDED, testCompany.getSubscriptionStatus());
        verify(companyRepository).save(testCompany);
        verify(emailNotificationService).sendTrialSuspended(testCompany);
        verifyNoMoreInteractions(emailNotificationService);
    }

    // ── Test 5: null trialEndsAt — defensive skip ─────────────────────────────

    @Test
    @DisplayName("Null trialEndsAt: skipped silently, no email, no status change")
    void nullTrialEndsAt_skipped() {
        testCompany.setTrialEndsAt(null);

        scheduler.processCompany(testCompany, FIXED_NOW);

        verifyNoInteractions(emailNotificationService);
        verifyNoInteractions(companyRepository);
        assertEquals(SubscriptionStatus.TRIAL, testCompany.getSubscriptionStatus());
    }

    // ── Test 6: processTrialExpiry — only suspends, no reminders sent ─────────

    @Test
    @DisplayName("processCompany batch: suspends expired, ignores non-expired — no reminders emitted")
    void processCompany_batch_onlySuspendsExpired() {
        // Expired company: must be suspended + sendTrialSuspended called
        Company companySuspend = Company.builder()
                .id(200L).name("Suspend Co")
                .owner(testCompany.getOwner())
                .subscriptionStatus(SubscriptionStatus.TRIAL)
                .trialEndsAt(FIXED_NOW.minusDays(1))   // already past (daysUntil = -1)
                .build();
        // 3-day company: must NOT receive any email here (reminders are TrialReminderScheduler's)
        Company companyNotExpired = Company.builder()
                .id(201L).name("Remind Co")
                .owner(testCompany.getOwner())
                .subscriptionStatus(SubscriptionStatus.TRIAL)
                .trialEndsAt(FIXED_NOW.plusDays(3))    // 3 days left (daysUntil = 3)
                .build();

        scheduler.processCompany(companySuspend, FIXED_NOW);
        scheduler.processCompany(companyNotExpired, FIXED_NOW);

        assertEquals(SubscriptionStatus.SUSPENDED, companySuspend.getSubscriptionStatus());
        verify(companyRepository).save(companySuspend);
        verify(emailNotificationService).sendTrialSuspended(companySuspend);
        // No reminder email for the non-expired company — that's TrialReminderScheduler's job
        verifyNoMoreInteractions(emailNotificationService);
        assertEquals(SubscriptionStatus.TRIAL, companyNotExpired.getSubscriptionStatus());
    }
}
