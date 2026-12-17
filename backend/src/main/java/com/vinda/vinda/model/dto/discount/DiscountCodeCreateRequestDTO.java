package com.vinda.vinda.model.dto.discount;

import com.vinda.vinda.model.enums.DiscountType;
import jakarta.validation.constraints.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Admin request to create a new discount code.
 *
 * PERCENT type: amount must be in [1, 100].
 * FIXED type: amount > 0 (no upper bound at create-time; capped to plan price at apply-time).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DiscountCodeCreateRequestDTO {

    @NotBlank(message = "El código no puede estar vacío.")
    @Size(min = 3, max = 50, message = "El código debe tener entre 3 y 50 caracteres.")
    @Pattern(regexp = "^[A-Za-z0-9_\\-]+$", message = "El código solo puede contener letras, números, guiones y guiones bajos.")
    private String code;

    @NotNull(message = "El tipo de descuento es requerido.")
    private DiscountType type;

    @NotNull(message = "El monto del descuento es requerido.")
    @DecimalMin(value = "0.01", message = "El monto del descuento debe ser mayor a 0.")
    private BigDecimal amount;

    /** Optional. If null, code is valid from creation date. */
    private LocalDate validFrom;

    /** Optional. If null, code never expires. */
    private LocalDate validUntil;

    /** Optional. If null, unlimited uses. Must be >= 1 if provided. */
    @Min(value = 1, message = "El máximo de usos debe ser al menos 1.")
    private Integer maxUses;

    /**
     * Optional. Comma-separated SubscriptionPlan names that may use this code.
     * E.g. "ESENCIAL,ASISTENTE". Null or blank = code applies to ALL plans (P2 default).
     *
     * Valid values: ESENCIAL, ASISTENTE, SECRETARIA, OFICINA (case-insensitive — service normalises).
     * Frontend sends a comma-separated string; service validates each token against SubscriptionPlan enum.
     */
    @Size(max = 200, message = "El campo applicablePlans no puede superar los 200 caracteres.")
    private String applicablePlans;

    /** Optional. Free-form description, e.g. "Early adopter Q2 2026". */
    @Size(max = 255)
    private String description;
}
