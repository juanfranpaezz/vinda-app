package com.vinda.vinda.model.dto.schedule;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.vinda.vinda.model.enums.Weekday;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalTime;

/**
 * Item individual de horario de profesional (ProfessionalSchedule).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProfessionalScheduleItemDTO {
    
    private Long id;
    
    private Weekday weekday; // MONDAY, TUESDAY, ...
    
    @JsonFormat(pattern = "HH:mm")
    private LocalTime startTime;
    
    @JsonFormat(pattern = "HH:mm")
    private LocalTime endTime;
    
    /**
     * Origen: MANUAL o ROOM_ASSIGNMENT.
     */
    private String source;
    
    /**
     * Si es ROOM_ASSIGNMENT, ID de la asignación origen.
     */
    private Long roomAssignmentId;
    
    /**
     * Indica si el profesional puede editar directamente.
     */
    private Boolean isEditable;
    
    /**
     * Información de sala (si aplica).
     */
    private RoomBasicInfoDTO room;
    
    private Boolean isActive;
}

