package com.vinda.vinda.model.dto.search;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Contadores de resultados por tipo.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SearchFacetsDTO {
    
    /**
     * Cantidad de sucursales encontradas
     */
    private Long branches;
    
    /**
     * Cantidad de profesionales encontrados
     */
    private Long professionals;
    
    /**
     * Cantidad de empresas encontradas
     */
    private Long companies;
    
    /**
     * Total (suma de todos)
     */
    private Long total;
}

