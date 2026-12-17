package com.vinda.vinda.model.dto.schedule;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * DTO de respuesta para preview de edición de batch.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BatchEditPreviewDTO {
    
    /**
     * Cantidad de appointments que serán modificados.
     */
    private Integer appointmentsToModify;
    
    /**
     * Cantidad de appointments que no serán modificados (no cumplen filtros).
     */
    private Integer appointmentsUnchanged;
    
    /**
     * Cantidad de appointments que están reservados y no pueden ser modificados.
     */
    private Integer appointmentsBooked;
    
    /**
     * Warnings sobre posibles conflictos.
     */
    private List<String> warnings;
    
    /**
     * Errores que impiden la operación.
     */
    private List<String> errors;
    
    /**
     * Si true, la operación puede proceder sin conflictos.
     */
    private Boolean canProceed;
    
    /**
     * Mensaje descriptivo del resultado.
     */
    private String message;
}

