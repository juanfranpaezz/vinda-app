package com.vinda.vinda.model.dto.appointment;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO que representa un horario bloqueado (no se puede crear).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BlockedAppointmentDTO {
    
    /**
     * Fecha (formato: yyyy-MM-dd).
     */
    private String date;
    
    /**
     * Hora de inicio (formato: HH:mm).
     */
    private String startTime;
    
    /**
     * Hora de fin (formato: HH:mm).
     */
    private String endTime;
    
    /**
     * Razón por la cual está bloqueado.
     */
    private String reason;
}

