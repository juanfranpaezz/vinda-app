package com.vinda.vinda.model.dto.search;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO base para resultados de búsqueda unificada.
 * Contiene campos comunes a todos los tipos de resultados.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SearchResultDTO {
    
    /**
     * Tipo de resultado: BRANCH, PROFESSIONAL, COMPANY
     */
    private SearchResultType type;
    
    /**
     * ID de la entidad
     */
    private Long id;
    
    /**
     * Nombre principal (sucursal, profesional o empresa)
     */
    private String name;
    
    /**
     * Subtítulo contextual (especialidad, empresa padre, etc)
     */
    private String subtitle;
    
    /**
     * Dirección física (para sucursales)
     */
    private String address;
    
    /**
     * Rating promedio
     */
    private Double rating;
    
    /**
     * Cantidad de reviews/opiniones
     */
    private Integer reviewCount;
    
    /**
     * Tags/palabras clave asociadas
     */
    private java.util.List<String> tags;
    
    /**
     * Distancia en kilómetros (si se proporciona ubicación del usuario)
     */
    private Double distance;
    
    /**
     * Disponibilidad: TODAY, THIS_WEEK, LATER, UNKNOWN
     */
    private String availability;
    
    /**
     * Cantidad de profesionales (para sucursales y empresas)
     */
    private Integer professionalsCount;
    
    /**
     * Cantidad de sucursales (para empresas y profesionales)
     */
    private Integer branchesCount;
    
    /**
     * URL de imagen/avatar
     */
    private String imageUrl;
    
    /**
     * Score de relevancia (usado para ordenamiento)
     */
    private Double relevanceScore;
    
    /**
     * ID de la empresa (para sucursales)
     */
    private Long companyId;
    
    /**
     * Información específica según tipo (JSON flexible)
     */
    private Object typeSpecificData;

    /**
     * Modo de presentación pública de la entidad.
     * Valores: INDEPENDENT, CLINIC, FRANCHISE, ITINERANT, DEFAULT.
     *
     * INDEPENDENT: Profesional único que es owner, 1 sucursal, 1 sala.
     * Los demás modos se definirán en fases posteriores.
     */
    private String presentationMode;
}

