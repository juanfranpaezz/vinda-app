package com.vinda.vinda.model.dto.payment.paypal;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Response DTO de createOrder — returned to the frontend so the Smart Button
 * can redirect the payer to PayPal's approval URL.
 *
 * PP-T3 2026-05-06 — Modelo 1 pass-through.
 *
 * Campos:
 * - paypalOrderId: ID opaco de PayPal (ej "1AB23456CD789012E"). El frontend lo pasa
 *   de vuelta en captureOrder. NUNCA expone info financiera sensible.
 * - approveUrl: URL a la que el frontend navega/muestra en pop-up para que el cliente
 *   apruebe el pago (contiene HATEOAS link rel="approve" del order de PayPal).
 * - status: estado inicial del order (esperamos "CREATED").
 *
 * El frontend usa paypalOrderId como opaque token para captureOrder server-side.
 * Nunca llama directamente a PayPal API con él — todo el capture es server-side (§4.3).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaypalOrderDTO {

    /**
     * PayPal order ID (ej: "1AB23456CD789012E").
     * El frontend devuelve este valor en el payload de captureOrder.
     * También se persiste en Appointment.paypalOrderId para reconciliación webhook.
     */
    private String paypalOrderId;

    /**
     * URL de aprobación del pago por el comprador.
     * Extraída del link rel="approve" en la response de PayPal POST /v2/checkout/orders.
     * El Smart Button JS SDK usa este valor internamente — no se renderiza directamente en HTML.
     */
    private String approveUrl;

    /**
     * Estado del order recién creado. PayPal devuelve "CREATED" en el happy path.
     * Valores posibles: CREATED | SAVED | APPROVED | VOIDED | COMPLETED | PAYER_ACTION_REQUIRED.
     */
    private String status;
}
