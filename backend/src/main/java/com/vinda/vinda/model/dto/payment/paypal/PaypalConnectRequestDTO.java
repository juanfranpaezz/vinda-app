package com.vinda.vinda.model.dto.payment.paypal;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request DTO para que el owner conecte su cuenta PayPal Business a VINDA.
 * Usado en POST /api/integrations/paypal/connect.
 *
 * Modelo 1 pass-through (PP-T2 2026-05-06, extendido D1 2026-05-10): el owner
 * pega su clientId público + clientSecret + webhookId desde su panel
 * PayPal Developer → My Apps & Credentials.
 *
 * Validaciones:
 * - paypalClientId: alfanumérico + guión y guión bajo, 60-120 chars
 *   (sanity check de formato — la validación real se hace contra PayPal API al guardar).
 * - paypalClientSecret: secreto opaco de PayPal, mínimo 60 chars. NUNCA se loguea.
 * - paypalMode: solo acepta "SANDBOX" o "LIVE" (case-sensitive).
 * - paypalWebhookId: opcional al conectar (puede configurarse después). Si viene,
 *   debe parecer un ID PayPal estándar (alfanumérico ~20 chars).
 *
 * paypalMerchantId NO es un campo de request: se deriva del primer webhook recibido
 * (anti-IDOR: lo pone VINDA, no el owner). Ver Company.paypalMerchantId.
 *
 * Disciplina de seguridad: nunca incluir este DTO en logs ni respuestas — contiene el
 * secret en texto plano (antes de cifrar). El controller debe descartar la referencia
 * después de pasarla al service.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaypalConnectRequestDTO {

    /**
     * Client ID público del pyme desde PayPal Developer Dashboard.
     * Es información pública (distinto al Secret) — no se encripta.
     * Formato PayPal: alfanumérico + guión y guión bajo, típicamente ~80 chars.
     * Sandbox client_id puede tener cualquier longitud en ese rango.
     */
    @NotBlank(message = "El client ID de PayPal es obligatorio")
    @Pattern(
        regexp = "^[A-Za-z0-9_-]{60,120}$",
        message = "El client ID de PayPal debe tener entre 60 y 120 caracteres alfanuméricos"
    )
    private String paypalClientId;

    /**
     * Modo de operación: "SANDBOX" para testing, "LIVE" para producción real.
     * El owner elige según sus credenciales (sandbox app vs live app son distintas en PayPal).
     * Default LIVE en UI: el owner activa sandbox manualmente para testing.
     */
    @NotBlank(message = "El modo PayPal es obligatorio (SANDBOX o LIVE)")
    @Pattern(
        regexp = "^(SANDBOX|LIVE)$",
        message = "El modo PayPal debe ser SANDBOX o LIVE"
    )
    private String paypalMode;

    /**
     * Client Secret del owner desde PayPal Developer Dashboard → My Apps → su app.
     *
     * SECRETO: nunca se loguea, nunca se incluye en respuestas, nunca se persiste en
     * texto plano. El service lo cifra con AES-256-GCM via {@link
     * com.vinda.vinda.util.EncryptedStringConverter} antes de guardarlo en
     * Company.paypalClientSecretEncrypted.
     *
     * Formato PayPal: ~80 chars alfanuméricos + algunos símbolos. Sanity check con
     * mínimo 60 chars (un secret legítimo nunca es más corto). La validación real
     * (es decir, "este secret abre el OAuth con PayPal") la hace el service llamando
     * al endpoint /v1/oauth2/token y verificando que devuelva 200 con access_token.
     */
    @NotBlank(message = "El Client Secret de PayPal es obligatorio")
    @Size(min = 60, max = 200,
        message = "El Client Secret de PayPal debe tener al menos 60 caracteres")
    private String paypalClientSecret;

    /**
     * Webhook ID generado por PayPal cuando el owner registra el webhook de VINDA
     * en su panel PayPal Developer → My Apps → su app → Webhooks tab.
     *
     * OPCIONAL al conectar: el owner puede configurar las credenciales primero y
     * registrar el webhook después. Si está vacío, los webhooks fallarán fail-closed
     * (verifier requiere el webhookId) hasta que el owner lo complete.
     *
     * Formato típico: alfanumérico ~20 chars (ej. "5YU60989W1234567X"). NO secreto
     * según docs PayPal — el secreto real es la clave RSA que PayPal guarda
     * server-side y nunca expone a VINDA.
     */
    @Pattern(
        regexp = "^$|^[A-Za-z0-9_-]{10,40}$",
        message = "El Webhook ID de PayPal debe ser alfanumérico entre 10 y 40 caracteres"
    )
    private String paypalWebhookId;
}
