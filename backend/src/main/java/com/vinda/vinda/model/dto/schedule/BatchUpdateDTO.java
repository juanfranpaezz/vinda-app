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
 * DTO para actualizar un batch completo de horarios.
 * Permite modificar cualquier característica del batch.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BatchUpdateDTO {
    
    /**
     * Nuevo nombre del batch (opcional).
     */
    private String batchName;
    
    /**
     * Nueva duración de turnos (opcional).
     */
    private Integer slotDurationMinutes;
    
    /**
     * Nueva duración de descansos (opcional).
     */
    private Integer breakDurationMinutes;
    
    /**
     * Nueva hora de inicio (opcional).
     */
    @JsonFormat(pattern = "HH:mm")
    private LocalTime startTime;
    
    /**
     * Nueva hora de fin (opcional).
     */
    @JsonFormat(pattern = "HH:mm")
    private LocalTime endTime;
    
    /**
     * Nuevos días de la semana (opcional).
     */
    private List<Weekday> daysOfWeek;
    
    /**
     * Nueva fecha desde (opcional).
     */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate validFrom;
    
    /**
     * Nueva fecha hasta (opcional).
     */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate validUntil;
    
    /**
     * Nuevos IDs de profesionales asignados (opcional).
     * Si se proporciona, reemplaza completamente la lista existente.
     */
    private List<Long> assignedProfessionalIds;
}

