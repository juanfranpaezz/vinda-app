package com.vinda.vinda.model.enums;

/**
 * Método de pago registrado manualmente por owner/profesional (efectivo, tarjeta, etc.).
 * Distinto de {@link PaymentMethod} que indica el modo de reserva (STANDARD, CREDIT, FIXED_CLASS_MONTHLY).
 */
public enum ManualPaymentMethod {
    CASH,
    CARD,
    TRANSFER,
    MERCADO_PAGO,
    /** PayPal — agregado V1.0 Laura (psicóloga internacional, clientes USD/EUR). */
    PAYPAL,
    INSURANCE,
    OBRA_SOCIAL,
    OTHER
}
