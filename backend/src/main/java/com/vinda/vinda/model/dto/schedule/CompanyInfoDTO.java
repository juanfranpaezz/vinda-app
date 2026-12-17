package com.vinda.vinda.model.dto.schedule;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Información de empresa para contexto.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CompanyInfoDTO {
    private Long id;
    private String name;
    private String color; // Hex color para UI
}

