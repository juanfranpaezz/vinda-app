package com.vinda.vinda.model.dto.availability;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO para reservar un slot público.
 * El cliente reserva un appointment AVAILABLE existente.
 * 
 * @author VINDA Team
 * @since V1.1 (2026-01-18)
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BookPublicSlotDTO {
    
    /**
     * ID del appointment a reservar.
     */
    @NotNull(message = "El ID del appointment es obligatorio")
    private Long appointmentId;
    
    /**
     * Notas opcionales del cliente.
     * @Size(max=500): public endpoint, no auth — DoS risk on unbounded string per INPUT-VALIDATION P0
     */
    @Size(max = 500, message = "Las notas no pueden superar los 500 caracteres")
    private String notes;

    /**
     * ID del familiar para quien se reserva el turno.
     * NULL = el turno es para el propio usuario autenticado.
     * NOT NULL = el turno es para este familiar dependiente.
     */
    private Long bookedForFamilyMemberId;
}

