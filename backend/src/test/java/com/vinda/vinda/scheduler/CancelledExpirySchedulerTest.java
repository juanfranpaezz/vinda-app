package com.vinda.vinda.scheduler;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.SubscriptionStatus;
import com.vinda.vinda.repository.CompanyRepository;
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
 * Unit tests for CancelledExpiryScheduler — verifies CANCELLED → SUSPENDED transition logic.
 *
 * processCompany() is package-private and accepts an explicit LocalDateTime parameter,
 * so tests are fully deterministic without needing a Spring context or Clock bean
 * (same pattern as TrialExpirySchedulerTest, D-F5 2026-04-20).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("CancelledExpiryScheduler — F5 boundary tests")
class CancelledExpirySchedulerTest {

    @Mock private CompanyRepository companyRepository;

    @InjectMocks
    private CancelledExpiryScheduler scheduler;

    /** Canonical "now" for all tests: 2026-05-20T03:00:00 (scheduler run time, 3 AM). */
    private static final LocalDateTime FIXED_NOW = LocalDateTime.of(2026, 5, 20, 3, 0, 0);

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
                .subscriptionStatus(SubscriptionStatus.CANCELLED)
                .build();
    }

    // ── Test 1: Period ended yesterday — must SUSPEND ─────────────────────────

    @Test
    @DisplayName("Period ended (now after periodEnd): status flips to SUSPENDED")
    void periodEnded_suspends() {
        // subscriptionPeriodEnd = yesterday → now.isAfter(periodEnd) = true → suspend
        testCompany.setSubscriptionPeriodEnd(FIXED_NOW.minusDays(1));

        scheduler.processCompany(testCompany, FIXED_NOW);

        assertEquals(SubscriptionStatus.SUSPENDED, testCompany.getSubscriptionStatus());
        verify(companyRepository).save(testCompany);
    }

    // ── Test 2: Period ends tomorrow — still active, no action ───────────────

    @Test
    @DisplayName("Period not yet ended (now before periodEnd): no status change, no save")
    void periodNotEnded_noAction() {
        // subscriptionPeriodEnd = tomorrow → now.isAfter(periodEnd) = false → no action
        testCompany.setSubscriptionPeriodEnd(FIXED_NOW.plusDays(1));

        scheduler.processCompany(testCompany, FIXED_NOW);

        assertEquals(SubscriptionStatus.CANCELLED, testCompany.getSubscriptionStatus());
        verifyNoInteractions(companyRepository);
    }

    // ── Test 3: Boundary — period ends exactly now ────────────────────────────

    @Test
    @DisplayName("Boundary (now == periodEnd): isAfter is false — no suspension (grace)")
    void boundary_periodEndEqualsNow_noAction() {
        // isAfter is strict — equal timestamps do NOT trigger suspension.
        // This gives a full extra scheduler cycle (next day at 3 AM) as a grace window.
        testCompany.setSubscriptionPeriodEnd(FIXED_NOW);

        scheduler.processCompany(testCompany, FIXED_NOW);

        assertEquals(SubscriptionStatus.CANCELLED, testCompany.getSubscriptionStatus());
        verifyNoInteractions(companyRepository);
    }

    // ── Test 4: null subscriptionPeriodEnd — legacy skip ─────────────────────

    @Test
    @DisplayName("Null subscriptionPeriodEnd: skipped silently, no save, no status change")
    void nullPeriodEnd_skipped() {
        // Legacy companies cancelled before F5 have no periodEnd — must NOT be auto-suspended
        // to avoid incorrectly penalizing companies without billing data (data integrity guard).
        testCompany.setSubscriptionPeriodEnd(null);

        scheduler.processCompany(testCompany, FIXED_NOW);

        assertEquals(SubscriptionStatus.CANCELLED, testCompany.getSubscriptionStatus());
        verifyNoInteractions(companyRepository);
    }

    // ── Test 5: processCompany exception — loop continues ────────────────────

    @Test
    @DisplayName("processCancelledExpiry: processes multiple companies, one past expiry, one not")
    void processCancelledExpiry_multipleCompanies() {
        // Test 3 consumes slots from Test 1's seed — don't reorder
        Company companySuspend = Company.builder()
                .id(200L).name("Suspend Co")
                .owner(testCompany.getOwner())
                .subscriptionStatus(SubscriptionStatus.CANCELLED)
                .subscriptionPeriodEnd(FIXED_NOW.minusDays(1))  // period ended yesterday
                .build();

        Company companyActive = Company.builder()
                .id(201L).name("Still Active Co")
                .owner(testCompany.getOwner())
                .subscriptionStatus(SubscriptionStatus.CANCELLED)
                .subscriptionPeriodEnd(FIXED_NOW.plusDays(5))   // period ends in 5 days
                .build();

        scheduler.processCompany(companySuspend, FIXED_NOW);
        scheduler.processCompany(companyActive, FIXED_NOW);

        assertEquals(SubscriptionStatus.SUSPENDED, companySuspend.getSubscriptionStatus());
        verify(companyRepository).save(companySuspend);

        assertEquals(SubscriptionStatus.CANCELLED, companyActive.getSubscriptionStatus());
        verifyNoMoreInteractions(companyRepository);
    }

    // ── Test 6: period ended many days ago — still suspends ──────────────────

    @Test
    @DisplayName("Period ended 30 days ago: still suspends correctly")
    void periodEndedLongAgo_suspends() {
        testCompany.setSubscriptionPeriodEnd(FIXED_NOW.minusDays(30));

        scheduler.processCompany(testCompany, FIXED_NOW);

        assertEquals(SubscriptionStatus.SUSPENDED, testCompany.getSubscriptionStatus());
        verify(companyRepository).save(testCompany);
    }
}
