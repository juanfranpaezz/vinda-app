package com.vinda.vinda.model.dto.schedule;

import com.vinda.vinda.model.enums.ScheduleExceptionRecurrenceType;
import com.vinda.vinda.model.enums.ScheduleExceptionType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ScheduleExceptionResponseDTO {
    private Long id;
    private LocalDate date;
    private ScheduleExceptionType type;
    private LocalTime startTime;
    private LocalTime endTime;
    private String reason;
    private LocalDateTime createdAt;
    // Recurrence (2026-05-16, GAP MEDIO #8c). Legacy rows have recurrenceType = null,
    // which clients SHOULD interpret as NONE for back-compat.
    private ScheduleExceptionRecurrenceType recurrenceType;
    private LocalDate recurrenceEndDate;
    private String daysOfWeek;
}
