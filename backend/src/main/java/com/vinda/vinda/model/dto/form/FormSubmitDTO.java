package com.vinda.vinda.model.dto.form;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.util.List;

/**
 * DTO para enviar las respuestas de un formulario de pre-turno (LF-8 2026-04-28).
 * Enviado por el cliente (autenticado en V1).
 *
 * El backend valida que:
 * 1. El formId pertenece a la empresa (companyUsername).
 * 2. Las respuestas son texto plano (no HTML) para preguntas TEXT.
 * 3. Las respuestas para SINGLE/MULTI_CHOICE son optionValue válidos.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FormSubmitDTO {

    @NotNull(message = "El id del formulario es requerido")
    private Long formId;

    /**
     * Lista de respuestas del cliente.
     * Cada respuesta referencia un questionId y el valor elegido (o texto libre).
     *
     * El backend no hace strip de HTML aquí porque las respuestas ya son strings planos.
     * El frontend NUNCA debe renderizar answer como innerHTML (siempre textContent).
     */
    @NotNull(message = "Las respuestas son requeridas")
    private List<AnswerDTO> answers;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AnswerDTO {

        @NotNull(message = "El id de la pregunta es requerido")
        private Long questionId;

        /**
         * Valor de la respuesta.
         * Para SINGLE_CHOICE: el optionValue elegido.
         * Para MULTI_CHOICE: los optionValues separados por coma (o lista JSON — V1.5).
         * Para TEXT: texto libre del cliente (plain text, no HTML).
         * Para BOOLEAN: "true" o "false".
         *
         * Longitud máxima 1000 chars — previene payloads de texto libre absurdamente largos.
         */
        @Size(max = 1000, message = "La respuesta no puede superar los 1000 caracteres")
        private String answer;
    }
}
