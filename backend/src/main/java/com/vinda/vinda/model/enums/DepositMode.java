package com.vinda.vinda.model.enums;

/**
 * Modo de cálculo de la seña al reservar un turno (LF-1 2026-04-28).
 *
 * PERCENT: la seña es un porcentaje del precio del servicio.
 *          Usa Service.depositPercent (BigDecimal 0.00–100.00).
 *          Service.depositAmount debe ser NULL en este modo.
 *
 * FIXED:   la seña es un monto fijo en la moneda del servicio (legacy D4).
 *          Usa Service.depositAmount.
 *          Service.depositPercent debe ser NULL en este modo.
 *
 * Invariante XOR: exactamente uno de (depositPercent, depositAmount) es NOT NULL
 * cuando depositRequired = true. Validado en Service.@PrePersist/@PreUpdate.
 *
 * Default recomendado para negocios nuevos: PERCENT con depositPercent configurable
 * por el owner. Laura usará PERCENT 35.00 — configurado por UI, no hardcodeado.
 */
public enum DepositMode {
    PERCENT,
    FIXED
}
