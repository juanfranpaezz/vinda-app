package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.EnrollmentStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Domain logic tests for FixedClassEnrollment entity.
 *
 * Covers: isExpiredPeriod, getNextPeriodStart/End (incl. null-periodEnd guard added 2026-04-23).
 */
@DisplayName("FixedClassEnrollment Entity")
class FixedClassEnrollmentTest {

    private FixedClassEnrollment buildEnrollment(LocalDate periodEnd) {
        return FixedClassEnrollment.builder()
                .id(1L)
                .periodStart(LocalDate.of(2026, 4, 1))
                .periodEnd(periodEnd)
                .status(EnrollmentStatus.ACTIVE)
                .build();
    }

    @Nested
    @DisplayName("isExpiredPeriod")
    class IsExpiredPeriod {

        @Test
        @DisplayName("returns false when periodEnd is null (null-safe guard)")
        void nullPeriodEndReturnsFalse() {
            FixedClassEnrollment e = buildEnrollment(null);
            assertThat(e.isExpiredPeriod()).isFalse();
        }

        @Test
        @DisplayName("returns true when today is after periodEnd")
        void expiredWhenPastEnd() {
            FixedClassEnrollment e = buildEnrollment(LocalDate.now().minusDays(1));
            assertThat(e.isExpiredPeriod()).isTrue();
        }

        @Test
        @DisplayName("returns false when today equals periodEnd (still within period)")
        void notExpiredOnEndDate() {
            FixedClassEnrollment e = buildEnrollment(LocalDate.now());
            assertThat(e.isExpiredPeriod()).isFalse();
        }

        @Test
        @DisplayName("returns false when periodEnd is in the future")
        void notExpiredWhenFuture() {
            FixedClassEnrollment e = buildEnrollment(LocalDate.now().plusDays(15));
            assertThat(e.isExpiredPeriod()).isFalse();
        }
    }

    @Nested
    @DisplayName("getNextPeriodStart / getNextPeriodEnd")
    class NextPeriod {

        @Test
        @DisplayName("returns day after periodEnd as next start")
        void nextStartIsDayAfterEnd() {
            LocalDate end = LocalDate.of(2026, 4, 30);
            FixedClassEnrollment e = buildEnrollment(end);
            assertThat(e.getNextPeriodStart()).isEqualTo(LocalDate.of(2026, 5, 1));
        }

        @Test
        @DisplayName("next period end is 1 month from next start minus 1 day")
        void nextEndIsOneMonthWindow() {
            LocalDate end = LocalDate.of(2026, 4, 30);
            FixedClassEnrollment e = buildEnrollment(end);
            // start = 2026-05-01, end = 2026-05-31
            assertThat(e.getNextPeriodEnd()).isEqualTo(LocalDate.of(2026, 5, 31));
        }

        @Test
        @DisplayName("throws IllegalStateException when periodEnd is null — one corrupt row must not silently renew to wrong date")
        void nullPeriodEndThrowsIllegalState() {
            // null-periodEnd guard (2026-04-23): DB schema says NOT NULL but legacy or corrupt rows
            // could arrive with null. IllegalStateException is intentional — the renewal batch
            // wraps each row in try/catch so one bad row does not abort the entire batch.
            FixedClassEnrollment e = buildEnrollment(null);
            assertThatThrownBy(e::getNextPeriodStart)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("null periodEnd");
        }
    }
}
