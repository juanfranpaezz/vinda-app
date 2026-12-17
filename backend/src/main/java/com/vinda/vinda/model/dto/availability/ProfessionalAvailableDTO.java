package com.vinda.vinda.model.dto.availability;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO para profesional disponible en un slot.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProfessionalAvailableDTO {
    private Long id;
    private String fullName;
    private String bio;
    private String profilePictureUrl;
}

