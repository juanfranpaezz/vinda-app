package com.vinda.vinda.service.schedule;

import com.vinda.vinda.model.entity.ScheduleException;
import com.vinda.vinda.model.enums.ScheduleExceptionRecurrenceType;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * Stateless helper for evaluating whether a {@link ScheduleException} applies on a target date,
 * given its recurrence pattern. Extracted to a dedicated class so the rule is unit-testable
 * in isolation and shared by all 3 availability services (AvailabilityServiceImpl,
 * BranchAvailabilityServiceImpl, RoomAvailabilityServiceImpl — the last one does not consume
 * ScheduleException directly but the helper is available for future use).
 *
 * Created 2026-05-16 for GAP MEDIO #8c (recurrent absences).
 */
public final class ScheduleExceptionRecurrenceHelper {

    /**
     * Maximum horizon for open-ended recurrences (recurrenceEndDate IS NULL).
     * Bounds the search at 1 year past the anchor date to keep availability calculation O(1)-ish.
     * Documented at entity level — keep in sync with ScheduleException.recurrenceEndDate javadoc.
     */
    public static final int DEFAULT_HORIZON_DAYS = 365;

    private ScheduleExceptionRecurrenceHelper() {
        // utility class — no instances
    }

    /**
     * Returns true if {@code exception} applies on {@code targetDate} given its recurrence pattern.
     *
     * Branches:
     *   - recurrenceType == null OR NONE: applies iff exception.date == targetDate (legacy semantics).
     *   - WEEKLY: applies iff targetDate is within [anchor, effectiveEnd] AND
     *             targetDate.dayOfWeek matches the daysOfWeek set (or anchor's weekday if unset).
     *   - BIWEEKLY: WEEKLY constraints + week-parity check between anchor and targetDate.
     *   - MONTHLY: applies iff targetDate is within [anchor, effectiveEnd] AND
     *              targetDate.dayOfMonth == anchor.dayOfMonth.
     *
     * Defensive: tolerates null fields gracefully — returns false rather than NPE.
     */
    public static boolean appliesOnDate(ScheduleException exception, LocalDate targetDate) {
        if (exception == null || targetDate == null || exception.getDate() == null) {
            return false;
        }
        ScheduleExceptionRecurrenceType type = exception.getRecurrenceType();

        // Back-compat: null recurrenceType = NONE (legacy rows pre-2026-05-16).
        if (type == null || type == ScheduleExceptionRecurrenceType.NONE) {
            return exception.getDate().equals(targetDate);
        }

        LocalDate anchor = exception.getDate();
        // Target before the anchor never matches a recurrence.
        if (targetDate.isBefore(anchor)) {
            return false;
        }

        LocalDate effectiveEnd = effectiveEnd(exception);
        // Target after the effective end date never matches.
        if (targetDate.isAfter(effectiveEnd)) {
            return false;
        }

        return switch (type) {
            case WEEKLY -> matchesWeekly(exception, targetDate);
            case BIWEEKLY -> matchesBiweekly(exception, anchor, targetDate);
            case MONTHLY -> targetDate.getDayOfMonth() == anchor.getDayOfMonth();
            case NONE -> exception.getDate().equals(targetDate); // unreachable; covered above
        };
    }

    /**
     * Computes the effective end date: explicit recurrenceEndDate when set, else anchor + DEFAULT_HORIZON_DAYS.
     * Bound applied: see DEFAULT_HORIZON_DAYS rationale at field level.
     */
    public static LocalDate effectiveEnd(ScheduleException exception) {
        if (exception.getRecurrenceEndDate() != null) {
            return exception.getRecurrenceEndDate();
        }
        return exception.getDate().plusDays(DEFAULT_HORIZON_DAYS);
    }

    private static boolean matchesWeekly(ScheduleException exception, LocalDate targetDate) {
        Set<DayOfWeek> allowedDays = parseDaysOfWeek(exception);
        return allowedDays.contains(targetDate.getDayOfWeek());
    }

    private static boolean matchesBiweekly(ScheduleException exception, LocalDate anchor, LocalDate targetDate) {
        // Same weekday filter as WEEKLY
        Set<DayOfWeek> allowedDays = parseDaysOfWeek(exception);
        if (!allowedDays.contains(targetDate.getDayOfWeek())) {
            return false;
        }
        // Parity check: the ISO week containing target must be an "on" week.
        // Reference frame: the ISO-week containing the anchor is week 0 (on).
        // We compute the difference in ISO-weeks (week-aligned, locale-independent) and accept
        // even values (0, 2, 4, ...). This handles multi-day biweekly correctly:
        //   anchor=Wed, daysOfWeek="WED,FRI" → both Wed and Fri of week 0 match, Wed/Fri of week 1 do not.
        // 14: biweekly cadence in days — but using ISO week boundaries to avoid the bug where
        // a Friday-anchor + Monday-target on the next calendar week could be misclassified.
        LocalDate anchorMonday = anchor.with(DayOfWeek.MONDAY);
        LocalDate targetMonday = targetDate.with(DayOfWeek.MONDAY);
        long weeksBetween = ChronoUnit.WEEKS.between(anchorMonday, targetMonday);
        return (weeksBetween % 2L) == 0L;
    }

    /**
     * Parses the CSV {@code daysOfWeek}; falls back to anchor weekday when null/blank/invalid.
     */
    private static Set<DayOfWeek> parseDaysOfWeek(ScheduleException exception) {
        String csv = exception.getDaysOfWeek();
        if (csv == null || csv.isBlank()) {
            return EnumSet.of(exception.getDate().getDayOfWeek());
        }
        EnumSet<DayOfWeek> set = EnumSet.noneOf(DayOfWeek.class);
        for (String token : csv.split(",")) {
            String trimmed = token.trim();
            if (trimmed.isEmpty()) continue;
            try {
                set.add(DayOfWeek.valueOf(trimmed.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException ignored) {
                // Skip unknown tokens silently — never throw from a read path.
            }
        }
        // If CSV had only garbage tokens, fall back to anchor weekday.
        if (set.isEmpty()) {
            return EnumSet.of(exception.getDate().getDayOfWeek());
        }
        return set;
    }

    /**
     * Returns true if the exception is "active on or after" {@code date} and could potentially
     * apply on {@code date} or any future date in its recurrence range. Used to bound DB queries
     * for the new lookup that includes recurrence — see ScheduleExceptionRepository.
     */
    public static boolean activeOn(ScheduleException exception, LocalDate date) {
        if (exception.getDate() == null) return false;
        // For NONE (or legacy null), it's active only on the exact date.
        ScheduleExceptionRecurrenceType type = exception.getRecurrenceType();
        if (type == null || type == ScheduleExceptionRecurrenceType.NONE) {
            return exception.getDate().equals(date);
        }
        // For recurrent: active if anchor <= date <= effectiveEnd
        if (date.isBefore(exception.getDate())) return false;
        return !date.isAfter(effectiveEnd(exception));
    }

    /**
     * Best-effort validator of a CSV daysOfWeek string. Returns true if all tokens are valid
     * DayOfWeek names (case-insensitive). Empty/null CSV is considered valid (means: use anchor).
     */
    public static boolean isValidDaysOfWeekCsv(String csv) {
        if (csv == null || csv.isBlank()) return true;
        for (String token : csv.split(",")) {
            String trimmed = token.trim();
            if (trimmed.isEmpty()) continue;
            try {
                DayOfWeek.valueOf(trimmed.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                return false;
            }
        }
        return true;
    }
}
