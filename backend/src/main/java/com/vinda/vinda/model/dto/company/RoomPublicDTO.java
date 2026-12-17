package com.vinda.vinda.model.dto.company;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO público para información de sala/consultorio.
 * Usado en endpoints públicos para que clientes vean salas disponibles.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RoomPublicDTO {
    private Long id;
    private String name;
    private String description;
    private Integer capacity;
    private Boolean isActive;
}

