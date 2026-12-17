package com.vinda.vinda.model.dto.availability;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * DTO para la respuesta de disponibilidad agregada de una sucursal/servicio.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BranchServiceAvailabilityDTO {
    
    /**
     * Lista de slots disponibles (agregados por fecha/hora)
     */
    private List<AvailabilitySlotDTO> slots;
}

