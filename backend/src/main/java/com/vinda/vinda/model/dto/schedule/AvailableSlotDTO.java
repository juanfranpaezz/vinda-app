package com.vinda.vinda.model.dto.schedule;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalTime;

/**
 * DTO para representar un slot de tiempo disponible.
 * 
 * V1.0: Agregado serviceId y serviceName para disponibilidad dinámica.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AvailableSlotDTO {
    private LocalTime startTime;
    private LocalTime endTime;
    
    // V1.0: Para disponibilidad dinámica con múltiples servicios
    private Long serviceId;
    private String serviceName;
}

