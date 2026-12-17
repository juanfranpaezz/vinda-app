package com.vinda.vinda.model.dto.appointment;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO que representa un horario existente del profesional.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ExistingAppointmentDTO {
    
    /**
     * ID del appointment.
     */
    private Long id;
    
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
     * Nombre de la sala.
     */
    private String roomName;
    
    /**
     * Indica si tiene reservas confirmadas.
     */
    private boolean hasBookings;
    
    /**
     * Color para mostrar en el calendario.
     */
    private String color;
}

