package com.vinda.vinda.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO para retornar resultado de actualización de horarios.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ScheduleUpdateResultDTO {
    
    /**
     * True si se actualizó directamente, false si se creó solicitud.
     */
    private Boolean updatedDirectly;
    
    /**
     * ID de la solicitud creada (si updatedDirectly = false).
     */
    private Long requestId;
    
    /**
     * Mensaje descriptivo del resultado.
     */
    private String message;
    
    /**
     * True si la operación fue exitosa.
     */
    private Boolean success;
}

