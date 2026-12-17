package com.vinda.vinda.model.dto.service;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * DTO de respuesta para un precio de servicio.
 *
 * Corresponde a la entity ServicePrice. Incluye el id para que el frontend
 * pueda hacer PATCH/DELETE a un precio específico (ej. desactivar precio USD
 * sin tocar el precio ARS del mismo servicio).
 *
 * @since 2026-05-10 (CEO Q8=B: multi-moneda por servicio)
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ServicePriceResponseDTO {

    private Long id;

    /** Código ISO 4217 (ej. "ARS", "USD"). Siempre 3 chars en mayúsculas. */
    private String currency;

    /**
     * Monto en la moneda indicada.
     * precision=12, scale=2 — suficiente para ARS inflacionario sin perder centavos.
     */
    private BigDecimal amount;

    /** Si este precio está activo y visible para el cliente. */
    private Boolean active;
}
