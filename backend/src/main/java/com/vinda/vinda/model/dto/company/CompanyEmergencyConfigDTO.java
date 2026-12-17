package com.vinda.vinda.model.dto.company;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * DTO para configurar la política de turnos de emergencia de una empresa.
 * Usado por el owner en PUT /api/owner/companies/{companyId}/emergency-config.
 *
 * @author VINDA Team
 * @since V1.1 (2026-02)
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CompanyEmergencyConfigDTO {

    /**
     * Si la empresa permite reservas dentro del plazo mínimo (emergencias).
     */
    @NotNull(message = "Debe indicar si se permiten turnos de última hora")
    private Boolean allowEmergencyBooking;

    /**
     * Sobrecosto fijo a cobrar por turno de emergencia.
     * Debe ser >= 0. Si es 0, no hay sobrecosto pero sigue siendo emergencia.
     */
    @NotNull(message = "El sobrecosto de última hora es obligatorio (puede ser 0)")
    @DecimalMin(value = "0.0", message = "El sobrecosto no puede ser negativo")
    private BigDecimal emergencySurcharge;

    /**
     * Si los turnos de emergencia se confirman automáticamente (true)
     * o requieren aprobación manual del owner (false).
     */
    @NotNull(message = "Debe indicar si los turnos de última hora se aprueban automáticamente")
    private Boolean emergencyAutoApprove;

    /**
     * READ-ONLY — Plazo mínimo de cancelación en horas, definido en la Política de Strikes.
     * Un turno es de emergencia cuando falta menos de estas horas para el mismo.
     * Se incluye solo en la respuesta (GET); se ignora en el PUT.
     * Null si la empresa no tiene política configurada.
     */
    private Integer minHoursBeforeCancel;
}

