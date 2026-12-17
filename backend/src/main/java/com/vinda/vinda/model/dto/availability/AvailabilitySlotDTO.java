package com.vinda.vinda.model.dto.availability;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * DTO para un slot de disponibilidad agregado.
 * NO expone salas individuales, solo muestra el número de opciones disponibles.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AvailabilitySlotDTO {
    
    /**
     * Fecha del slot
     */
    private LocalDate date;
    
    /**
     * Hora de inicio del slot
     */
    private LocalTime time;
    
    /**
     * Duración en minutos
     */
    private Integer durationMinutes;
    
    /**
     * Número de opciones (profesional+sala) disponibles para este slot
     */
    private Integer availableCount;
    
    /**
     * Indica si el slot está agregado (múltiples opciones)
     */
    private Boolean isAggregated;
    
    /**
     * Profesionales disponibles para este slot
     */
    private List<AvailableProfessionalDTO> availableProfessionals;

    /**
     * IANA timezone of the branch this slot belongs to.
     * The {@code time} field above is wall-clock time in this timezone. Frontend converts
     * to the client browser TZ on render and shows dual when they differ.
     * NULL only when branch.timezone was never set — frontend falls back to AR.
     */
    private String branchTimezone;
}
