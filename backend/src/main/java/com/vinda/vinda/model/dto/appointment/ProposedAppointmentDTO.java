package com.vinda.vinda.model.dto.appointment;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO que representa un horario propuesto (nuevo).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProposedAppointmentDTO {
    
    /**
     * Fecha (formato: yyyy-MM-dd).
     */
    private String date;
    
    /**
     * Hora de inicio (formato: HH:mm).
     */
    private String start;
    
    /**
     * Hora de fin (formato: HH:mm).
     */
    private String end;
    
    /**
     * Nombre de la sala donde se propone asignar.
     */
    private String roomName;
    
    /**
     * Color para mostrar en el calendario.
     */
    private String color;
    
    /**
     * Indica si este horario está bloqueado por conflicto con reservas.
     */
    private boolean blocked;
    
    /**
     * Razón por la cual está bloqueado.
     */
    private String blockingReason;
}

