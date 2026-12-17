package com.vinda.vinda.model.dto.form;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTOs para CRUD de reglas de routing del wizard de formularios condicionales.
 *
 * EJE E10 — Flujo Laura V1.0 (2026-05-22).
 *
 * Una RoutingRule pertenece a un BookingForm y define la lógica de derivación:
 * conditionJson (DSL allowlist) → resolvedProfessionalId / resolvedServiceId.
 *
 * Seguridad: conditionJson se valida en el service para prevenir operadores fuera del
 * allowlist (AND/OR/simple condition). El service delega la validación al FormRoutingEngine.
 *
 * resolvedProfessionalId / resolvedServiceId: IDs de profesionales/servicios de LA MISMA empresa.
 * El service verifica ownership antes de guardar (prevent cross-tenant ID injection).
 */
public class RoutingRuleDTO {

    /**
     * Request para crear o actualizar una regla de routing.
     * Usado en POST /api/owner/booking-forms/{formId}/routing-rules
     *      y PUT  /api/owner/booking-forms/{formId}/routing-rules/{ruleId}
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CreateRequest {

        /**
         * Nombre descriptivo interno (solo para el owner, no visible al cliente).
         * Ejemplo: "Primera consulta → Laura"
         */
        @Size(max = 255, message = "El nombre de la regla no puede superar 255 caracteres")
        private String ruleName;

        /**
         * Condición JSON en formato DSL allowlist (AND/OR/simple condition).
         * Null = catch-all (siempre aplica — útil como regla por defecto).
         *
         * Ejemplo:
         * { "operator": "AND", "conditions": [
         *   { "questionId": 1, "answer": "primera_vez" },
         *   { "questionId": 2, "answer": "adulto" }
         * ]}
         */
        private String conditionJson;

        /**
         * ID del profesional al que derivar (debe pertenecer a la misma empresa).
         * Null = sin derivación de profesional específica.
         */
        private Long resolvedProfessionalId;

        /**
         * ID del servicio al que derivar (debe pertenecer a la misma empresa).
         * Null = sin derivación de servicio específica.
         */
        private Long resolvedServiceId;

        /**
         * Prioridad de evaluación (menor número = mayor prioridad, default 100).
         * Mín: 1. Las reglas se evalúan en orden ASC por priority, luego ASC por id.
         */
        @Min(value = 1, message = "La prioridad debe ser al menos 1")
        private Integer priority;
    }

    /**
     * Response de una regla de routing.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Response {

        private Long id;
        private Long formId;
        private String ruleName;
        private String conditionJson;
        private Long resolvedProfessionalId;
        private Long resolvedServiceId;
        private Integer priority;
    }
}
