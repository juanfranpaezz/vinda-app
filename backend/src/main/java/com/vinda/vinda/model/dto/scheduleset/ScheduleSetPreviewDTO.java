package com.vinda.vinda.model.dto.scheduleset;

import com.vinda.vinda.model.dto.schedule.ScheduleBlockDTO;
import com.vinda.vinda.model.enums.Weekday;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * DTO para vista previa antes de crear un Schedule Set.
 * Muestra cuántos bloques se generarían sin persistir datos.
 * 
 * @author Staff Engineer
 * @since 2026-01-05
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ScheduleSetPreviewDTO {
    
    private Integer totalBlocks;
    private Map<Weekday, Integer> blocksByDay; // weekday -> count
    private String summary; // "40 bloques generados: Lun-Vie 9:00-18:00"
    private List<ScheduleBlockDTO> sampleBlocks; // Primeros 5 bloques como ejemplo
}

