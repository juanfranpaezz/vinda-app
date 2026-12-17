package com.vinda.vinda.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalTime;
import java.util.List;

/**
 * DTO para crear horarios desde un patrón recurrente.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SchedulePatternRequestDTO {

    @NotNull(message = "La configuración de días es obligatoria")
    @NotEmpty(message = "Debe configurar al menos un día")
    @Valid
    private List<DayScheduleConfigDTO> dayConfigs;

    @NotNull(message = "La duración del turno es obligatoria")
    @Min(value = 15, message = "La duración mínima del turno es 15 minutos")
    @Max(value = 240, message = "La duración máxima del turno es 240 minutos (4 horas)")
    private Integer slotDurationMinutes;

    @Min(value = 0, message = "El descanso no puede ser negativo")
    @Max(value = 60, message = "El descanso máximo es 60 minutos")
    @Builder.Default
    private Integer breakBetweenSlotsMinutes = 0;

    private LocalTime lunchBreakStart;

    private LocalTime lunchBreakEnd;

    /**
     * Valida que si se configura pausa de almuerzo, ambas horas estén presentes.
     */
    @AssertTrue(message = "Si configura pausa de almuerzo, debe especificar inicio y fin")
    public boolean isValidLunchBreak() {
        if (lunchBreakStart == null && lunchBreakEnd == null) {
            return true;
        }
        if (lunchBreakStart != null && lunchBreakEnd != null) {
            return lunchBreakEnd.isAfter(lunchBreakStart);
        }
        return false;
    }
}

