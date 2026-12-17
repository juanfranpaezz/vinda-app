package com.vinda.vinda.model.dto.search;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * Response wrapper para búsquedas unificadas.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UnifiedSearchResponseDTO {
    
    /**
     * Lista de resultados
     */
    private List<SearchResultDTO> results;
    
    /**
     * Total de resultados encontrados (antes de paginación)
     */
    private Long totalResults;
    
    /**
     * Facets/contadores por tipo
     */
    private SearchFacetsDTO facets;
    
    /**
     * Query original
     */
    private String query;
    
    /**
     * Filtros aplicados
     */
    private Map<String, Object> appliedFilters;
    
    /**
     * Tiempo de ejecución en ms
     */
    private Long executionTimeMs;
}

