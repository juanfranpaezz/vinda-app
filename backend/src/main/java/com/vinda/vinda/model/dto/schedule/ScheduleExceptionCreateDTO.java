package com.vinda.vinda.model.dto.schedule;

import com.vinda.vinda.model.enums.ScheduleExceptionRecurrenceType;
import com.vinda.vinda.model.enums.ScheduleExceptionType;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ScheduleExceptionCreateDTO {

    @NotNull(message = "La fecha es obligatoria")
    private LocalDate date;

    @NotNull(message = "El tipo es obligatorio")
    private ScheduleExceptionType type;

    @NotNull(message = "La hora de inicio es obligatoria")
    private LocalTime startTime;

    @NotNull(message = "La hora de fin es obligatoria")
    private LocalTime endTime;

    private String reason;

    /**
     * Recurrence type. Optional — null is treated as NONE (back-compat with older clients).
     * Added 2026-05-16 for GAP MEDIO #8c (recurrent absences).
     */
    private ScheduleExceptionRecurrenceType recurrenceType;

    /**
     * Last date the recurrence is active (inclusive). Null = open-ended; the service
     * clamps to anchor + 1 year for performance (see ScheduleExceptionRecurrenceHelper.DEFAULT_HORIZON_DAYS).
     */
    private LocalDate recurrenceEndDate;

    /**
     * CSV of DayOfWeek names for WEEKLY/BIWEEKLY (e.g. "MONDAY,WEDNESDAY,FRIDAY").
     * Null/blank = use the anchor date's weekday. Ignored for NONE and MONTHLY.
     */
    private String daysOfWeek;
}
