package com.vinda.vinda.model.dto.appointment;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * DTO para representar un conflicto entre turnos nuevos y existentes.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AppointmentConflictDTO {
    
    /**
     * ID del appointment existente que genera conflicto.
     */
    private Long existingAppointmentId;
    
    /**
     * Fecha del conflicto.
     */
    private LocalDate date;
    
    /**
     * Hora de inicio.
     */
    private LocalTime startTime;
    
    /**
     * Hora de fin.
     */
    private LocalTime endTime;
    
    /**
     * Estado del appointment existente.
     */
    private String status;
    
    /**
     * Nombre del profesional asignado.
     */
    private String professionalName;
    
    /**
     * Indica si este conflicto es "resolvible" (turno AVAILABLE que se puede eliminar).
     */
    private boolean resolvable;
    
    /**
     * Razón por la que NO es resolvible (si aplica).
     */
    private String blockingReason;
}

