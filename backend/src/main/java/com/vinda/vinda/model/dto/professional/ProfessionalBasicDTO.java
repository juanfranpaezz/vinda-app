package com.vinda.vinda.model.dto.professional;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO básico de profesional para el dropdown de selección.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProfessionalBasicDTO {
    
    private Long id;
    private String fullName;
    private String avatarUrl;
}

