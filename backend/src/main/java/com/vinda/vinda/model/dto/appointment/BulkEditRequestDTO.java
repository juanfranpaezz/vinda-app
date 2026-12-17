package com.vinda.vinda.model.dto.appointment;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * DTO para edición masiva de appointments basada en filtros.
 * Permite seleccionar appointments usando filtros y aplicar cambios en conjunto.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BulkEditRequestDTO {
    
    /**
     * Filtros para seleccionar qué appointments modificar.
     */
    private BulkEditFilterDTO filters;
    
    /**
     * Cambios a aplicar a los appointments seleccionados.
     */
    private BulkEditUpdateDTO updates;
}

