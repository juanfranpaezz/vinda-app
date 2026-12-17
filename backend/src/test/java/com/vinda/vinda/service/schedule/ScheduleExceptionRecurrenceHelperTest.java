package com.vinda.vinda.service.schedule;

import com.vinda.vinda.model.entity.ScheduleException;
import com.vinda.vinda.model.enums.ScheduleExceptionRecurrenceType;
import com.vinda.vinda.model.enums.ScheduleExceptionType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link ScheduleExceptionRecurrenceHelper}.
 * Pure logic — no Spring context required.
 *
 * Created 2026-05-16 for GAP MEDIO #8c (recurrent absences).
 */
@DisplayName("ScheduleExceptionRecurrenceHelper — recurrence pattern evaluation")
class ScheduleExceptionRecurrenceHelperTest {

    // Wed 2026-05-13 — common anchor reused across tests.
    private static final LocalDate WED_2026_05_13 = LocalDate.of(2026, 5, 13);

    private static ScheduleException buildException(LocalDate anchor,
                                                     ScheduleExceptionRecurrenceType type,
                                                     LocalDate recurrenceEnd,
                                                     String daysOfWeek) {
        return ScheduleException.builder()
                .date(anchor)
                .type(ScheduleExceptionType.BLOCKED)
                .startTime(LocalTime.of(18, 0))
                .endTime(LocalTime.of(20, 0))
                .recurrenceType(type)
                .recurrenceEndDate(recurrenceEnd)
                .daysOfWeek(daysOfWeek)
                .build();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Back-compat: null recurrenceType ≡ NONE (legacy rows)
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Back-compat (null recurrenceType)")
    class BackCompat {

        @Test
        @DisplayName("null recurrenceType behaves like NONE — applies only on exact anchor date")
        void nullRecurrenceType_appliesOnlyOnAnchor() {
            ScheduleException ex = ScheduleException.builder()
                    .date(WED_2026_05_13)
                    .type(ScheduleExceptionType.BLOCKED)
                    .startTime(LocalTime.of(18, 0))
                    .endTime(LocalTime.of(20, 0))
                    // recurrenceType deliberately null (legacy row)
                    .build();

            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, WED_2026_05_13)).isTrue();
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, WED_2026_05_13.plusDays(7))).isFalse();
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, WED_2026_05_13.minusDays(1))).isFalse();
        }

        @Test
        @DisplayName("NONE behaves the same as null")
        void noneRecurrenceType_appliesOnlyOnAnchor() {
            ScheduleException ex = buildException(WED_2026_05_13, ScheduleExceptionRecurrenceType.NONE, null, null);

            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, WED_2026_05_13)).isTrue();
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, WED_2026_05_13.plusDays(7))).isFalse();
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // WEEKLY
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("WEEKLY recurrence")
    class Weekly {

        @Test
        @DisplayName("WEEKLY without daysOfWeek matches anchor weekday up to end date")
        void weekly_anchorWeekday_matchesEveryWeek() {
            // Anchor Wednesday; end in 30 days → ~4 wednesdays.
            LocalDate end = WED_2026_05_13.plusDays(30);
            ScheduleException ex = buildException(WED_2026_05_13, ScheduleExceptionRecurrenceType.WEEKLY, end, null);

            // Same anchor → true
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, WED_2026_05_13)).isTrue();
            // +7 (next Wed) → true
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, WED_2026_05_13.plusDays(7))).isTrue();
            // +14 → true
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, WED_2026_05_13.plusDays(14))).isTrue();
            // +1 (Thursday) → false (different weekday)
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, WED_2026_05_13.plusDays(1))).isFalse();
            // After end date → false
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, end.plusDays(7))).isFalse();
            // Before anchor → false
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, WED_2026_05_13.minusDays(1))).isFalse();
        }

        @Test
        @DisplayName("WEEKLY with daysOfWeek=MON,WED,FRI matches those days only")
        void weekly_multipleDaysOfWeek() {
            // Anchor 2026-05-13 (Wed); MON+WED+FRI; 30 day window.
            ScheduleException ex = buildException(WED_2026_05_13,
                    ScheduleExceptionRecurrenceType.WEEKLY,
                    WED_2026_05_13.plusDays(30),
                    "MONDAY,WEDNESDAY,FRIDAY");

            // Wed (anchor) → true
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, WED_2026_05_13)).isTrue();
            // Fri 15 → true
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, LocalDate.of(2026, 5, 15))).isTrue();
            // Mon 18 → true
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, LocalDate.of(2026, 5, 18))).isTrue();
            // Tue 19 → false
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, LocalDate.of(2026, 5, 19))).isFalse();
            // Sat 16 → false
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, LocalDate.of(2026, 5, 16))).isFalse();
        }

        @Test
        @DisplayName("WEEKLY with NULL recurrenceEndDate uses default horizon (365 days)")
        void weekly_openEnded_usesHorizon() {
            ScheduleException ex = buildException(WED_2026_05_13,
                    ScheduleExceptionRecurrenceType.WEEKLY, null, null);

            // 6 months later (same weekday) → true (still within horizon)
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, WED_2026_05_13.plusDays(7 * 26))).isTrue();
            // 13 months later (>365 days) → false
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, WED_2026_05_13.plusDays(400))).isFalse();
        }

        @Test
        @DisplayName("Invalid daysOfWeek tokens are skipped, falling back to anchor weekday")
        void weekly_garbageCsv_fallbackToAnchor() {
            ScheduleException ex = buildException(WED_2026_05_13,
                    ScheduleExceptionRecurrenceType.WEEKLY,
                    WED_2026_05_13.plusDays(30),
                    "GARBAGE,XXX,");

            // Falls back to anchor's weekday (WED). Anchor → true, next Wed → true.
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, WED_2026_05_13)).isTrue();
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, WED_2026_05_13.plusDays(7))).isTrue();
            // Friday → false
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, WED_2026_05_13.plusDays(2))).isFalse();
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // BIWEEKLY
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("BIWEEKLY recurrence")
    class Biweekly {

        @Test
        @DisplayName("BIWEEKLY anchor + 14 days matches; +7 does not")
        void biweekly_evenWeeksOnly() {
            ScheduleException ex = buildException(WED_2026_05_13,
                    ScheduleExceptionRecurrenceType.BIWEEKLY,
                    WED_2026_05_13.plusDays(60), null);

            // Anchor → true (week 0)
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, WED_2026_05_13)).isTrue();
            // +7 (next Wed, week 1) → false
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, WED_2026_05_13.plusDays(7))).isFalse();
            // +14 (week 2, "on" week) → true
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, WED_2026_05_13.plusDays(14))).isTrue();
            // +28 (week 4, "on") → true
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, WED_2026_05_13.plusDays(28))).isTrue();
            // Wrong weekday on an "on" week → false
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, WED_2026_05_13.plusDays(15))).isFalse();
        }

        @Test
        @DisplayName("BIWEEKLY with multi-day CSV — both days of the on-week match, off-week skipped")
        void biweekly_multiDay() {
            ScheduleException ex = buildException(WED_2026_05_13,
                    ScheduleExceptionRecurrenceType.BIWEEKLY,
                    WED_2026_05_13.plusDays(60),
                    "WEDNESDAY,FRIDAY");

            // Week 0 Wed (anchor) → true
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, WED_2026_05_13)).isTrue();
            // Week 0 Fri → true
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, LocalDate.of(2026, 5, 15))).isTrue();
            // Week 1 Wed → false (off week)
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, LocalDate.of(2026, 5, 20))).isFalse();
            // Week 1 Fri → false (off week)
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, LocalDate.of(2026, 5, 22))).isFalse();
            // Week 2 Wed → true (on week)
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, LocalDate.of(2026, 5, 27))).isTrue();
            // Week 2 Fri → true (on week)
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, LocalDate.of(2026, 5, 29))).isTrue();
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // MONTHLY
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("MONTHLY recurrence")
    class Monthly {

        @Test
        @DisplayName("MONTHLY matches same day-of-month every month within window")
        void monthly_sameDayOfMonth() {
            // Anchor 13th of May; 6 month window
            LocalDate anchor = LocalDate.of(2026, 5, 13);
            ScheduleException ex = buildException(anchor,
                    ScheduleExceptionRecurrenceType.MONTHLY,
                    anchor.plusMonths(6), null);

            // 13/05 (anchor) → true
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, anchor)).isTrue();
            // 13/06 → true
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, LocalDate.of(2026, 6, 13))).isTrue();
            // 13/11 (within 6mo) → true
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, LocalDate.of(2026, 11, 13))).isTrue();
            // 14/06 → false
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, LocalDate.of(2026, 6, 14))).isFalse();
            // 13/12 → false (past end date anchor+6mo)
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, LocalDate.of(2026, 12, 13))).isFalse();
        }

        @Test
        @DisplayName("MONTHLY anchor day 31 — months with <31 days never match")
        void monthly_day31_february() {
            // Anchor March 31. Feb has only 28 → no Feb 31 exists, so we never check Feb.
            // This is a documented limitation: MONTHLY uses dayOfMonth equality, so day 31 only
            // applies to months that have day 31. April 30 ≠ March 31 → false (correct behaviour).
            LocalDate anchor = LocalDate.of(2026, 3, 31);
            ScheduleException ex = buildException(anchor,
                    ScheduleExceptionRecurrenceType.MONTHLY,
                    anchor.plusMonths(12), null);

            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, anchor)).isTrue();
            // April 30 → false (different dayOfMonth, even though it's "last day of April")
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, LocalDate.of(2026, 4, 30))).isFalse();
            // May 31 → true
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, LocalDate.of(2026, 5, 31))).isTrue();
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Defensive: null inputs
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Defensive null handling")
    class Defensive {

        @Test
        @DisplayName("null exception or null targetDate returns false (never NPE)")
        void nullsReturnFalse() {
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(null, WED_2026_05_13)).isFalse();

            ScheduleException ex = buildException(WED_2026_05_13, ScheduleExceptionRecurrenceType.WEEKLY, null, null);
            assertThat(ScheduleExceptionRecurrenceHelper.appliesOnDate(ex, null)).isFalse();
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // CSV validator
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("isValidDaysOfWeekCsv")
    class CsvValidator {

        @Test
        @DisplayName("null and blank are valid (means: use anchor weekday)")
        void nullAndBlankValid() {
            assertThat(ScheduleExceptionRecurrenceHelper.isValidDaysOfWeekCsv(null)).isTrue();
            assertThat(ScheduleExceptionRecurrenceHelper.isValidDaysOfWeekCsv("")).isTrue();
            assertThat(ScheduleExceptionRecurrenceHelper.isValidDaysOfWeekCsv("   ")).isTrue();
        }

        @Test
        @DisplayName("valid CSVs return true (case-insensitive)")
        void validCsvs() {
            assertThat(ScheduleExceptionRecurrenceHelper.isValidDaysOfWeekCsv("MONDAY")).isTrue();
            assertThat(ScheduleExceptionRecurrenceHelper.isValidDaysOfWeekCsv("monday,FRIDAY")).isTrue();
            assertThat(ScheduleExceptionRecurrenceHelper.isValidDaysOfWeekCsv("MONDAY,WEDNESDAY,FRIDAY")).isTrue();
        }

        @Test
        @DisplayName("invalid tokens return false")
        void invalidCsvs() {
            assertThat(ScheduleExceptionRecurrenceHelper.isValidDaysOfWeekCsv("FUNDAY")).isFalse();
            assertThat(ScheduleExceptionRecurrenceHelper.isValidDaysOfWeekCsv("MONDAY,FUNDAY")).isFalse();
            assertThat(ScheduleExceptionRecurrenceHelper.isValidDaysOfWeekCsv("123")).isFalse();
        }
    }
}
