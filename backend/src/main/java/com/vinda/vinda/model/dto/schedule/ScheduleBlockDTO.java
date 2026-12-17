package com.vinda.vinda.model.dto.schedule;

import com.vinda.vinda.model.enums.Weekday;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ScheduleBlockDTO {
    
    @NotNull(message = "El día de la semana es obligatorio")
    private Weekday weekday;
    
    @NotNull(message = "La hora de inicio es obligatoria")
    private LocalTime startTime;
    
    @NotNull(message = "La hora de fin es obligatoria")
    private LocalTime endTime;
}

