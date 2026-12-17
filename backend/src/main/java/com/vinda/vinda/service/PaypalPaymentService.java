package com.vinda.vinda.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.vinda.vinda.exception.InvalidPaypalCredentialsException;
import com.vinda.vinda.exception.PaypalAuthException;
import com.vinda.vinda.exception.PaypalConnectionException;
import com.vinda.vinda.exception.PaypalRetriableException;
import com.vinda.vinda.model.dto.payment.paypal.PaypalAccountInfoDTO;
import com.vinda.vinda.model.dto.payment.paypal.PaypalCaptureResultDTO;
import com.vinda.vinda.model.dto.payment.paypal.PaypalOrderDTO;
import com.vinda.vinda.model.dto.payment.paypal.PaypalStatusDTO;
import com.vinda.vinda.model.entity.Company;

/**
 * Service interface for PayPal Standard Checkout (Modelo 1 — pass-through).
 *
 * PP-T3 2026-05-06 — Modelo 1 architecture:
 *   - Each pyme owns their PayPal Business account independently.
 *   - VINDA stores paypalClientId (public) + paypalClientSecretEncrypted (AES-256-GCM).
 *   - VINDA obtains a per-pyme access token (client_credentials OAuth2 grant) server-side.
 *   - Money flows DIRECTLY from client to pyme PayPal account — VINDA never touches funds.
 *   - VINDA's revenue model: monthly subscription billed via MP (separate, not PayPal).
 *
 * Flow overview:
 *   1. createOrder   → frontend receives paypalOrderId + approveUrl
 *   2. Smart Button  → client approves payment in PayPal pop-up
 *   3. captureOrder  → VINDA captures server-side; marks appointment PENDING_PAYMENT
 *   4. webhook       → PayPal sends PAYMENT.CAPTURE.COMPLETED; VINDA marks APPROVED (final)
 *
 * Security invariants:
 *   - Never log client_secret or access tokens (PP-T3 §logging rules).
 *   - X-Idempotency-Key on captureOrder (prevents double-charge on retry).
 *   - Webhook signature delegated to PaypalWebhookVerifier (PP-T4, stub in V1.0).
 *   - companyId always validated before operating (R-04 multi-tenant).
 */
public interface PaypalPaymentService {

    /**
     * Creates a PayPal order for the given appointment.
     *
     * Uses the company's PayPal credentials (paypalClientId + paypalClientSecretEncrypted)
     * to obtain an access token, then calls POST /v2/checkout/orders on PayPal API.
     *
     * The amount is determined by the appointment's service configuration:
     *   - service.depositRequired=true  → depositAmount (or full price if no deposit configured)
     *   - service.depositRequired=false → full service.price
     * Currency: hardcoded USD (PP-T0 PoC confirmed ARS = HTTP 422 CURRENCY_NOT_SUPPORTED).
     *
     * The paypalOrderId is persisted to Appointment.paypalOrderId immediately so that
     * out-of-order webhooks can reconcile.
     *
     * @param appointmentId ID of the appointment being paid
     * @param companyId     tenant context — must match appointment.company (R-04)
     * @return DTO with paypalOrderId + approveUrl + status
     * @throws PaypalAuthException      if company's credentials are invalid/expired (HTTP 401)
     * @throws PaypalRetriableException if PayPal API is unavailable (HTTP 5xx / timeout)
     * @throws com.vinda.vinda.exception.EntityNotFoundException if appointment not found
     * @throws IllegalStateException    if company has paypalEnabled=false or missing credentials
     */
    PaypalOrderDTO createOrder(Long appointmentId, Long companyId);

    /**
     * Variante extendida de {@link #createOrder(Long, Long)} con bandera para distinguir
     * SEÑA (deposit) vs SALDO RESTANTE (remaining payment) — habilita el modelo Laura
     * de split por profesional (LF-7 Q1=A invertido + Q3=B, 2026-05-16).
     *
     * <p><b>Modelo Laura (invertido respecto a LF-6 MP):</b>
     * <ul>
     *   <li>{@code isRemainingPayment = false} (seña): SIEMPRE usa credenciales del owner.
     *       La seña entera va a la cuenta PayPal Business del owner — sin importar si el
     *       split está activo o si el profesional tiene credenciales cargadas. Esto encapsula
     *       "la seña le pertenece al negocio (owner), el resto le pertenece al profesional".</li>
     *   <li>{@code isRemainingPayment = true} (saldo restante): invoca
     *       {@link com.vinda.vinda.service.PaypalProfessionalSplitService#resolveCredentialsForRemainingPayment}.
     *       Si el service retorna credenciales del profesional (split activo + profesional ≠ owner
     *       + paypalSplitActive=true + clientId/secret válidos) → usa esas credenciales para que
     *       el dinero vaya DIRECTAMENTE a la cuenta PayPal del profesional. Caso contrario
     *       (split apagado, sin profesional, profesional==owner Q2=A, credenciales vacías) →
     *       fallback transparente a credenciales del owner.</li>
     * </ul>
     *
     * <p>Cuando aplica el split, persiste {@code Appointment.paypalPayoutProfessionalId} con el
     * id del profesional destinatario — sirve para auditoría y para el futuro dashboard "Mis
     * cobros" del profesional (Q4=A, fuera de scope esta tarea).
     *
     * <p>El método original {@link #createOrder(Long, Long)} delega a este con
     * {@code isRemainingPayment=false} — mantiene retrocompatibilidad con callers existentes
     * (hoy no hay ninguno en producción, pero el contrato queda explícito).
     *
     * @param appointmentId       ID del turno que se está cobrando
     * @param companyId           tenant context — debe coincidir con appointment.company (R-04)
     * @param isRemainingPayment  TRUE para saldo restante (intenta split al profesional);
     *                            FALSE para seña (siempre va al owner)
     * @return DTO con paypalOrderId + approveUrl + status
     */
    PaypalOrderDTO createOrder(Long appointmentId, Long companyId, boolean isRemainingPayment);

    /**
     * Captures a PayPal order after the payer approves it in the Smart Button pop-up.
     *
     * Calls POST /v2/checkout/orders/{paypalOrderId}/capture with an X-Idempotency-Key
     * to prevent double-charge on network retries. Marks Appointment.paypalPaymentStatus=PENDING
     * immediately (final APPROVED state comes via processWebhookEvent when PayPal confirms).
     *
     * Idempotency: if PayPal returns HTTP 422 ORDER_ALREADY_CAPTURED, this method
     * returns the existing capture result instead of throwing — safe for client retries.
     *
     * @param paypalOrderId the order ID returned by createOrder (from Smart Button data.orderID)
     * @param appointmentId appointment being captured — used to load company credentials
     *                      and update paypalPaymentStatus
     * @return DTO with captureId + status + payerEmail + amountCaptured
     * @throws PaypalAuthException      if access token expired between createOrder and capture (401)
     * @throws PaypalRetriableException if PayPal API is unavailable (5xx / timeout / 429)
     */
    PaypalCaptureResultDTO captureOrder(String paypalOrderId, Long appointmentId);

    /**
     * Processes an incoming PayPal webhook event.
     *
     * Called by PaypalWebhookController (PP-T6) for POST /api/paypal/webhook.
     * Validates signature via PaypalWebhookVerifier (PP-T4 real impl) and reconciles
     * the event with the corresponding appointment.
     *
     * NOTE: when configuring PayPal Developer panel webhook URL, the canonical path is
     * `/api/paypal/webhook` (not `/api/payments/paypal/webhook`). G-08 fix 2026-05-06.
     *
     * Supported event types:
     *   - PAYMENT.CAPTURE.COMPLETED  → mark appointment APPROVED
     *   - PAYMENT.CAPTURE.REFUNDED   → mark appointment REFUNDED
     *   - PAYMENT.CAPTURE.DENIED     → mark appointment REJECTED
     *   - CHECKOUT.ORDER.APPROVED    → informational, no state change
     *
     * Idempotency: if appointment already in target status, method is a no-op (returns silently).
     *
     * Anti-IDOR (R-04): payee.merchant_id in payload MUST match Company.paypalMerchantId.
     * Trust-on-first-use: if paypalMerchantId is NULL (first webhook), set it from payload.
     *
     * Webhook signature validation (PP-T4 real, fail-closed):
     *   PaypalWebhookVerifier calls PayPal /v1/notifications/verify-webhook-signature.
     *   If verification fails or webhookId is missing → method returns immediately (event discarded).
     *   The 5 transmission headers + rawBody must be passed by the controller exactly as received.
     *
     * @param eventType        PayPal webhook event type (e.g. "PAYMENT.CAPTURE.COMPLETED")
     * @param payload          full webhook JSON body (already parsed as JsonNode)
     * @param rawBody          full webhook JSON body as raw string (for signature verification)
     * @param authAlgo         PAYPAL-AUTH-ALGO header from the webhook HTTP request
     * @param certUrl          PAYPAL-CERT-URL header from the webhook HTTP request
     * @param transmissionId   PAYPAL-TRANSMISSION-ID header from the webhook HTTP request
     * @param transmissionSig  PAYPAL-TRANSMISSION-SIG header from the webhook HTTP request
     * @param transmissionTime PAYPAL-TRANSMISSION-TIME header from the webhook HTTP request
     */
    void processWebhookEvent(String eventType, JsonNode payload, String rawBody,
                             String authAlgo, String certUrl,
                             String transmissionId, String transmissionSig, String transmissionTime);

    /**
     * Conecta la cuenta PayPal Business del owner a una empresa VINDA.
     *
     * D2 2026-05-10 — Modelo 1 pass-through, voto CEO Q6 V1.0 self-serve:
     *   1. Valida las credenciales contra PayPal API llamando a /v1/oauth2/token con
     *      grant_type=client_credentials. Si responde 401 → InvalidPaypalCredentialsException
     *      (mensaje user-facing en castellano para que el owner sepa que las credenciales
     *      están mal o el modo no coincide).
     *   2. Si responde 5xx, timeout o 4xx distinto de 401 → PaypalConnectionException
     *      (retry sugerido al owner).
     *   3. Si valida OK, cifra el secret con AES-256-GCM via EncryptedStringConverter
     *      (transparente — JPA aplica el converter al persistir).
     *   4. Persiste en Company:
     *      - paypalClientId (texto plano, es público)
     *      - paypalClientSecretEncrypted (cifrado por converter)
     *      - paypalMode (LIVE o SANDBOX)
     *      - paypalWebhookId (texto plano si vino, NULL si el owner lo configura después)
     *      - paypalEnabled = true
     *
     * Multi-tenant (R-04): el controller ya validó @PreAuthorize antes de invocar.
     * Este service confía en que companyId es la empresa correcta del owner llamante.
     *
     * Seguridad: NUNCA loguea el secret. Las credenciales se sobrescriben sobre los
     * campos previos de Company (si el owner re-conecta, se reemplaza el secret viejo).
     *
     * @param companyId          empresa cuyas credenciales PayPal se están configurando
     * @param paypalClientId     clientId público desde panel PayPal Developer
     * @param paypalClientSecret secret opaco (texto plano — se cifra al persistir)
     * @param paypalMode         "LIVE" o "SANDBOX"
     * @param paypalWebhookId    webhookId del panel PayPal (puede ser null o vacío)
     * @return PaypalStatusDTO con el estado post-conexión (siempre connected=true,
     *         enabled=true; webhookConfigured según haya venido webhookId o no)
     * @throws InvalidPaypalCredentialsException si PayPal responde 401 al token
     * @throws PaypalConnectionException        si PayPal no está disponible (5xx, timeout, 4xx≠401)
     * @throws com.vinda.vinda.exception.EntityNotFoundException si la empresa no existe
     */
    PaypalStatusDTO connectAccount(Long companyId,
                                   String paypalClientId,
                                   String paypalClientSecret,
                                   String paypalMode,
                                   String paypalWebhookId);

    /**
     * Desconecta la cuenta PayPal de una empresa: limpia los 6 campos PayPal y
     * pone paypalEnabled = false.
     *
     * D2 2026-05-10 — operación idempotente: si la empresa ya estaba desconectada,
     * no falla (return silente). Útil para que el owner pueda "limpiar" antes de
     * volver a conectar con credenciales distintas.
     *
     * NO cancela órdenes / capturas previas: si hay turnos APPROVED con captureId
     * antiguo, se preservan en Appointment.paypalCaptureId (solo se desconectan las
     * credenciales en Company para frenar nuevos cobros).
     *
     * Multi-tenant (R-04): el controller ya validó @PreAuthorize.
     *
     * @param companyId empresa a desconectar
     * @throws com.vinda.vinda.exception.EntityNotFoundException si la empresa no existe
     */
    void disconnectAccount(Long companyId);

    /**
     * Devuelve el estado actual de la integración PayPal para una empresa.
     *
     * D2 2026-05-10 — usado por GET /api/integrations/paypal/status. NO requiere
     * llamadas a PayPal API (solo lee Company). Si el frontend quiere validar que
     * las credenciales siguen vivas, debe llamar a un endpoint /test (no incluido en V1.0).
     *
     * @param company empresa cuyo estado PayPal se consulta
     * @return DTO con connected/enabled/mode/webhookConfigured/webhookValidated, etc.
     */
    PaypalStatusDTO getStatus(Company company);

    /**
     * Devuelve los datos de la cuenta PayPal vinculada para mostrarle al owner
     * qué cuenta tiene conectada (certeza visual de que es la cuenta correcta).
     *
     * Account-info feature (2026-05-12): complementa /status (que dice si hay conexión)
     * con datos de identificación de la cuenta (clientIdMasked, merchantId, webhookIdMasked).
     *
     * Plan B — NO llama a PayPal API: la API /v1/identity/oauth2/userinfo con
     * client_credentials devuelve datos de la APP registrada, no del MERCHANT.
     * Los scopes para datos del merchant requieren OAuth 2.0 con intervención del usuario,
     * que es incompatible con el Modelo 1 self-serve de VINDA. Los datos se leen
     * directamente de Company (ya validados y persistidos al conectar).
     *
     * Seguridad: paypalClientSecretEncrypted NUNCA se incluye. webhookId se enmascara
     * siempre ("****ABCD"). clientId se muestra con prefijo ofuscado.
     *
     * @param company empresa cuyo resumen PayPal se consulta
     * @return DTO con clientIdMasked, merchantId, mode, webhookIdMasked
     * @throws IllegalStateException si la empresa no tiene PayPal conectado
     */
    PaypalAccountInfoDTO getAccountInfo(Company company);
}
