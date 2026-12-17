package com.vinda.vinda.model.dto.dynamicslots;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * Request DTO para el PUT batch de reglas de horario de un profesional.
 *
 * El PUT es reemplazante (no incremental): contiene TODAS las rules del profesional.
 * El backend hace upsert: activa las nuevas rows, desactiva (soft-delete) las que
 * ya no están en el batch.
 *
 * Estructura: una lista de "por servicio", cada uno con su lista de rules.
 * Esto permite actualizar múltiples servicios en un solo request.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ServiceScheduleRuleBatchRequestDTO {

    /**
     * Lista de servicios con sus reglas.
     * Puede contener 0 servicios (limpiar todas las rules del profesional).
     * Cada service item puede tener 0 rules (limpiar ese servicio en particular).
     */
    @Valid
    @Builder.Default
    private List<ServiceRulesItem> services = new ArrayList<>();

    /**
     * Un servicio con sus reglas de horario.
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ServiceRulesItem {

        /**
         * ID del ProfessionalService (profesional × servicio).
         * El backend valida que pertenezca al profesional y a la empresa del owner.
         */
        @NotNull(message = "El ID del servicio profesional es obligatorio")
        private Long professionalServiceId;

        /**
         * Rules de este servicio. Lista vacía = sin restricciones (usa todo el horario
         * del profesional para este servicio = backward-compat invariant).
         */
        @Valid
        @Builder.Default
        private List<ServiceScheduleRuleDTO> scheduleRules = new ArrayList<>();
    }
}
