package com.vinda.vinda.model.dto.availability;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalTime;
import java.util.List;

/**
 * DTO para horarios agregados de profesionales que ofrecen un servicio en una sucursal.
 * Combina los horarios de todos los profesionales y muestra el rango agregado por día de la semana.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AggregatedScheduleDTO {
    
    /**
     * Lista de horarios por día de la semana.
     * Cada item representa el rango agregado (min start, max end) para ese día.
     */
    private List<WeekdayScheduleDTO> schedules;
}

