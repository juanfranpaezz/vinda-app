package com.vinda.vinda.model.dto.payment.paypal;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO con los datos de la cuenta PayPal Business vinculada a una empresa VINDA.
 *
 * Account-info feature (2026-05-12): muestra al owner qué cuenta tiene conectada
 * para darle certeza visual de que la app está apuntando a la cuenta correcta.
 *
 * Plan B documentado (seguridad + practicidad):
 *   La API PayPal /v1/identity/oauth2/userinfo con client_credentials grant
 *   devuelve datos de la APLICACIÓN (app registrada), NO del MERCHANT (dueño
 *   de la cuenta Business). Los scopes necesarios para datos del merchant
 *   (paypalattributes) requieren OAuth 2.0 con intervención del usuario —
 *   incompatible con el modelo VINDA self-serve (Modelo 1, PP-T3).
 *
 *   Por lo tanto, este DTO se construye EXCLUSIVAMENTE desde los campos ya
 *   persistidos en Company — sin llamada extra a PayPal API. Esto es más
 *   confiable (no depende de disponibilidad de PayPal API) y más seguro
 *   (no requiere nuevo access token solo para lectura de datos de config).
 *
 * Seguridad:
 *   - clientIdMasked: prefijo 4 chars + "..." + últimos 3 chars. Nunca completo.
 *   - webhookIdMasked: "****" + últimos 4 chars. Si es null, campo omitido (null).
 *   - paypalClientSecretEncrypted: NUNCA incluido aquí — campo excluido por diseño.
 *
 * R-04 multi-tenant: el controller garantiza que la empresa es del owner autenticado.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaypalAccountInfoDTO {

    /**
     * Client ID ofuscado del owner: "AeA1...Oy9".
     * No nulo si la integración está activa (sería inconsistente que sea null con enabled=true).
     */
    private String clientIdMasked;

    /**
     * Merchant ID de PayPal capturado del primer webhook (trust-on-first-use).
     * Null hasta que el primer pago real / de prueba llegue y se procese.
     * Cuando está presente, confirma que el pipeline de pagos funcionó end-to-end.
     */
    private String merchantId;

    /**
     * Modo de operación: "LIVE" o "SANDBOX".
     * Nunca null si la integración está activa.
     */
    private String mode;

    /**
     * WebhookId enmascarado: "****ABCD" (últimos 4 chars precedidos de asteriscos).
     * Null si el owner no configuró webhookId todavía.
     * Permite confirmar visualmente que el ID correcto está cargado sin exponer el valor completo.
     */
    private String webhookIdMasked;
}
