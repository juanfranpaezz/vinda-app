package com.vinda.vinda.model.dto.form;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTOs para CRUD de opciones de preguntas del wizard de formularios condicionales.
 *
 * EJE E10 — Flujo Laura V1.0 (2026-05-22).
 *
 * Una opción pertenece a una FormQuestion (SINGLE_CHOICE o MULTI_CHOICE).
 * optionValue es el identificador semántico usado en el conditionJson de RoutingRule para matching.
 */
public class FormOptionDTO {

    /**
     * Request para crear o actualizar una opción.
     * Usado en POST /api/owner/booking-forms/{formId}/questions/{questionId}/options
     *      y PUT  /api/owner/booking-forms/{formId}/questions/{questionId}/options/{optionId}
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CreateRequest {

        @NotBlank(message = "El texto de la opción es obligatorio")
        @Size(max = 255, message = "El texto de la opción no puede superar 255 caracteres")
        private String optionText;

        @NotBlank(message = "El valor de la opción es obligatorio")
        @Size(max = 100, message = "El valor de la opción no puede superar 100 caracteres")
        private String optionValue;

        @Min(value = 1, message = "El orden de la opción debe ser al menos 1")
        private Integer displayOrder;
    }

    /**
     * Response de una opción.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Response {

        private Long id;
        private Long questionId;
        private String optionText;
        private String optionValue;
        private Integer displayOrder;
    }
}
