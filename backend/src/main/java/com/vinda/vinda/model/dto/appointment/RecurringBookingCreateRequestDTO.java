package com.vinda.vinda.model.dto.appointment;

import com.vinda.vinda.model.enums.RecurringBookingFrequency;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Request para reservar una serie recurrente de turnos 1:1 (V1.0).
 *
 * <p>Spring valida @Min/@Max antes de llegar al service. El service vuelve a validar
 * con caps duros (defense in depth) y verifica que TODOS los slots de la serie estén
 * disponibles antes de crear cualquiera (rollback transactional si falla).</p>
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RecurringBookingCreateRequestDTO {

    @NotNull(message = "Service ID is required")
    private Long serviceId;

    @NotNull(message = "Branch ID is required")
    private Long branchId;

    /**
     * ID del profesional. Requerido en serie recurrente — la serie SIEMPRE va contra
     * el mismo profesional (no auto-resolve en V1.0; el cliente eligió explícito).
     */
    @NotNull(message = "Professional ID is required for recurring booking")
    private Long professionalId;

    /**
     * Fecha del primer turno de la serie.
     */
    @NotNull(message = "First appointment date is required")
    private LocalDate firstDate;

    @NotNull(message = "Start time is required")
    private LocalTime startTime;

    @NotNull(message = "Frequency is required")
    private RecurringBookingFrequency frequency;

    /**
     * 2..12 inclusive (V1.0 cap conservador — series más largas requieren PO gate).
     */
    @NotNull(message = "Occurrences count is required")
    @Min(value = 2, message = "A series must have at least 2 occurrences")
    @Max(value = 12, message = "Maximum 12 occurrences per series in V1.0")
    private Integer occurrences;

    /**
     * Familiar dependiente para quien se reserva la serie (opcional — null = para el cliente).
     */
    private Long bookedForFamilyMemberId;
}
