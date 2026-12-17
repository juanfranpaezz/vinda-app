package com.vinda.vinda.model.dto.schedule;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.vinda.vinda.model.enums.Weekday;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * DTO para filtrar appointments dentro de un batch al editar.
 * Permite seleccionar solo los appointments que cumplan ciertos criterios.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BatchFilterDTO {
    
    /**
     * Filtrar por rango de fechas (opcional).
     */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate startDate;
    
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate endDate;
    
    /**
     * Filtrar por rango de horarios (opcional).
     */
    @JsonFormat(pattern = "HH:mm")
    private LocalTime startTime;
    
    @JsonFormat(pattern = "HH:mm")
    private LocalTime endTime;
    
    /**
     * Filtrar por días de la semana (opcional).
     */
    private List<Weekday> daysOfWeek;
    
    /**
     * Filtrar por profesionales asignados (opcional).
     */
    private List<Long> professionalIds;
    
    /**
     * Solo appointments disponibles (no reservados).
     * Por defecto true para evitar modificar turnos ya reservados.
     */
    @Builder.Default
    private Boolean onlyAvailable = true;
}

