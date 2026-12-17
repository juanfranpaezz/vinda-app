package com.vinda.vinda.model.dto.search;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request DTO para búsquedas unificadas.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SearchRequestDTO {

    /**
     * Anonymized client identifier (IP hash or session token) injected by the controller for
     * reformulation detection in SearchMetrics. Marked @JsonIgnore so callers cannot inject
     * a fake clientId via the request body — only the server populates this field.
     * Vector-DB Analysis 2026-04-25 Rec 2 instrumentation.
     */
    @JsonIgnore
    private String clientId;

    
    /**
     * Query de búsqueda (texto libre)
     */
    private String query;
    
    /**
     * Filtro por tipo de resultado (opcional)
     * ALL, BRANCH, PROFESSIONAL, COMPANY
     */
    private String type;
    
    /**
     * Latitud del usuario (para cálculo de distancia)
     */
    private Double latitude;
    
    /**
     * Longitud del usuario (para cálculo de distancia)
     */
    private Double longitude;
    
    /**
     * Radio de búsqueda en kilómetros (default: ilimitado)
     */
    private Double radiusKm;
    
    /**
     * Filtro por rating mínimo
     */
    private Double minRating;
    
    /**
     * Ordenamiento: RELEVANCE, DISTANCE, RATING, NAME
     */
    private String sortBy;
    
    /**
     * Página (paginación)
     */
    private Integer page;
    
    /**
     * Tamaño de página
     */
    private Integer pageSize;
    
    /**
     * Solo mostrar con disponibilidad inmediata
     */
    private Boolean onlyAvailable;
}

