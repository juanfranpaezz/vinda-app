package com.vinda.vinda.model.dto.availability;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalTime;

/**
 * DTO para horarios de un día de la semana específico.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class WeekdayScheduleDTO {
    
    /**
     * Día de la semana (1=Lunes, 2=Martes, ..., 7=Domingo)
     */
    private Integer weekday;
    
    /**
     * Hora de inicio más temprana (agregada de todos los profesionales)
     */
    private LocalTime startTime;
    
    /**
     * Hora de fin más tardía (agregada de todos los profesionales)
     */
    private LocalTime endTime;
}

