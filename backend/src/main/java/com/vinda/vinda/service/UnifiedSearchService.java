package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.search.SearchRequestDTO;
import com.vinda.vinda.model.dto.search.UnifiedSearchResponseDTO;

/**
 * Servicio para búsqueda unificada multi-entidad.
 * Busca simultáneamente en sucursales, profesionales y empresas.
 */
public interface UnifiedSearchService {
    
    /**
     * Realiza una búsqueda unificada basada en el request.
     * 
     * @param request Parámetros de búsqueda
     * @return Resultados ordenados por relevancia
     */
    UnifiedSearchResponseDTO search(SearchRequestDTO request);
    
    /**
     * Calcula el score de relevancia para un resultado.
     * 
     * @param query Query original
     * @param name Nombre de la entidad
     * @param tags Tags asociados
     * @param rating Rating promedio
     * @param distance Distancia en km (puede ser null)
     * @return Score de 0 a 100
     */
    double calculateRelevanceScore(String query, String name, java.util.List<String> tags, 
                                   Double rating, Double distance);
}

