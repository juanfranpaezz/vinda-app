package com.vinda.vinda.model.dto.company;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * DTO de request para crear/editar una novedad de empresa.
 */
@Data
public class CreateCompanyUpdateRequestDTO {

    @NotBlank(message = "El título es obligatorio")
    @Size(max = 255, message = "El título no puede superar 255 caracteres")
    private String title;

    @NotBlank(message = "El contenido es obligatorio")
    private String content;

    /** URL de imagen opcional. */
    private String imageUrl;

    /** CTA opcional (Fase 7C): texto del botón. */
    @Size(max = 100)
    private String ctaLabel;

    /** BOOKING | SERVICES | CUSTOM_URL */
    @Size(max = 20)
    private String ctaType;

    /** URL cuando ctaType = CUSTOM_URL */
    @Size(max = 500)
    private String ctaUrl;
}
