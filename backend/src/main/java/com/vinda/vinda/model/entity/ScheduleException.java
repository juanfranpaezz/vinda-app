package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.ScheduleExceptionRecurrenceType;
import com.vinda.vinda.model.enums.ScheduleExceptionType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * Schedule exceptions for specific dates.
 * Allows professionals to add extra availability or block time slots
 * without modifying the base weekly schedule.
 *
 * Recurrence (added 2026-05-16, GAP MEDIO #8c):
 *   - When {@code recurrenceType} is null or NONE, the exception applies ONLY to {@code date}.
 *   - When recurrenceType is WEEKLY / BIWEEKLY / MONTHLY, {@code date} becomes the
 *     "anchor" (first occurrence) and the exception virtually expands to all dates
 *     matching the recurrence pattern up to {@code recurrenceEndDate} (or +1 year by default).
 *   - {@code daysOfWeek} is a CSV of {@link java.time.DayOfWeek} names (e.g. "WEDNESDAY,FRIDAY")
 *     that constrains WEEKLY/BIWEEKLY recurrence to specific weekdays. If null/blank, the
 *     recurrence uses the anchor date's weekday.
 *   - This is materialized lazily at availability calculation time — no rows are pre-generated.
 */
@Entity
@Table(name = "schedule_exceptions",
       uniqueConstraints = {
           @UniqueConstraint(columnNames = {"professional_id", "date", "start_time", "end_time", "type"})
       },
       indexes = {
           // R-DB-INDEX: Hot path — AvailabilityServiceImpl.buildAvailableRanges() step 2 fires this
           // on every slot availability request (35 calls per 7-day window on a 5-professional company).
           // The 5-column UniqueConstraint does NOT reliably substitute for this 2-column lookup index.
           @Index(name = "idx_schedule_exception_prof_date", columnList = "professional_id,date"),
           // Recurrence (2026-05-16): hot path also needs to find rows where recurrence_end_date
           // covers the target date (or is NULL = open-ended). Composite on (professional_id,
           // recurrence_end_date) speeds the OR-branch added to the new lookup query.
           @Index(name = "idx_schedule_exception_prof_recur_end", columnList = "professional_id,recurrence_end_date")
       })
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"professional"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ScheduleException {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "professional_id", nullable = false)
    private ProfessionalProfile professional;

    /**
     * Anchor date.
     * - For NONE: the only date the exception applies.
     * - For WEEKLY/BIWEEKLY/MONTHLY: the first occurrence (used to derive the pattern).
     */
    @Column(nullable = false)
    private LocalDate date;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ScheduleExceptionType type;

    @Column(nullable = false, name = "start_time")
    private LocalTime startTime;

    @Column(nullable = false, name = "end_time")
    private LocalTime endTime;

    @Column(name = "reason", columnDefinition = "TEXT")
    private String reason;

    /**
     * Recurrence type. Nullable in DB (legacy rows are treated as NONE).
     * NOTE (R-46): we DO NOT mark nullable=false here even though the application
     * always writes a value — legacy rows created before this column existed have
     * NULL and the helper {@code appliesOnDate} normalizes NULL → NONE.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "recurrence_type")
    private ScheduleExceptionRecurrenceType recurrenceType;

    /**
     * Last date the recurrence is active (inclusive). Nullable.
     * - NONE: must be null (or equal to date; the application keeps it null).
     * - Recurrent + null: open-ended; the application clamps virtual expansion to
     *   anchor + 1 year (see ScheduleExceptionRecurrenceHelper.DEFAULT_HORIZON_DAYS)
     *   to bound the cost of availability calculation. Document constraint at field level.
     */
    @Column(name = "recurrence_end_date")
    private LocalDate recurrenceEndDate;

    /**
     * CSV of DayOfWeek names for WEEKLY/BIWEEKLY recurrence to apply on multiple weekdays.
     * Example: "MONDAY,WEDNESDAY,FRIDAY". Null or blank = use anchor date's weekday.
     * Ignored for NONE and MONTHLY recurrenceType.
     */
    @Column(name = "days_of_week", length = 128)
    private String daysOfWeek;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    /**
     * Validation: endTime must be greater than startTime
     */
    @PrePersist
    @PreUpdate
    private void validateTimeRange() {
        if (endTime != null && startTime != null && !endTime.isAfter(startTime)) {
            throw new IllegalArgumentException(
                String.format("endTime must be greater than startTime for schedule exception on date %s", date)
            );
        }
        // Recurrence sanity: a recurrent exception must not have recurrenceEndDate before the anchor date.
        // We accept null (open-ended) and equal (single virtual occurrence = same as NONE but with type set).
        if (recurrenceType != null
                && recurrenceType != ScheduleExceptionRecurrenceType.NONE
                && recurrenceEndDate != null
                && date != null
                && recurrenceEndDate.isBefore(date)) {
            throw new IllegalArgumentException(
                String.format("recurrenceEndDate (%s) must be on or after the anchor date (%s)",
                              recurrenceEndDate, date)
            );
        }
    }
}
