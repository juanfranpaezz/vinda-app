package com.vinda.vinda.model.enums;

/**
 * Supported payment gateway providers.
 * MERCADOPAGO = MercadoPago Checkout Pro (suscripción VINDA-al-pyme + depósito cliente).
 * PAYPAL = PayPal Standard Checkout Modelo 1 pass-through (PP-T1 2026-05-06):
 *   plata va DIRECTA del cliente a la cuenta PayPal Business del pyme — VINDA no toca el dinero.
 */
public enum PaymentProvider {
    MERCADOPAGO,
    // PP-T1 2026-05-06: Standard Checkout Modelo 1 pass-through. No OAuth, no custodial.
    // La plata va directo del cliente al PayPal Business del pyme; VINDA solo registra la referencia.
    PAYPAL
}
