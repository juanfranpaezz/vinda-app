package com.vinda.vinda.dto;

import com.vinda.vinda.model.enums.Weekday;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * DTO de respuesta con los bloques generados desde un patrón.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SchedulePatternResponseDTO {

    private List<ScheduleBlockDTO> generatedBlocks;

    private Integer totalBlocks;

    private Map<Weekday, Integer> blocksByDay; // weekday -> count

    private String summary;

    /**
     * Indica si los bloques fueron aplicados directamente o requieren aprobación.
     */
    private Boolean appliedDirectly;
}

