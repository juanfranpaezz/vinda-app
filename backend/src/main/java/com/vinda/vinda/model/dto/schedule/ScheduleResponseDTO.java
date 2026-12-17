package com.vinda.vinda.model.dto.schedule;

import com.vinda.vinda.model.enums.Weekday;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ScheduleResponseDTO {
    private Long id;
    private Weekday weekday;
    private LocalTime startTime;
    private LocalTime endTime;
    private Boolean isActive;
}

