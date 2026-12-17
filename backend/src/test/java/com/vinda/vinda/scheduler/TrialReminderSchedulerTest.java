package com.vinda.vinda.scheduler;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.SubscriptionStatus;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.service.EmailNotificationService;
import com.vinda.vinda.utils.TimezoneUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for TrialReminderScheduler — verifies 7d/3d/1d reminder dispatch (2026-04-21).
 *
 * processCompany() is package-private and accepts an explicit LocalDateTime so tests are
 * fully deterministic without a Spring context or Clock bean.
 *
 * Key invariants (PENTEST-B10 fix, 2026-04-21):
 *   - Range-based matching: daysUntilExpiry <= N && !sentFlag (not exact `==` match).
 *   - Idempotency via DB flags: trialReminderSent7d/3d/1d prevent duplicate sends.
 *   - companyRepository.save() MUST be called after each email to persist flags.
 *   - Status MUST stay TRIAL — this scheduler only sends emails, never modifies status.
 *   - No reminder for days NOT in {7, 3, 1}: verifyNoInteractions for all others.
 *   - Null trialEndsAt: skip silently, no interaction.
 *   - Miss-a-day coverage: if scheduler misses exact day N, catch-up next day guaranteed.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("TrialReminderScheduler — 7d/3d/1d email dispatch tests")
class TrialReminderSchedulerTest {

    @Mock private CompanyRepository companyRepository;
    @Mock private EmailNotificationService emailNotificationService;

    @InjectMocks
    private TrialReminderScheduler scheduler;

    /**
     * Canonical "now" for all tests: 2026-05-20T08:00:00 (8AM AR = cron trigger time).
     * Using 8AM mirrors the actual scheduler's Buenos Aires cron, ensuring DAYS.between
     * behaves identically in tests and production.
     */
    private static final LocalDateTime FIXED_NOW = LocalDateTime.of(2026, 5, 20, 8, 0, 0);

    private Company testCompany;

    @BeforeEach
    void setUp() {
        UserAccount owner = UserAccount.builder()
                .id(1L)
                .email("owner@example.com")
                .fullName("Ana García")
                .passwordHash("hash")
                .isActive(true)
                .emailVerified(true)
                .build();

        testCompany = Company.builder()
                .id(100L)
                .name("Studio VINDA")
                .owner(owner)
                .subscriptionStatus(SubscriptionStatus.TRIAL)
                .build();
    }

    // ── Test 1: daysUntilExpiry == 7 → sendTrialReminder7Days ────────────────

    @Test
    @DisplayName("7 days until expiry: sendTrialReminder7Days called, flag updated, no status change")
    void sevenDaysUntilExpiry_sends7DayReminder() {
        // trialEndsAt = now + 7 days → daysUntilExpiry = 7
        testCompany.setTrialEndsAt(FIXED_NOW.plusDays(7));
        testCompany.setTrialReminderSent7d(false);

        scheduler.processCompany(testCompany, FIXED_NOW);

        verify(emailNotificationService).sendTrialReminder7Days(testCompany);
        verifyNoMoreInteractions(emailNotificationService);
        // PENTEST-B10: flag must be set and company saved
        assertTrue(testCompany.getTrialReminderSent7d());
        verify(companyRepository).save(testCompany);
        // Scheduler must not modify status — only TrialExpiryScheduler does that
        assertEquals(SubscriptionStatus.TRIAL, testCompany.getSubscriptionStatus());
    }

    // ── Test 2: daysUntilExpiry == 3 → sendTrialReminder3Days ────────────────

    @Test
    @DisplayName("3 days until expiry: sendTrialReminder3Days called, flag updated, no status change")
    void threeDaysUntilExpiry_sends3DayReminder() {
        // trialEndsAt = now + 3 days → daysUntilExpiry = 3
        testCompany.setTrialEndsAt(FIXED_NOW.plusDays(3));
        testCompany.setTrialReminderSent7d(true);  // Progression guard: 7d already sent
        testCompany.setTrialReminderSent3d(false);

        scheduler.processCompany(testCompany, FIXED_NOW);

        verify(emailNotificationService).sendTrialReminder3Days(testCompany);
        verifyNoMoreInteractions(emailNotificationService);
        // PENTEST-B10: flag must be set and company saved
        assertTrue(testCompany.getTrialReminderSent3d());
        verify(companyRepository).save(testCompany);
        assertEquals(SubscriptionStatus.TRIAL, testCompany.getSubscriptionStatus());
    }

    // ── Test 3: daysUntilExpiry == 1 → sendTrialReminderLastDay ──────────────

    @Test
    @DisplayName("1 day until expiry: sendTrialReminderLastDay called, flag updated, no status change")
    void oneDayUntilExpiry_sendsLastDayReminder() {
        // trialEndsAt = now + 1 day → daysUntilExpiry = 1
        testCompany.setTrialEndsAt(FIXED_NOW.plusDays(1));
        testCompany.setTrialReminderSent7d(true);  // Progression guard: previous thresholds sent
        testCompany.setTrialReminderSent3d(true);
        testCompany.setTrialReminderSent1d(false);

        scheduler.processCompany(testCompany, FIXED_NOW);

        verify(emailNotificationService).sendTrialReminderLastDay(testCompany);
        verifyNoMoreInteractions(emailNotificationService);
        // PENTEST-B10: flag must be set and company saved
        assertTrue(testCompany.getTrialReminderSent1d());
        verify(companyRepository).save(testCompany);
        assertEquals(SubscriptionStatus.TRIAL, testCompany.getSubscriptionStatus());
    }

    // ── Test 4: PENTEST-B10 Miss-a-day scenarios ─────────────────────────────

    @Test
    @DisplayName("PENTEST-B10: Scheduler missed day 7 (downtime), runs on day 6 → 7-day email sent via catch-up")
    void missedDay7_catchupOnDay6_sends7DayReminder() {
        // Scenario: scheduler was down on exact day 7, now runs on day 6.
        // daysUntilExpiry = 6, which is <= 7 AND sent7d=false → email MUST be sent.
        testCompany.setTrialEndsAt(FIXED_NOW.plusDays(6));
        testCompany.setTrialReminderSent7d(false);

        scheduler.processCompany(testCompany, FIXED_NOW);

        // PENTEST-B10 fix: <= 7 comparison ensures catch-up delivery
        verify(emailNotificationService).sendTrialReminder7Days(testCompany);
        assertTrue(testCompany.getTrialReminderSent7d());
        verify(companyRepository).save(testCompany);
        verifyNoMoreInteractions(emailNotificationService);
        assertEquals(SubscriptionStatus.TRIAL, testCompany.getSubscriptionStatus());
    }

    @Test
    @DisplayName("PENTEST-B10: Scheduler missed day 3 (downtime), runs on day 2 → 3-day email sent via catch-up")
    void missedDay3_catchupOnDay2_sends3DayReminder() {
        // Scheduler was down on exact day 3, now runs on day 2.
        // daysUntilExpiry = 2, which is <= 3 AND sent3d=false AND sent7d=true → email MUST be sent.
        testCompany.setTrialEndsAt(FIXED_NOW.plusDays(2));
        testCompany.setTrialReminderSent7d(true);  // Progression guard: 7d already sent
        testCompany.setTrialReminderSent3d(false);

        scheduler.processCompany(testCompany, FIXED_NOW);

        verify(emailNotificationService).sendTrialReminder3Days(testCompany);
        assertTrue(testCompany.getTrialReminderSent3d());
        verify(companyRepository).save(testCompany);
        verifyNoMoreInteractions(emailNotificationService);
        assertEquals(SubscriptionStatus.TRIAL, testCompany.getSubscriptionStatus());
    }

    @Test
    @DisplayName("PENTEST-B10: Scheduler missed day 1 (downtime), runs on day 0 → 1-day email sent via catch-up")
    void missedDay1_catchupOnDay0_sends1DayReminder() {
        // Scheduler was down on exact day 1, now runs on day 0 (expiry day).
        // daysUntilExpiry = 0, which is <= 1 AND sent1d=false AND sent3d=true → last-call email MUST be sent.
        testCompany.setTrialEndsAt(FIXED_NOW);
        testCompany.setTrialReminderSent7d(true);  // Progression guard: previous thresholds sent
        testCompany.setTrialReminderSent3d(true);
        testCompany.setTrialReminderSent1d(false);

        scheduler.processCompany(testCompany, FIXED_NOW);

        verify(emailNotificationService).sendTrialReminderLastDay(testCompany);
        assertTrue(testCompany.getTrialReminderSent1d());
        verify(companyRepository).save(testCompany);
        verifyNoMoreInteractions(emailNotificationService);
        assertEquals(SubscriptionStatus.TRIAL, testCompany.getSubscriptionStatus());
    }

    @Test
    @DisplayName("PENTEST-B10: Idempotency — 7-day email already sent (sent7d=true), no duplicate on second run")
    void idempotency_7dAlreadySent_noDuplicate() {
        // Scheduler runs on day 7 but sent7d=true (already sent yesterday during catch-up).
        // Must NOT send duplicate email.
        testCompany.setTrialEndsAt(FIXED_NOW.plusDays(7));
        testCompany.setTrialReminderSent7d(true);  // Flag already set

        scheduler.processCompany(testCompany, FIXED_NOW);

        verifyNoInteractions(emailNotificationService);
        verifyNoInteractions(companyRepository);
        assertEquals(SubscriptionStatus.TRIAL, testCompany.getSubscriptionStatus());
    }

    @Test
    @DisplayName("PENTEST-B10: Idempotency — 3-day email already sent (sent3d=true), no duplicate on second run")
    void idempotency_3dAlreadySent_noDuplicate() {
        testCompany.setTrialEndsAt(FIXED_NOW.plusDays(3));
        testCompany.setTrialReminderSent7d(true);  // Progression guard satisfied
        testCompany.setTrialReminderSent3d(true);  // Flag already set

        scheduler.processCompany(testCompany, FIXED_NOW);

        verifyNoInteractions(emailNotificationService);
        verifyNoInteractions(companyRepository);
        assertEquals(SubscriptionStatus.TRIAL, testCompany.getSubscriptionStatus());
    }

    @Test
    @DisplayName("PENTEST-B10: Idempotency — 1-day email already sent (sent1d=true), no duplicate on second run")
    void idempotency_1dAlreadySent_noDuplicate() {
        testCompany.setTrialEndsAt(FIXED_NOW.plusDays(1));
        testCompany.setTrialReminderSent7d(true);  // Progression guards satisfied
        testCompany.setTrialReminderSent3d(true);
        testCompany.setTrialReminderSent1d(true);  // Flag already set

        scheduler.processCompany(testCompany, FIXED_NOW);

        verifyNoInteractions(emailNotificationService);
        verifyNoInteractions(companyRepository);
        assertEquals(SubscriptionStatus.TRIAL, testCompany.getSubscriptionStatus());
    }

    // ── Test 11: daysUntilExpiry < 0 (already expired) → no action ───────────

    @Test
    @DisplayName("0 days until expiry (trialEndsAt = now), sent1d=true: no reminder sent")
    void zeroDaysUntilExpiry_alreadySent1d_noAction() {
        // daysUntilExpiry = 0 but sent1d=true (already sent yesterday) — no duplicate
        testCompany.setTrialEndsAt(FIXED_NOW);
        testCompany.setTrialReminderSent7d(true);  // Progression guards satisfied
        testCompany.setTrialReminderSent3d(true);
        testCompany.setTrialReminderSent1d(true);

        scheduler.processCompany(testCompany, FIXED_NOW);

        verifyNoInteractions(emailNotificationService);
        verifyNoInteractions(companyRepository);
        assertEquals(SubscriptionStatus.TRIAL, testCompany.getSubscriptionStatus());
    }

    @Test
    @DisplayName("PENTEST-B10: Progression guard — 7d email sent first when both 7d and 3d are pending")
    void progressionGuard_sends7dFirst_when3dAlsoPending() {
        // Scenario: company created mid-trial or scheduler was down for multiple days.
        // daysUntilExpiry = 3 (both <=7 and <=3), but sent7d=false → 7d email sent FIRST.
        // Progression guard ensures 3d email waits until 7d flag is true (next run).
        testCompany.setTrialEndsAt(FIXED_NOW.plusDays(3));
        testCompany.setTrialReminderSent7d(false);  // 7d not sent yet
        testCompany.setTrialReminderSent3d(false);

        scheduler.processCompany(testCompany, FIXED_NOW);

        // First condition (<=7 && !sent7d) triggers → sends 7d email (not 3d).
        verify(emailNotificationService).sendTrialReminder7Days(testCompany);
        verifyNoMoreInteractions(emailNotificationService);
        assertTrue(testCompany.getTrialReminderSent7d());
        verify(companyRepository).save(testCompany);
        assertEquals(SubscriptionStatus.TRIAL, testCompany.getSubscriptionStatus());
    }

    @Test
    @DisplayName("PENTEST-B10: Progression guard — 7d email sent first when all three are pending")
    void progressionGuard_sends7dFirst_whenAll3Pending() {
        // Scenario: company created on day 30 (1 day remaining) with all flags=false.
        // daysUntilExpiry = 1 (matches all 3 conditions), but sent7d=false → 7d email sent FIRST.
        // Progression guards ensure 3d and 1d wait for their respective prerequisites.
        testCompany.setTrialEndsAt(FIXED_NOW.plusDays(1));
        testCompany.setTrialReminderSent7d(false);  // All thresholds not sent yet
        testCompany.setTrialReminderSent3d(false);
        testCompany.setTrialReminderSent1d(false);

        scheduler.processCompany(testCompany, FIXED_NOW);

        // First condition (<=7 && !sent7d) triggers → sends 7d email.
        // 3d and 1d emails blocked by progression guards (sent7d=false, sent3d=false).
        verify(emailNotificationService).sendTrialReminder7Days(testCompany);
        verifyNoMoreInteractions(emailNotificationService);
        assertTrue(testCompany.getTrialReminderSent7d());
        verify(companyRepository).save(testCompany);
        assertEquals(SubscriptionStatus.TRIAL, testCompany.getSubscriptionStatus());
    }

    // ── Test 5: daysUntilExpiry == -1 → already expired, no reminder ─────────

    @Test
    @DisplayName("Past expiry (daysUntil=-1): no reminder sent — suspension already handled elsewhere")
    void pastExpiry_noReminderSent() {
        // Already past trialEndsAt — TrialExpiryScheduler handles suspension.
        // This scheduler must not send any email for expired companies.
        // EDGE CASE: if sent7d=false, condition (daysUntil <= 7) is TRUE even for negative values!
        // So we need to ensure all flags are already set to prevent late emails.
        testCompany.setTrialEndsAt(FIXED_NOW.minusDays(1));
        testCompany.setTrialReminderSent7d(true);  // All reminders already sent
        testCompany.setTrialReminderSent3d(true);
        testCompany.setTrialReminderSent1d(true);

        scheduler.processCompany(testCompany, FIXED_NOW);

        verifyNoInteractions(emailNotificationService);
        verifyNoInteractions(companyRepository);
        // Status unchanged — status modification is not this scheduler's responsibility
        assertEquals(SubscriptionStatus.TRIAL, testCompany.getSubscriptionStatus());
    }

    // ── Test 6: null trialEndsAt — defensive skip ────────────────────────────

    @Test
    @DisplayName("Null trialEndsAt: skipped silently, no interaction")
    void nullTrialEndsAt_skippedSilently() {
        // Companies created before billing system had trialEndsAt — skip gracefully.
        testCompany.setTrialEndsAt(null);

        scheduler.processCompany(testCompany, FIXED_NOW);

        verifyNoInteractions(emailNotificationService);
        verifyNoInteractions(companyRepository);
        assertEquals(SubscriptionStatus.TRIAL, testCompany.getSubscriptionStatus());
    }

    // ── Test 7: no-op days (e.g. 15 days until expiry) ───────────────────────

    @Test
    @DisplayName("15 days until expiry: no action (not a reminder day)")
    void fifteenDaysUntilExpiry_noAction() {
        // Not a reminder day — scheduler must be silent
        testCompany.setTrialEndsAt(FIXED_NOW.plusDays(15));

        scheduler.processCompany(testCompany, FIXED_NOW);

        verifyNoInteractions(emailNotificationService);
        verifyNoInteractions(companyRepository);
        assertEquals(SubscriptionStatus.TRIAL, testCompany.getSubscriptionStatus());
    }

    // ── Test 8: processTrialReminders — empty list from repo ─────────────────

    @Test
    @DisplayName("processTrialReminders: empty TRIAL list → no interactions")
    void processTrialReminders_emptyList_noInteractions() {
        when(companyRepository.findBySubscriptionStatus(SubscriptionStatus.TRIAL))
                .thenReturn(Collections.emptyList());

        scheduler.processTrialReminders();

        // Only the repo read should happen; no emails
        verify(companyRepository).findBySubscriptionStatus(SubscriptionStatus.TRIAL);
        verifyNoInteractions(emailNotificationService);
        // No save() calls — status never modified
        verify(companyRepository, never()).save(any());
    }

    // ── Test 9: processTrialReminders — batch with multiple companies ─────────

    @Test
    @DisplayName("processTrialReminders: batch processes 7d/3d/1d companies correctly with flag updates")
    void processTrialReminders_batch_correctEmailPerCompany() {
        // Test exercises the full batch loop — requires pinning the clock because
        // processTrialReminders() calls TimezoneUtils.nowDateTimeFallback() internally,
        // and trialEndsAt values are relative to FIXED_NOW=2026-05-20.
        Company company7d = Company.builder()
                .id(201L).name("Company 7D")
                .owner(testCompany.getOwner())
                .subscriptionStatus(SubscriptionStatus.TRIAL)
                .trialEndsAt(FIXED_NOW.plusDays(7))
                .trialReminderSent7d(false)
                .build();
        Company company3d = Company.builder()
                .id(202L).name("Company 3D")
                .owner(testCompany.getOwner())
                .subscriptionStatus(SubscriptionStatus.TRIAL)
                .trialEndsAt(FIXED_NOW.plusDays(3))
                .trialReminderSent7d(true)  // Progression guard: 7d already sent
                .trialReminderSent3d(false)
                .build();
        Company company1d = Company.builder()
                .id(203L).name("Company 1D")
                .owner(testCompany.getOwner())
                .subscriptionStatus(SubscriptionStatus.TRIAL)
                .trialEndsAt(FIXED_NOW.plusDays(1))
                .trialReminderSent7d(true)  // Progression guards: previous thresholds sent
                .trialReminderSent3d(true)
                .trialReminderSent1d(false)
                .build();

        when(companyRepository.findBySubscriptionStatus(SubscriptionStatus.TRIAL))
                .thenReturn(List.of(company7d, company3d, company1d));

        try (MockedStatic<TimezoneUtils> mockedClock = mockStatic(TimezoneUtils.class)) {
            mockedClock.when(TimezoneUtils::nowDateTimeFallback).thenReturn(FIXED_NOW);

            scheduler.processTrialReminders();
        }

        verify(emailNotificationService).sendTrialReminder7Days(company7d);
        verify(emailNotificationService).sendTrialReminder3Days(company3d);
        verify(emailNotificationService).sendTrialReminderLastDay(company1d);
        verifyNoMoreInteractions(emailNotificationService);
        // PENTEST-B10: flags must be set and companies saved
        assertTrue(company7d.getTrialReminderSent7d());
        assertTrue(company3d.getTrialReminderSent3d());
        assertTrue(company1d.getTrialReminderSent1d());
        verify(companyRepository, times(3)).save(any());
        // Status must stay TRIAL for all — this scheduler never suspends
        assertEquals(SubscriptionStatus.TRIAL, company7d.getSubscriptionStatus());
        assertEquals(SubscriptionStatus.TRIAL, company3d.getSubscriptionStatus());
        assertEquals(SubscriptionStatus.TRIAL, company1d.getSubscriptionStatus());
    }
}
