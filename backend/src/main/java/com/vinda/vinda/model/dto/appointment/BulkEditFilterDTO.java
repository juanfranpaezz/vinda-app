package com.vinda.vinda.model.dto.appointment;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * Filtros para seleccionar appointments en edición masiva.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BulkEditFilterDTO {
    
    /**
     * Fecha desde (opcional).
     */
    private LocalDate startDate;
    
    /**
     * Fecha hasta (opcional).
     */
    private LocalDate endDate;
    
    /**
     * Hora desde (opcional, formato HH:mm).
     */
    private LocalTime startTime;
    
    /**
     * Hora hasta (opcional, formato HH:mm).
     */
    private LocalTime endTime;
    
    /**
     * Días de la semana (opcional).
     * Valores: MONDAY, TUESDAY, WEDNESDAY, etc.
     */
    private List<String> daysOfWeek;
    
    /**
     * IDs de profesionales (opcional).
     */
    private List<Long> professionalIds;
    
    /**
     * Si true, solo selecciona turnos disponibles (AVAILABLE).
     */
    @Builder.Default
    private Boolean onlyAvailable = true;
}

