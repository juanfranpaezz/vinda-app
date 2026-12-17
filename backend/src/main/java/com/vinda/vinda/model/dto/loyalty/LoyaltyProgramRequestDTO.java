package com.vinda.vinda.model.dto.loyalty;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class LoyaltyProgramRequestDTO {

    @NotNull(message = "La cantidad de sellos es obligatoria")
    @Min(value = 2, message = "Se necesitan al menos 2 sellos")
    private Integer requiredStamps;

    @NotBlank(message = "La descripción de la recompensa es obligatoria")
    @Size(max = 300, message = "La descripción no puede superar 300 caracteres")
    private String rewardDescription;

    /** Días hasta que vence el código de canje. NULL = sin vencimiento. */
    @Min(value = 1, message = "Los días de expiración deben ser al menos 1")
    private Integer expirationDays;

    @NotNull(message = "El estado activo es obligatorio")
    private Boolean active;
}
