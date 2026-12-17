package com.vinda.vinda.model.dto.service;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * DTO para crear o actualizar un precio de servicio en una moneda específica.
 *
 * Corresponde a la entity ServicePrice (relación 1:N con Service).
 * Validado en capa controller antes de llegar al service.
 *
 * @since 2026-05-10 (CEO Q8=B: multi-moneda por servicio)
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ServicePriceRequestDTO {

    /**
     * Código ISO 4217 de la moneda (ej. "ARS", "USD", "EUR").
     * Exactamente 3 letras mayúsculas — validado por regex para evitar valores
     * como "pesos" o "dollars" que romperían la integración con MP (currencyId).
     */
    @NotBlank(message = "El código de moneda no puede estar vacío")
    @Size(min = 3, max = 3, message = "El código de moneda debe tener exactamente 3 caracteres")
    @Pattern(regexp = "^[A-Z]{3}$", message = "El código de moneda debe ser ISO 4217 en mayúsculas (ej. ARS, USD)")
    private String currency;

    /**
     * Monto del precio en la moneda indicada.
     * Debe ser mayor a 0 — un precio de $0 no tiene sentido de negocio (sería gratis).
     * BigDecimal: precisión monetaria obligatoria (no float/double).
     */
    @NotNull(message = "El monto del precio no puede ser nulo")
    @DecimalMin(value = "0.01", message = "El monto del precio debe ser mayor a 0")
    private BigDecimal amount;

    /**
     * Si este precio está activo. Default true al crear.
     * Permite desactivar un precio sin eliminarlo (útil para auditoría histórica).
     */
    @Builder.Default
    private Boolean active = Boolean.TRUE;
}
