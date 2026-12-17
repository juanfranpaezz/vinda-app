package com.vinda.vinda.model.dto.schedule;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO de preview antes de guardar/eliminar horarios.
 * Muestra cuántos slots/días se verán afectados.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RoomSchedulePreviewDTO {
    
    private Integer totalDays;
    private Integer totalSlots;
    private String message;
}

