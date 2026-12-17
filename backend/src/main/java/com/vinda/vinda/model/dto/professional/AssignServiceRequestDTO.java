package com.vinda.vinda.model.dto.professional;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO para asignar un servicio a un profesional.
 * 
 * @author VINDA Team
 * @since 2026-01-19 (V17)
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AssignServiceRequestDTO {
    
    @NotNull(message = "El ID del servicio es obligatorio")
    private Long serviceId;
}

