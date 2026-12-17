package com.vinda.vinda.model.dto.appointment;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * DTO para advertir cuando reasignar un profesional dejaría turnos sin profesionales.
 * Esto ocurre cuando el profesional es el único asignado a turnos que ya tienen reservas.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MinimumProfessionalWarningDTO {
    
    /**
     * ID del profesional afectado
     */
    private Long professionalId;
    
    /**
     * Nombre del profesional
     */
    private String professionalName;
    
    /**
     * Cantidad total de turnos donde es el único profesional y hay reservas
     */
    private Integer affectedAppointmentsCount;
    
    /**
     * Lista de turnos afectados con detalles
     */
    private List<AffectedAppointmentDTO> affectedAppointments;
    
    /**
     * DTO para representar un turno afectado
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AffectedAppointmentDTO {
        private Long appointmentId;
        private String date;
        private String startTime;
        private String endTime;
        private String roomName;
        private Integer bookingsCount;
    }
}

