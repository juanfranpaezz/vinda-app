package com.vinda.vinda.model.dto.appointment;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Respuesta de la generación masiva de appointments.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GenerateAppointmentsResponseDTO {
    
    /**
     * Cantidad total de appointments creados.
     */
    private int totalAppointmentsCreated;
    
    /**
     * Cantidad de días en el rango.
     */
    private int totalDays;
    
    /**
     * Cantidad de slots por día.
     */
    private int slotsPerDay;
    
    /**
     * Cantidad de profesionales asignados.
     */
    private int professionalsCount;
    
    /**
     * ID del lote creado.
     */
    private String batchId;
    
    /**
     * Mensaje descriptivo.
     */
    private String message;
    
    /**
     * Lista de conflictos detectados (para preview).
     */
    private List<AppointmentConflictDTO> conflicts;
    
    /**
     * Indica si hay conflictos bloqueantes (con reservas).
     */
    private boolean hasBlockingConflicts;
    
    /**
     * Cantidad de appointments que serían eliminados si se confirma.
     */
    private int appointmentsToDelete;
    
    /**
     * Indica si hay conflictos de profesionales con horarios en otras salas.
     */
    private boolean hasProfessionalConflicts;
    
    /**
     * Lista de conflictos por profesional.
     */
    private List<ProfessionalConflictDTO> professionalConflicts;
}

