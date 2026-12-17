package com.vinda.vinda.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for LoginAttemptService — per-account failed login lockout.
 *
 * Test cases:
 *   L-01: Fresh account is not locked
 *   L-02: 4 failures do not lock the account
 *   L-03: 5 failures lock the account (429 on next attempt)
 *   L-04: recordSuccess() clears the counter (unlock on successful login)
 *   L-05: clearFailures() admin-initiated unlock (PENTEST-03 fix)
 *   L-06: clearFailures() is case-insensitive (same as recordFailure/recordSuccess)
 *
 * @since 2026-04-18 (PENTEST-03 fix)
 */
@DisplayName("LoginAttemptService — per-account lockout and admin unlock")
class LoginAttemptServiceTest {

    private LoginAttemptService service;

    private static final String EMAIL = "owner@empresa.com";

    @BeforeEach
    void setUp() {
        service = new LoginAttemptService();
    }

    // ── L-01 ──────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("L-01: Fresh account is not locked")
    class FreshAccount {
        @Test
        void freshAccount_notLocked() {
            // Should not throw — no attempts recorded
            service.checkNotLocked(EMAIL);
        }
    }

    // ── L-02 ──────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("L-02: 4 failures do not lock the account")
    class FourFailures {
        @Test
        void fourFailures_notLocked() {
            for (int i = 0; i < 4; i++) {
                service.recordFailure(EMAIL);
            }
            // Should not throw — 4 < 5 (MAX_ATTEMPTS)
            service.checkNotLocked(EMAIL);
        }
    }

    // ── L-03 ──────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("L-03: 5 failures lock the account")
    class FiveFailuresLock {
        @Test
        void fiveFailures_accountLocked() {
            for (int i = 0; i < 5; i++) {
                service.recordFailure(EMAIL);
            }
            // 5th failure triggers lockout — next checkNotLocked must throw 429
            assertThatThrownBy(() -> service.checkNotLocked(EMAIL))
                    .isInstanceOf(ResponseStatusException.class)
                    .hasMessageContaining("bloqueada");
        }
    }

    // ── L-04 ──────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("L-04: recordSuccess() clears counter (unlock on successful login)")
    class RecordSuccessUnlocks {
        @Test
        void recordSuccess_afterLockout_allowsNextAttempt() {
            // Lock the account
            for (int i = 0; i < 5; i++) {
                service.recordFailure(EMAIL);
            }

            // Successful login clears the counter
            service.recordSuccess(EMAIL);

            // Should not throw anymore
            service.checkNotLocked(EMAIL);
        }
    }

    // ── L-05 ──────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("L-05: clearFailures() admin-initiated unlock (PENTEST-03 fix)")
    class AdminUnlock {
        @Test
        @DisplayName("Admin clears failures after lockout → account is unlocked immediately")
        void clearFailures_afterLockout_accountIsUnlocked() {
            // Lock the account
            for (int i = 0; i < 5; i++) {
                service.recordFailure(EMAIL);
            }

            // Verify it's locked
            assertThatThrownBy(() -> service.checkNotLocked(EMAIL))
                    .isInstanceOf(ResponseStatusException.class);

            // PENTEST-03 fix: admin clears failures
            service.clearFailures(EMAIL);

            // Should not throw — account is unlocked
            service.checkNotLocked(EMAIL);
        }
    }

    // ── L-06 ──────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("L-06: clearFailures() is case-insensitive")
    class ClearFailuresCaseInsensitive {
        @Test
        void clearFailures_uppercaseEmail_unlocksLowercaseKey() {
            // Record failures with lowercase email
            for (int i = 0; i < 5; i++) {
                service.recordFailure(EMAIL);
            }

            // Unlock with uppercase email (should normalize to lowercase)
            service.clearFailures(EMAIL.toUpperCase());

            // Should not throw — case-insensitive key lookup
            service.checkNotLocked(EMAIL);
        }
    }
}
