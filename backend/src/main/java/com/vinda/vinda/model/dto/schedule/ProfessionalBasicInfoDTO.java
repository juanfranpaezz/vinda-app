package com.vinda.vinda.model.dto.schedule;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Información básica de profesional para DTOs.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProfessionalBasicInfoDTO {
    private Long id;
    private String fullName;
    private String email;
    private String specialty;
}

