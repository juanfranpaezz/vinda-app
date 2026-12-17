package com.vinda.vinda.model.enums;

/**
 * Política de la empresa cuando el cliente no paga el saldo restante antes del deadline.
 * Configurable per-business via Company.cancellationPolicyOnUnpaid.
 *
 * <p>Default sugerido en onboarding: AUTO_CANCEL (revoca el turno sin fricción para el owner).
 * Laura usa AUTO_CANCEL con preChargeHoursBeforeAppointment=48 — configurado via UI, no hardcodeado.
 *
 * <p>feedback_no_hardcode_configurable.md: cada negocio puede elegir su política.
 * Nunca hardcodear "cancelar siempre" ni "48h siempre" — estos son los defaults, no la regla.
 *
 * (LF-2 2026-04-28)
 */
public enum CancellationPolicyOnUnpaid {

    /**
     * Cancela el turno automáticamente + notifica al cliente por email (LF-3).
     * El owner NO tiene que hacer nada — el sistema actúa solo.
     * Recomendado para negocios con alta demanda (Laura).
     */
    AUTO_CANCEL,

    /**
     * No cancela automáticamente. Marca el turno como PAYMENT_OVERDUE_PENDING
     * y notifica al owner (email + in-app) para que decida.
     * Útil para negocios donde el owner prefiere hablar con el cliente antes de cancelar.
     */
    ALERT_OWNER,

    /**
     * Cancela el turno + aplica 1 strike al ClientStrike del cliente en esta empresa.
     * Acumula historial: el cliente que repite el patrón queda marcado.
     * Usa el sistema existente de strikes (StrikeService.addStrike).
     */
    STRIKE_SYSTEM,

    /**
     * Reservado para V2.0 — webhook stub hacia URL configurada por el owner.
     * V1.0: no-op (se loguea el evento, el owner configura su propia integración).
     * No se cancela ni se aplica strike — el control queda del lado externo del negocio.
     */
    CUSTOM
}
