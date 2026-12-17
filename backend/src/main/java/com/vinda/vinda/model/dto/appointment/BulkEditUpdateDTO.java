package com.vinda.vinda.model.dto.appointment;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalTime;
import java.util.List;

/**
 * Cambios a aplicar en edición masiva de appointments.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BulkEditUpdateDTO {
    
    /**
     * Acción a realizar.
     * Valores: UPDATE, DELETE, REASSIGN_PROFESSIONALS, CHANGE_CAPACITY, MOVE_TO_ROOM
     */
    @Builder.Default
    private String action = "UPDATE";
    
    /**
     * Nueva hora de inicio (para action=UPDATE).
     */
    private LocalTime startTime;
    
    /**
     * Nueva hora de fin (para action=UPDATE).
     */
    private LocalTime endTime;
    
    /**
     * Nueva duración en minutos (para action=UPDATE).
     */
    private Integer slotDurationMinutes;
    
    /**
     * Notas adicionales (para action=UPDATE).
     */
    private String notes;
    
    /**
     * Nuevos IDs de profesionales (para action=REASSIGN_PROFESSIONALS).
     */
    private List<Long> professionalIds;
    
    /**
     * Nueva capacidad (para action=CHANGE_CAPACITY).
     */
    private Integer newCapacity;
    
    /**
     * ID de sala destino (para action=MOVE_TO_ROOM).
     */
    private Long targetRoomId;
    
    /**
     * ID de sucursal destino (para action=MOVE_TO_ROOM, opcional, se infiere de room).
     */
    private Long targetBranchId;
}

