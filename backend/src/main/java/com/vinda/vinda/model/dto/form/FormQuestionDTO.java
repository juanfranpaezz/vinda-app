package com.vinda.vinda.model.dto.form;

import com.vinda.vinda.model.enums.FormQuestionType;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * DTOs para CRUD de preguntas y opciones del wizard de formularios condicionales.
 *
 * EJE E10 — Flujo Laura V1.0 (2026-05-22).
 *
 * Separado en static inner classes para agrupar request/response relacionados
 * en un solo archivo, evitando proliferación de DTOs en el package.
 *
 * Multi-tenant: el controller valida que el formId pertenece a la company del owner
 * antes de llamar al service — el service también verifica ownership (defense in depth).
 */
public class FormQuestionDTO {

    /**
     * Request para crear o actualizar una pregunta.
     * Usado en POST /api/owner/booking-forms/{formId}/questions
     *      y PUT  /api/owner/booking-forms/{formId}/questions/{questionId}
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CreateRequest {

        @NotBlank(message = "El texto de la pregunta es obligatorio")
        @Size(max = 500, message = "El texto de la pregunta no puede superar 500 caracteres")
        private String questionText;

        @NotNull(message = "El tipo de pregunta es obligatorio")
        private FormQuestionType questionType;

        @Min(value = 1, message = "El orden de la pregunta debe ser al menos 1")
        private Integer displayOrder;

        /**
         * Condición JSON opcional para mostrar esta pregunta condicionalmente.
         * Null = siempre mostrar. El service valida que sea JSON válido si non-null.
         */
        private String conditionJson;

        /**
         * Si la pregunta es obligatoria para continuar. Default true.
         */
        private Boolean isRequired;

        /**
         * Opciones iniciales para la pregunta (opcional en creación).
         * Para SINGLE_CHOICE y MULTI_CHOICE. Se ignora para TEXT y BOOLEAN.
         */
        private List<FormOptionDTO.CreateRequest> options;
    }

    /**
     * Response de una pregunta con sus opciones.
     * Retornado en todos los endpoints de question CRUD.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Response {

        private Long id;
        private Long formId;
        private String questionText;
        private FormQuestionType questionType;
        private Integer displayOrder;
        private String conditionJson;
        private Boolean isRequired;
        private List<FormOptionDTO.Response> options;
    }
}
