package com.vinda.vinda.model.dto.dynamicslots;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * Response DTO para GET /professional/{professionalId}/schedule-rules.
 *
 * Agrupa todas las reglas del profesional organizadas por servicio,
 * incluyendo metadata del servicio (nombre, duración) para que el frontend
 * pueda renderizar la UI de configuración sin necesidad de un request extra.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProfessionalScheduleRulesDTO {

    private Long professionalId;
    private String professionalName;

    /** Un item por cada ProfessionalService activo del profesional. */
    @Builder.Default
    private List<ServiceRulesResponseItem> services = new ArrayList<>();

    /**
     * Datos de un servicio + sus rules activas.
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ServiceRulesResponseItem {

        /** ID del ProfessionalService (profesional × servicio). */
        private Long professionalServiceId;

        /** ID del Service subyacente (para referencias en el frontend). */
        private Long serviceId;

        /** Nombre del servicio para mostrar en la UI. */
        private String serviceName;

        /** Duración en minutos (para mostrar en la UI). */
        private Integer serviceDurationMinutes;

        /**
         * Rules activas de este servicio.
         * Lista vacía = sin restricciones → el servicio usa todo el horario del profesional.
         * El frontend muestra "Sin restricciones — usa todo el horario del profesional".
         */
        @Builder.Default
        private List<ServiceScheduleRuleDTO> scheduleRules = new ArrayList<>();
    }
}
