package com.vinda.vinda.model.dto.schedule;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO para editar un batch aplicando filtros.
 * Combina los filtros para seleccionar appointments y los cambios a aplicar.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BatchEditRequestDTO {
    
    /**
     * Filtros para seleccionar qué appointments del batch modificar.
     * Si es null, se aplica a todos los appointments del batch.
     */
    private BatchFilterDTO filters;
    
    /**
     * Cambios a aplicar a los appointments seleccionados.
     */
    private BatchUpdateDTO updates;
    
    /**
     * Si true, solo retorna un preview sin aplicar cambios.
     */
    @Builder.Default
    private Boolean previewOnly = false;
}

