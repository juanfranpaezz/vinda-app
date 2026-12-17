package com.vinda.vinda.model.dto.availability;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * DTO para un slot de tiempo en una sala con profesionales disponibles.
 * 
 * @author VINDA Team
 * @since 2026-02-09
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RoomSlotDTO {
    
    /**
     * Fecha y hora de inicio del slot.
     */
    private LocalDateTime startAt;
    
    /**
     * Fecha y hora de fin del slot.
     */
    private LocalDateTime endAt;
    
    /**
     * ID del servicio asociado al slot.
     * Todos los appointments del mismo slot comparten el mismo servicio.
     * 
     * @since 2026-02-09
     */
    private Long serviceId;
    
    /**
     * Nombre del servicio asociado al slot.
     * 
     * @since 2026-02-09
     */
    private String serviceName;
    
    /**
     * Lista de profesionales disponibles en este slot.
     */
    private List<AvailableProfessionalDTO> availableProfessionals;
}

