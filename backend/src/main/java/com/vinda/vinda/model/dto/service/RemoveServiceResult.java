package com.vinda.vinda.model.dto.service;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * DTO con el resultado de remover un servicio de un profesional.
 * Contiene información sobre appointments afectados y acciones tomadas.
 * 
 * @author VINDA Team
 * @since 2026-02-09 (V18)
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RemoveServiceResult {
    
    /**
     * Total de appointments afectados.
     */
    private int totalAffectedAppointments;
    
    /**
     * Appointments AVAILABLE eliminados (sin reservas).
     */
    private int deletedAvailableAppointments;
    
    /**
     * Appointments con reservas (CONFIRMED/PENDING) que quedaron sin profesional.
     */
    private int orphanedReservedAppointments;
    
    /**
     * IDs de appointments que quedaron huérfanos (con reservas pero sin profesional).
     */
    private List<Long> orphanedAppointmentIds;
    
    /**
     * Mensaje descriptivo del resultado.
     */
    private String message;
    
    /**
     * Indica si hubo appointments con reservas que no se pudieron eliminar.
     */
    private boolean hasOrphanedReservedAppointments;
}

