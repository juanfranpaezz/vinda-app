package com.vinda.vinda.model.dto.form;

import lombok.*;

import java.util.List;

/**
 * Resultado del motor de routing retornado al cliente tras submit del formulario (LF-8 2026-04-28).
 *
 * Si matched=false, el cliente elige libremente profesional y servicio en el slot picker.
 * Si matched=true, el booking flow pre-filtra por resolvedProfessionalId y/o resolvedServiceId.
 *
 * V1.0 Laura (2026-05-22): campos extendidos filteredServiceIds + filteredProfessionalIds.
 * - Construidos como UNIÓN de todos los targets de las reglas matcheadas (no solo la primera).
 * - Backward compat: resolvedProfessionalId / resolvedServiceId siguen presentes (primera regla).
 * - null/vacío en las listas = sin restricción (cliente ve todos los servicios/profesionales).
 * - Deduplicados via LinkedHashSet (preserva orden de inserción, sin duplicados).
 *
 * Endpoint público (no expone datos privados del negocio):
 * - Solo retorna IDs y el nombre del profesional/servicio para UX.
 * - NO retorna configuración interna de la empresa ni datos de otros clientes (EC-plan §4 R7).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RoutingResultDTO {

    /**
     * Si alguna regla de routing coincidió con las respuestas del cliente.
     * false → el cliente elige libremente (null ids a continuación).
     */
    private boolean matched;

    /**
     * ID del profesional sugerido. Null si !matched o si la regla no especifica profesional.
     * El frontend usa esto para pre-filtrar el slot picker.
     * Backward compat: mantiene el valor de la primera regla matcheada.
     */
    private Long resolvedProfessionalId;

    /**
     * ID del servicio sugerido. Null si !matched o si la regla no especifica servicio.
     * Backward compat: mantiene el valor de la primera regla matcheada.
     */
    private Long resolvedServiceId;

    /**
     * ID de la submission creada. Útil para linkar la submission al turno cuando el cliente
     * confirme la reserva (se pasa como parámetro en el create appointment request).
     */
    private Long submissionId;

    /**
     * Nombre del profesional sugerido (solo para UX — "Te asignamos a Laura").
     * Null si no hay derivación de profesional.
     */
    private String resolvedProfessionalName;

    /**
     * Nombre del servicio sugerido (solo para UX).
     * Null si no hay derivación de servicio.
     */
    private String resolvedServiceName;

    /**
     * Lista de IDs de servicios disponibles según TODAS las reglas matcheadas (unión).
     * Flujo Laura V1.0 (2026-05-22): el frontend filtra ServiceSelector a esta lista.
     * Null/vacío → cliente ve TODOS los servicios de la empresa (sin restricción).
     *
     * Construida en BookingFormServiceImpl como unión de resolvedServiceId de las
     * reglas que coincidieron. Deduplicada (LinkedHashSet). NO cambia el schema de RoutingRule.
     * (D2 orchestrator 2026-05-21 — no cambia schema RoutingRule, solo extensión DTO)
     */
    private List<Long> filteredServiceIds;

    /**
     * Lista de IDs de profesionales disponibles según TODAS las reglas matcheadas (unión).
     * Flujo Laura V1.0: el frontend filtra ProfessionalStep a esta lista.
     * Null/vacío → cliente ve TODOS los profesionales.
     *
     * Mismo patrón que filteredServiceIds.
     */
    private List<Long> filteredProfessionalIds;
}
