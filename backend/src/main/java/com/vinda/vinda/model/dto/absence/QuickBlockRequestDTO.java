package com.vinda.vinda.model.dto.absence;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * DTO para crear un bloqueo rápido de agenda del profesional.
 *
 * A diferencia de una ausencia formal, un QuickBlock:
 * - Se aprueba inmediatamente (sin flujo de owner)
 * - Es siempre de un solo día
 * - No genera notificaciones masivas a clientes
 * - Tiene motivo opcional
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class QuickBlockRequestDTO {

    @NotNull(message = "La fecha del bloqueo es obligatoria")
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate date;

    @NotNull(message = "La hora de inicio es obligatoria")
    @JsonFormat(pattern = "HH:mm")
    private LocalTime startTime;

    @NotNull(message = "La hora de fin es obligatoria")
    @JsonFormat(pattern = "HH:mm")
    private LocalTime endTime;

    /** Motivo del bloqueo (no visible para clientes). Opcional. */
    private String reason;

    /** ID de la empresa. Requerido si el profesional pertenece a más de una empresa. */
    private Long companyId;
}
