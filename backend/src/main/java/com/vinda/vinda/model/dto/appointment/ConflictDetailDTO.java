package com.vinda.vinda.model.dto.appointment;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO que representa un conflicto específico entre horarios.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ConflictDetailDTO {
    
    /**
     * ID único del conflicto.
     */
    private String conflictId;
    
    /**
     * Fecha del conflicto (formato: yyyy-MM-dd).
     */
    private String date;
    
    /**
     * Hora de inicio del conflicto (formato: HH:mm).
     */
    private String startTime;
    
    /**
     * Hora de fin del conflicto (formato: HH:mm).
     */
    private String endTime;
    
    /**
     * ID de la sala donde ya está asignado.
     */
    private Long conflictingRoomId;
    
    /**
     * Nombre de la sala donde ya está asignado.
     */
    private String conflictingRoomName;
    
    /**
     * ID del appointment existente.
     */
    private Long appointmentId;
    
    /**
     * Indica si el appointment tiene reservas confirmadas.
     */
    private boolean hasBookings;
    
    /**
     * Indica si el conflicto es resolvible (sin reservas).
     */
    private boolean resolvable;
    
    /**
     * Cantidad de reservas confirmadas.
     */
    private int bookingsCount;
    
    /**
     * Hora de inicio del nuevo horario propuesto (formato: HH:mm).
     */
    private String proposedStartTime;
    
    /**
     * Hora de fin del nuevo horario propuesto (formato: HH:mm).
     */
    private String proposedEndTime;
}

