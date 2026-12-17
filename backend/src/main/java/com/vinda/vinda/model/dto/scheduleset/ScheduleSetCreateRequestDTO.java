package com.vinda.vinda.model.dto.scheduleset;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.vinda.vinda.dto.DayScheduleConfigDTO;
import com.vinda.vinda.model.enums.FixedClassPeriodStartMode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * DTO para crear o actualizar un Schedule Set.
 * Incluye validaciones.
 * 
 * @author Staff Engineer
 * @since 2026-01-05
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ScheduleSetCreateRequestDTO {
    
    @NotBlank(message = "El nombre es obligatorio")
    @Size(max = 100, message = "El nombre no puede superar 100 caracteres")
    private String name;
    
    @Size(max = 500, message = "La descripción no puede superar 500 caracteres")
    private String description;

    /** N-44: Difficulty/skill level. Optional (e.g. "Principiante", "Intermedio", "Avanzado"). */
    @Size(max = 50, message = "El nivel no puede superar 50 caracteres")
    private String level;

    @NotNull(message = "La fecha de inicio es obligatoria")
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate validFrom;
    
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate validUntil; // Nullable = sin límite
    
    @NotNull(message = "El tipo de recurrencia es obligatorio")
    private String recurrenceType;
    
    @NotEmpty(message = "Debe seleccionar al menos un día de la semana")
    private List<@Min(1) @Max(7) Integer> daysOfWeek;
    
    @NotNull(message = "La duración de slot es obligatoria")
    @Min(value = 15, message = "La duración mínima es 15 minutos")
    @Max(value = 240, message = "La duración máxima es 240 minutos")
    private Integer slotDurationMinutes;
    
    @NotEmpty(message = "Debe configurar al menos un horario")
    @Valid
    private List<DayScheduleConfigDTO> dayConfigs;

    // Modalidades de reserva (defaults se aplican en el service si son null)
    private Boolean allowNormalBooking;
    private Boolean allowMembership;
    private Boolean allowFixedClass;

    // Configuración clase fija (solo requeridos si allowFixedClass = true)
    @DecimalMin(value = "0.01", message = "El precio mensual debe ser mayor a 0")
    private BigDecimal fixedClassMonthlyPrice;
    @Size(max = 3)
    private String fixedClassCurrency;
    private FixedClassPeriodStartMode fixedClassPeriodStartMode;
    private Boolean fixedClassProratedLateJoin;
    @Min(value = 0, message = "Los días de gracia no pueden ser negativos")
    private Integer fixedClassGracePeriodDays;
    private Boolean fixedClassTrialEnabled;

    /**
     * Validación: validUntil debe ser posterior a validFrom
     */
    @AssertTrue(message = "validUntil debe ser posterior a validFrom")
    public boolean isValidDateRange() {
        if (validFrom == null || validUntil == null) {
            return true; // Nullable validUntil es válido
        }
        return validUntil.isAfter(validFrom) || validUntil.isEqual(validFrom);
    }
}

