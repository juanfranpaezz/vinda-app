package com.vinda.vinda.model.dto.professional;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO resumido de información de un profesional.
 * Usado para mostrar información básica en listas.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProfessionalSummaryDTO {
    private Long id;
    private String fullName;
    private String email;
    private String phone;
    private String specialty;
}

