package com.vinda.vinda.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO para resumir información de una empresa.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CompanySummaryDTO {
    
    private Long id;
    private String name;
    
    /**
     * Rol del profesional en esta empresa.
     */
    private String role;
}

