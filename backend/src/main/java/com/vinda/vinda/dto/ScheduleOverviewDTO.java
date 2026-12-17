package com.vinda.vinda.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;

/**
 * DTO para mostrar resumen de horarios de un profesional en una empresa.
 * Incluye horarios disponibles y reservados.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ScheduleOverviewDTO {
    
    private Long professionalId;
    private String professionalName;
    
    private Long companyId;
    private String companyName;
    
    /**
     * Bloques de horarios con su estado.
     */
    private List<ScheduleBlockWithStatusDTO> scheduleBlocks;
    
    /**
     * Turnos en el rango de fechas.
     */
    private List<AppointmentSummaryDTO> appointments;
    
    /**
     * Rango de fechas consultado.
     */
    private LocalDate startDate;
    private LocalDate endDate;
}

