package com.vinda.vinda.model.dto.payment.paypal;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Response DTO de {@code GET /api/paypal/orders/public-config?appointmentId={id}} —
 * el frontend usa estos valores para inicializar el JS SDK PayPal antes de renderizar
 * el Smart Button.
 *
 * <p>LF-7 plumbing 2026-05-17 — pieza faltante post-creación de {@code PaypalSmartButton.jsx}:
 * el componente recibe {@code paypalPublicClientId} por prop; este endpoint es quien
 * resuelve qué clientId corresponde a la company del turno.
 *
 * <p>Campos:
 * <ul>
 *   <li>{@code clientId}: PayPal Business client_id PÚBLICO del owner (NO ofuscado).
 *       PayPal lo documenta como public-by-design — el JS SDK lo serializa al query
 *       string del script de paypal.com (visible en DevTools). El secret jamás viaja.</li>
 *   <li>{@code currency}: hardcoded "USD" en V1.0 — PP-T0 confirmó ARS = HTTP 422
 *       CURRENCY_NOT_SUPPORTED. El frontend ya hardcodea USD también; devolverlo
 *       desde el backend mantiene single source of truth para cuando V2 soporte multi-currency.</li>
 *   <li>{@code mode}: "LIVE" o "SANDBOX". El SDK NO recibe este valor por query string,
 *       pero el frontend lo usa para decidir si carga el endpoint de sandbox de PayPal
 *       (futuro) o muestra un banner de testing. Default "LIVE".</li>
 * </ul>
 *
 * <p>Por qué endpoint separado del {@code PaypalStatusDTO} del owner:
 * el flujo consumer (cliente final pagando) necesita el clientId COMPLETO para
 * inicializar el SDK. {@code PaypalStatusDTO} entrega clientId ofuscado al panel
 * admin del owner (otra audiencia, otro contrato).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaypalPublicConfigResponseDTO {

    /**
     * PayPal Business client_id PÚBLICO del owner de la company del turno.
     * NO ofuscado — público by design del SDK PayPal Smart Button (paypal.com/sdk/js?client-id=X).
     * El secret correspondiente vive cifrado en Company.paypalClientSecretEncrypted (NUNCA expuesto).
     */
    private String clientId;

    /**
     * Currency ISO 4217. Hardcoded "USD" en V1.0 (PP-T0: ARS = 422 CURRENCY_NOT_SUPPORTED).
     * Devuelto desde el backend para que el frontend NO hardcodee — si V2 soporta multi-currency,
     * un solo cambio backend habilita el flujo completo.
     */
    private String currency;

    /**
     * "LIVE" o "SANDBOX". Reflejo del campo {@code Company.paypalMode}.
     * El SDK PayPal usa el mismo dominio (paypal.com/sdk/js) en ambos modos; el modo
     * se manifiesta en cuál merchant procesa el cobro. Frontend lo usa solo para UI
     * (banner amarillo "modo de prueba" si SANDBOX).
     */
    private String mode;
}
