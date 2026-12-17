package com.vinda.vinda.dto;

import com.vinda.vinda.model.enums.Weekday;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalTime;

/**
 * DTO para representar un bloque de horario.
 * Usado para definir disponibilidad semanal de profesionales.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ScheduleBlockDTO {

    private Long id;

    /**
     * Día de la semana (MONDAY, TUESDAY, ..., SUNDAY)
     */
    @NotNull(message = "El día de la semana es obligatorio")
    private Weekday weekday;

    /**
     * Hora de inicio del bloque
     */
    @NotNull(message = "La hora de inicio es obligatoria")
    private LocalTime startTime;

    /**
     * Hora de fin del bloque
     */
    @NotNull(message = "La hora de fin es obligatoria")
    private LocalTime endTime;

    /**
     * Duración de cada slot en minutos (opcional)
     */
    private Integer slotDurationMinutes;
}

