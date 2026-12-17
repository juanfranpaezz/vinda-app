package com.vinda.vinda.model.enums;

/**
 * Ciclo de facturación de la suscripción de una empresa (Pricing V4 — D6.1 2026-04-28).
 *
 * <p>Decisiones (Bloque I CEO 2026-04-27):
 * <ul>
 *   <li>{@link #MONTHLY} — default. Cobro recurrente cada 30 días desde {@code planSelectedAt}.</li>
 *   <li>{@link #ANNUAL} — descuento 20% (decisión I-A). Cobro inicial de 12 meses,
 *       siguiente cobro a los 365 días. Implementación nativa MP requiere validación
 *       sandbox en Fase F (D5 §10 — defererable a V1.5 si MP no soporta {@code frequency: yearly}).</li>
 * </ul>
 *
 * <p>El enum se almacena como {@code VARCHAR(20)} en MySQL via {@code @Enumerated(STRING)}.
 */
public enum BillingCycle {

    /** Cobro mensual recurrente (default). */
    MONTHLY,

    /** Cobro anual con descuento 20% (Bloque I-A 2026-04-27). */
    ANNUAL
}
