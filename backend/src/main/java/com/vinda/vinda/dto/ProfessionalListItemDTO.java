package com.vinda.vinda.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO para listar profesionales de una empresa (vista del owner).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProfessionalListItemDTO {
    
    private Long id;
    private String fullName;
    private String email;
    private String phone;
    private String avatarUrl;
    
    /**
     * Indica si el profesional es el owner de la empresa.
     */
    private Boolean isOwner;
    
    /**
     * Indica si el profesional permite gestión completa de horarios.
     */
    private Boolean allowsFullManagement;
    
    /**
     * Cantidad de horarios disponibles configurados.
     */
    private Integer availableSchedulesCount;
    
    /**
     * Cantidad de turnos próximos reservados.
     */
    private Integer upcomingAppointmentsCount;
}

