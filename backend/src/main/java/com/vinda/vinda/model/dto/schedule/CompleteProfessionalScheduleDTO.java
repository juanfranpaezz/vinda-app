package com.vinda.vinda.model.dto.schedule;

import com.vinda.vinda.dto.AppointmentSummaryDTO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * DTO completo con todos los horarios de un profesional en una empresa específica.
 * Incluye:
 * - Horarios propios (ProfessionalSchedule)
 * - Horarios de salas asignadas (via RoomScheduleTemplate)
 * - Appointments ocupados
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CompleteProfessionalScheduleDTO {
    
    /**
     * Horarios propios del profesional en esta empresa.
     */
    private List<ProfessionalScheduleItemDTO> professionalSchedules;
    
    /**
     * Horarios de salas asignadas al profesional.
     * Cada item incluye info de la sala, template y capacidad.
     */
    private List<RoomScheduleAssignmentDTO> roomScheduleAssignments;
    
    /**
     * Appointments del profesional en el rango especificado.
     * Incluye: PENDING, CONFIRMED, COMPLETED (no CANCELLED).
     */
    private List<AppointmentSummaryDTO> appointments;
    
    /**
     * Información de la empresa para contexto.
     */
    private CompanyInfoDTO company;
}

