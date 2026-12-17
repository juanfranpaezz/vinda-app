package com.vinda.vinda.model.dto.payment.paypal;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Response DTO con el estado de integración PayPal de una empresa.
 * Retornado por GET /api/payments/paypal/status?companyId={id}
 *
 * Modelo 1 pass-through (PP-T2 2026-05-06): informa al owner si su cuenta PayPal
 * está correctamente conectada y en qué modo opera.
 *
 * No expone paypalClientId completo por UI (mostraría prefijo ofuscado "AeA1...Oy9" en frontend).
 * No expone paypalMerchantId (es dato interno de reconciliación anti-IDOR).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaypalStatusDTO {

    /**
     * Si PayPal está habilitado para esta empresa (Company.paypalEnabled).
     * TRUE = Smart Button se renderiza en booking si el servicio lo acepta.
     */
    private boolean enabled;

    /**
     * Modo de operación actual: "SANDBOX" o "LIVE".
     * NULL si el pyme nunca configuró PayPal.
     */
    private String mode;

    /**
     * Prefijo ofuscado del client_id para mostrar en UI ("AeA1...Oy9").
     * NULL si el pyme no configuró client_id aún.
     * Se ofusca para evitar mostrar el ID completo en UI (aunque es público, es buena práctica UX).
     */
    private String clientIdPrefix;

    /**
     * Si hay un client_id configurado (útil para UI: mostrar botón "Configurar" vs "Actualizar").
     * TRUE cuando paypalClientId != null en Company.
     */
    private boolean connected;

    /**
     * Si el merchant ID ya fue capturado del primer webhook.
     * TRUE = al menos un pago real llegó y fue procesado → configuración validada end-to-end.
     * FALSE = client_id configurado pero ningún webhook llegó aún.
     */
    private boolean webhookValidated;

    /**
     * Si el owner ya configuró el webhookId en su panel PayPal Developer y lo guardó
     * en VINDA. Distinto de {@link #webhookValidated} — eso indica que un webhook
     * REAL ya llegó; este solo dice "el ID está cargado".
     *
     * Lo usa la UI para decidir qué mostrar:
     *   - webhookConfigured=false → CTA "Configurá el webhook en PayPal" (link al
     *     tutorial paso 4).
     *   - webhookConfigured=true && webhookValidated=false → "Esperando primer
     *     webhook de prueba".
     *   - ambos TRUE → "Integración 100% activa".
     *
     * Field nuevo D4 2026-05-10.
     */
    private boolean webhookConfigured;

    /**
     * Timestamp del último cambio en la configuración PayPal (Company.updatedAt como proxy).
     * Permite al owner saber cuándo se modificó por última vez.
     * NULL si nunca fue configurado.
     */
    private LocalDateTime lastUpdatedAt;

    /**
     * Mensaje de error opcional (si la última validación del client_id falló).
     * NULL si no hay error activo.
     * Ejemplo: "Client ID inválido: respuesta 401 de PayPal API"
     */
    private String errorMessage;

    /**
     * Si hay un Client Secret configurado (encriptado).
     * PP-T7: usado por la UI para diferenciar estados:
     *   - connected=true, hasSecret=false  → "Falta el Client Secret"
     *   - connected=true, hasSecret=true   → "Configuración completa"
     *   - connected=false                  → "No configurado"
     * El secret real NUNCA se expone en ningún DTO de respuesta.
     */
    private boolean hasSecret;
}
