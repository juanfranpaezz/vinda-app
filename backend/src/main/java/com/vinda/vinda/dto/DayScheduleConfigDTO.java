package com.vinda.vinda.dto;

import com.vinda.vinda.model.enums.Weekday;
import jakarta.validation.constraints.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalTime;

/**
 * DTO para configuración de horarios de un día específico en un patrón.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DayScheduleConfigDTO {

    @NotNull(message = "El día de la semana es obligatorio")
    private Weekday weekday;

    @NotNull(message = "La hora de inicio es obligatoria")
    private LocalTime startTime;

    @NotNull(message = "La hora de fin es obligatoria")
    private LocalTime endTime;

    /**
     * Valida que endTime sea posterior a startTime.
     */
    @AssertTrue(message = "La hora de fin debe ser posterior a la hora de inicio")
    public boolean isValidTimeRange() {
        if (startTime == null || endTime == null) {
            return true; // Dejar que @NotNull maneje nulls
        }
        return endTime.isAfter(startTime);
    }

    /**
     * Calcula la duración total del día en minutos.
     */
    public long getDurationInMinutes() {
        if (startTime == null || endTime == null) {
            return 0;
        }
        return java.time.Duration.between(startTime, endTime).toMinutes();
    }
}

