package com.vinda.vinda.model.dto.company;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * DTO para preguntas frecuentes (FAQ) del muro de empresa.
 * Usado tanto para solicitudes del owner como para respuestas públicas.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CompanyFAQDTO {

    private Long id;

    @NotBlank(message = "La pregunta es obligatoria")
    @Size(max = 500, message = "La pregunta no puede superar los 500 caracteres")
    private String question;

    @NotBlank(message = "La respuesta es obligatoria")
    private String answer;

    private Integer displayOrder;

    private Boolean isActive;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    /** Popularidad (expansiones en el muro público). */
    private Long viewCount;
}
