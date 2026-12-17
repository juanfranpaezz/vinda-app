package com.vinda.vinda.model.dto.appointment;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * DTO que representa conflictos de horarios de un profesional específico.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProfessionalConflictDTO {
    
    /**
     * ID del profesional.
     */
    private Long professionalId;
    
    /**
     * Nombre completo del profesional.
     */
    private String professionalName;
    
    /**
     * Total de conflictos detectados.
     */
    private int totalConflicts;
    
    /**
     * Cantidad de conflictos resolvibles (sin reservas).
     */
    private int resolvableConflicts;
    
    /**
     * Cantidad de conflictos bloqueantes (con reservas).
     */
    private int blockingConflicts;
    
    /**
     * Lista detallada de conflictos.
     */
    private List<ConflictDetailDTO> conflicts;
    
    /**
     * Todos los horarios existentes del profesional (para mostrar en calendario).
     */
    private List<ExistingAppointmentDTO> existingAppointments;
    
    /**
     * Horarios nuevos propuestos (para mostrar en calendario).
     */
    private List<ProposedAppointmentDTO> proposedAppointments;
    
    /**
     * Advertencia si el profesional es el único en turnos con reservas.
     * Si está presente, significa que reasignar dejaría turnos sin profesionales.
     */
    private MinimumProfessionalWarningDTO minimumProfessionalWarning;
}

