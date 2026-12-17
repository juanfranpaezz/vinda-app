package com.vinda.vinda.dto;

import com.vinda.vinda.model.enums.Weekday;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalTime;

/**
 * DTO para representar un bloque de horario con su estado de ocupación.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ScheduleBlockWithStatusDTO {
    
    private Long id;
    
    private Weekday weekday;
    private LocalTime startTime;
    private LocalTime endTime;
    
    private Long companyId;
    private Long branchId;
    private Long roomId;
    
    /**
     * True si está activo.
     */
    private Boolean isActive;
}

