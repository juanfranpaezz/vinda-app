package com.vinda.vinda.model.dto.batch;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * DTO con resumen de un batch de appointments de una sala.
 * 
 * Usado por RoomBatchesView del frontend para mostrar lista de conjuntos
 * de horarios creados con sus estadísticas.
 * 
 * @author VINDA Team
 * @since 2026-01-16 (V1.0)
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RoomBatchSummaryDTO {
    
    /**
     * ID del batch.
     */
    private String batchId;
    
    /**
     * Nombre descriptivo del batch.
     */
    private String batchName;
    
    /**
     * Total de appointments en el batch (disponibles + reservados).
     */
    private Integer totalAppointments;
    
    /**
     * Appointments reservados (status != AVAILABLE).
     */
    private Integer bookedAppointments;
    
    /**
     * Appointments disponibles (status = AVAILABLE).
     */
    private Integer availableAppointments;
    
    /**
     * Fecha de creación del batch.
     */
    private LocalDateTime createdAt;
    
    /**
     * ID del profesional asociado (si aplica).
     */
    private Long professionalId;
    
    /**
     * Nombre del profesional (si aplica).
     */
    private String professionalName;
    
    /**
     * Configuración JSON de cómo se generó este batch.
     * Permite edición posterior con valores precargados.
     * 
     * V15 Feature (2026-01-17).
     * 
     * Estructura:
     * {
     *   "daysOfWeek": ["MONDAY", "WEDNESDAY", "FRIDAY"],
     *   "startTime": "09:00",
     *   "endTime": "18:00",
     *   "slotDurationMinutes": 30,
     *   "validFrom": "2026-01-01",
     *   "validUntil": "2026-03-31",
     *   "professionalIds": [1, 2, 3]
     * }
     * 
     * Null para batches legacy.
     */
    private String configJson;
    
    /**
     * Helper: Verifica si todos los appointments están disponibles.
     */
    public boolean isFullyAvailable() {
        return bookedAppointments != null && bookedAppointments == 0;
    }
    
    /**
     * Helper: Verifica si todos los appointments están reservados.
     */
    public boolean isFullyBooked() {
        if (totalAppointments == null || totalAppointments == 0) {
            return false;
        }
        return bookedAppointments != null && bookedAppointments.equals(totalAppointments);
    }
    
    /**
     * Helper: Porcentaje de ocupación.
     */
    public double getOccupancyRate() {
        if (totalAppointments == null || totalAppointments == 0) {
            return 0.0;
        }
        return ((double) bookedAppointments / totalAppointments) * 100;
    }
}

