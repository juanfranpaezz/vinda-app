package com.vinda.vinda.model.dto.payment.paypal;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Response DTO de captureOrder — retorna el resultado del cobro server-side al frontend.
 *
 * PP-T3 2026-05-06 — Modelo 1 pass-through.
 *
 * El frontend usa este DTO para decidir si mostrar "Pago exitoso" o "Procesando...".
 * NOTA: el estado FINAL de verdad (APPROVED) solo viene via webhook server-side
 * (PAYMENT.CAPTURE.COMPLETED). captureOrder devuelve status="COMPLETED" de PayPal,
 * pero VINDA marca el appointment como APPROVED solo cuando llega el webhook (defensa-en-profundidad).
 *
 * Status mapping PayPal → OnlinePaymentStatus:
 *   "COMPLETED" → APPROVED (pending webhook confirmation — see processWebhookEvent)
 *   "DECLINED"  → REJECTED
 *   "PENDING"   → PENDING
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaypalCaptureResultDTO {

    /**
     * PayPal capture ID (ej: "2GG279541U471931P").
     * Persiste en Appointment.paypalCaptureId para auditoría y reconciliación.
     */
    private String captureId;

    /**
     * Estado del capture según PayPal: "COMPLETED", "DECLINED", "PENDING", "PARTIALLY_REFUNDED".
     * El frontend usa "COMPLETED" para mostrar "Pago procesado — confirmación en breve".
     */
    private String status;

    /**
     * Email del pagador (payer.email_address de PayPal).
     * Persiste en Appointment.paypalPayerEmail para UX del owner (ver quién pagó).
     * NULL si PayPal no lo incluye (algunos flows guest checkout no lo exponen).
     */
    private String payerEmail;

    /**
     * Amount cobrado (currency_code + value del capture).
     * Formato: "USD 10.00". Solo informativo — no se usa en cálculos.
     * NULL si el capture no incluye amount_breakdown.
     */
    private String amountCaptured;
}
