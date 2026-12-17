package com.vinda.vinda.model.dto.schedule;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.vinda.vinda.model.enums.Weekday;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalTime;
import java.util.List;

/**
 * DTO para horarios de sala asignados al profesional.
 * Incluye información del template de sala y profesionales asignados.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RoomScheduleAssignmentDTO {
    
    /**
     * ID del assignment (ProfessionalRoomAssignment).
     */
    private Long assignmentId;
    
    /**
     * Información de la sala.
     */
    private RoomBasicInfoDTO room;
    
    /**
     * Template de horario de la sala.
     */
    private Long templateId;
    
    private List<Weekday> daysOfWeek; // De template
    
    @JsonFormat(pattern = "HH:mm")
    private LocalTime startTime; // De template
    
    @JsonFormat(pattern = "HH:mm")
    private LocalTime endTime; // De template
    
    /**
     * Capacidad máxima de la sala.
     */
    private Integer capacity;
    
    /**
     * Profesionales asignados a este horario/sala.
     */
    private List<ProfessionalBasicInfoDTO> assignedProfessionals;
}

