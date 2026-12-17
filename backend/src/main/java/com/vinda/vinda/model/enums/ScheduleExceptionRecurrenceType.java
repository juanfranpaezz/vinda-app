package com.vinda.vinda.model.enums;

/**
 * Recurrence type for {@link com.vinda.vinda.model.entity.ScheduleException}.
 *
 * - NONE: legacy single-date exception (the {@code date} field is the only occurrence).
 * - WEEKLY: repeats every week on the days listed in {@code daysOfWeek}
 *           (or, if absent, on the same dayOfWeek as the anchor {@code date}).
 * - BIWEEKLY: repeats every other week, on the same dayOfWeek as the anchor.
 * - MONTHLY: repeats every month on the same dayOfMonth as the anchor.
 *
 * Persisted as VARCHAR via @Enumerated(STRING). NULL in DB is treated as NONE
 * for backwards compatibility with rows created before this column existed.
 */
public enum ScheduleExceptionRecurrenceType {
    NONE,
    WEEKLY,
    BIWEEKLY,
    MONTHLY
}
