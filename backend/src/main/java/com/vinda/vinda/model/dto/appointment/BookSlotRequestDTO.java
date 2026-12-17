package com.vinda.vinda.model.dto.appointment;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * DTO para reservar un turno disponible por criterios (fecha, hora, servicio, sucursal).
 * Se usa cuando el cliente no tiene el appointmentId pero sí los criterios del slot.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BookSlotRequestDTO {
    
    /**
     * ID del servicio (opcional - si es null, busca sin filtrar por servicio)
     */
    private Long serviceId;
    
    /**
     * ID de la sucursal
     */
    @NotNull(message = "Branch ID is required")
    private Long branchId;
    
    /**
     * ID del profesional (opcional, null para auto-asignar)
     */
    private Long professionalId;
    
    /**
     * Fecha del turno
     */
    @NotNull(message = "Date is required")
    private LocalDate date;
    
    /**
     * Hora de inicio del turno
     */
    @NotNull(message = "Time is required")
    private LocalTime time;

    /**
     * ID del familiar dependiente para quien se reserva el turno.
     * NULL = el turno es para el propio cliente.
     * NOT NULL = el tutor reserva para este familiar (debe tener gestión completa).
     */
    private Long bookedForFamilyMemberId;

    /**
     * Método de pago elegido por el cliente.
     * NULL o "STANDARD" = pago normal.
     * "CREDIT" = pagar con créditos de membresía.
     * (FIXED_CLASS_MONTHLY se maneja vía inscripción, no por este DTO).
     */
    private String paymentMethod;
}

