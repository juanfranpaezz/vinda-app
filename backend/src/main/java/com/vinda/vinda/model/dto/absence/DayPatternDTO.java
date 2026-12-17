package com.vinda.vinda.model.dto.absence;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.vinda.vinda.model.enums.Weekday;
import lombok.Builder;
import lombok.Data;

import java.time.LocalTime;

/**
 * DTO para un patrón de día dentro de una ausencia parcial (TIME_RANGE).
 */
@Data
@Builder
public class DayPatternDTO {

    private Weekday dayOfWeek;
    private Boolean allDay;

    @JsonFormat(pattern = "HH:mm")
    private LocalTime startTime;

    @JsonFormat(pattern = "HH:mm")
    private LocalTime endTime;
}
