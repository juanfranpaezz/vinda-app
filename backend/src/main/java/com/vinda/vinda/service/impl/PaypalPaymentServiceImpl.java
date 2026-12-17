package com.vinda.vinda.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.InvalidPaypalCredentialsException;
import com.vinda.vinda.exception.PaypalAuthException;
import com.vinda.vinda.exception.PaypalConnectionException;
import com.vinda.vinda.exception.PaypalRetriableException;
import com.vinda.vinda.model.dto.payment.paypal.PaypalAccountInfoDTO;
import com.vinda.vinda.model.dto.payment.paypal.PaypalCaptureResultDTO;
import com.vinda.vinda.model.dto.payment.paypal.PaypalOrderDTO;
import com.vinda.vinda.model.dto.payment.paypal.PaypalStatusDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.PaypalPayoutLog;
import com.vinda.vinda.model.entity.PaypalUnverifiableWebhook;
import com.vinda.vinda.model.entity.PaypalWebhookEventLog;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.enums.OnlinePaymentStatus;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.PaypalPayoutLogRepository;
import com.vinda.vinda.repository.PaypalUnverifiableWebhookRepository;
import com.vinda.vinda.repository.PaypalWebhookEventLogRepository;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.service.PaypalPaymentService;
import com.vinda.vinda.service.PaypalProfessionalSplitService;
import com.vinda.vinda.service.PaypalProfessionalSplitService.PaypalCredentials;
import com.vinda.vinda.service.paypal.PaypalApiClient;
import com.vinda.vinda.service.paypal.PaypalWebhookVerifier;
import com.vinda.vinda.utils.TimezoneUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * PayPal Standard Checkout implementation — Modelo 1 (pass-through).
 *
 * PP-T3 2026-05-06 — architecture:
 *   1. Obtains per-pyme OAuth2 access token (client_credentials grant) via PaypalApiClient.
 *   2. Delegates HTTP calls to PaypalApiClient (thin HTTP wrapper, testable via WireMock).
 *   3. Business logic (amount calculation, multi-tenant validation, status mapping) lives HERE.
 *   4. Webhook signature verification delegated to PaypalWebhookVerifier (PP-T4 stub in V1.0).
 *
 * Multi-tenant (R-04):
 *   - createOrder: validates companyId matches appointment.company.id before operating.
 *   - captureOrder: loads appointment, validates company has paypalEnabled=true.
 *   - processWebhookEvent: validates payee.merchant_id matches Company.paypalMerchantId
 *     (anti-IDOR: prevents cross-company webhook injection).
 *
 * Currency: hardcoded USD per PP-T0 PoC findings (ARS = HTTP 422 CURRENCY_NOT_SUPPORTED).
 * Amount: snapshot from Appointment.service.price (or depositAmount if deposit-required).
 *
 * Logging discipline:
 *   - Log orderId, companyId, appointmentId — NEVER access tokens, client_secret, or payer email.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaypalPaymentServiceImpl implements PaypalPaymentService {

    private final AppointmentRepository appointmentRepository;
    private final CompanyRepository companyRepository;
    private final PaypalApiClient paypalApiClient;
    private final PaypalWebhookVerifier webhookVerifier;
    // LF-7 (2026-05-16, Q1=A invertido + Q3=B): resuelve credenciales del profesional asignado
    // para el saldo restante bajo modelo Laura. Si retorna empty → fallback a credenciales owner.
    private final PaypalProfessionalSplitService paypalProfessionalSplitService;
    // LF-7 plumbing 2026-05-17: necesitamos cargar el ProfessionalProfile por id en captureOrder
    // y processWebhookEvent cuando Appointment.paypalPayoutProfessionalId != null. Sin esto,
    // PayPal devuelve 401 al capturar — la orden vive en la cuenta del profesional pero el token
    // se obtuvo con credenciales del owner (mismatch de bearer ↔ orden).
    private final ProfessionalProfileRepository professionalProfileRepository;

    // CR-01 fix (2026-05-17): dedup ledger keyed by PAYPAL-TRANSMISSION-ID. PayPal reintenta
    // hasta 25 veces / 3 días si respondemos >3s o ≠2xx. Sin dedup, dos retries concurrentes
    // (T+20ms) ambos leen paypalPaymentStatus=PENDING, ambos escriben APPROVED, el segundo
    // commit dispara OptimisticLockException → 500 → retry loop. Insert-on-UNIQUE garantiza
    // atomicidad a nivel DB.
    private final PaypalWebhookEventLogRepository paypalWebhookEventLogRepository;

    // CR-02 fix (2026-05-17): historical audit trail de payouts (split + owner). Sin esto, la
    // verdad histórica vivía en campos mutables del Appointment — owner reasignando professional
    // post-cobro contamina audit trail. PaypalPayoutLog persiste un row inmutable por cada
    // webhook PAYMENT.CAPTURE.COMPLETED que transiciona el appointment a APPROVED.
    private final PaypalPayoutLogRepository paypalPayoutLogRepository;

    // CR-04 fix (2026-05-17): persistencia explícita de webhooks que no podemos verificar
    // (profesional desconectado mid-flow). Antes se descartaban silenciosos — el dinero del
    // cliente entraba a la cuenta PayPal del profesional pero VINDA mostraba el appointment
    // como PENDING para siempre. Esta tabla habilita el recovery (manual o por job futuro).
    private final PaypalUnverifiableWebhookRepository paypalUnverifiableWebhookRepository;

    @Value("${paypal.api.base-url.live:https://api-m.paypal.com}")
    private String paypalLiveBaseUrl;

    @Value("${paypal.api.base-url.sandbox:https://api-m.sandbox.paypal.com}")
    private String paypalSandboxBaseUrl;

    // ==================== connectAccount / disconnectAccount / getStatus (D2 2026-05-10) ====================

    @Override
    @Transactional
    public PaypalStatusDTO connectAccount(Long companyId,
                                          String paypalClientId,
                                          String paypalClientSecret,
                                          String paypalMode,
                                          String paypalWebhookId) {
        // R-04 multi-tenant: el controller ya validó @PreAuthorize. Cargamos la empresa
        // y persistimos las credenciales sobre ese ámbito.
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new EntityNotFoundException("Empresa no encontrada: " + companyId));

        // R-46: la validación contra PayPal API DEBE ocurrir ANTES de persistir.
        // Si guardamos primero y luego falla 401, el owner queda con credenciales rotas
        // y paypalEnabled=true, lo cual permitiría que el frontend muestre Smart Button
        // que crashea al primer click. Validar primero, persistir después.
        validateCredentialsAgainstPaypal(paypalClientId, paypalClientSecret, paypalMode);

        // El converter @Convert(EncryptedStringConverter) cifra paypalClientSecretEncrypted
        // automáticamente al persistir. Acá asignamos el TEXTO PLANO al campo — JPA aplica
        // el converter en el flush. Nunca loguear este valor en este método.
        company.setPaypalClientId(paypalClientId);
        company.setPaypalClientSecretEncrypted(paypalClientSecret);
        company.setPaypalMode(paypalMode);
        // webhookId opcional al conectar: si el owner no lo configuró todavía, queda NULL
        // y los webhooks fallarán fail-closed hasta que lo complete (decision PP-T4).
        company.setPaypalWebhookId(blankToNull(paypalWebhookId));
        company.setPaypalEnabled(true);

        Company saved = companyRepository.save(company);

        // R-46 disciplina log: NUNCA incluir el secret ni el clientId completo en logs.
        // Solo loguear el companyId y prefijo ofuscado del clientId si es necesario debug.
        log.info("PayPal account connected — companyId={} mode={} webhookIdPresent={}",
                companyId, paypalMode, paypalWebhookId != null && !paypalWebhookId.isBlank());

        return buildStatusDto(saved);
    }

    @Override
    @Transactional
    public void disconnectAccount(Long companyId) {
        // R-04: el controller ya validó ownership. Cargamos y limpiamos los 6 campos.
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new EntityNotFoundException("Empresa no encontrada: " + companyId));

        // Idempotente: si ya estaba desconectada, los setters quedan en null/false sin error.
        // No frenamos turnos APPROVED previos: los campos del Appointment (paypalCaptureId,
        // paypalPayerEmail, etc.) son históricos y se preservan para auditoría.
        company.setPaypalClientId(null);
        company.setPaypalClientSecretEncrypted(null);
        company.setPaypalMerchantId(null);
        company.setPaypalWebhookId(null);
        company.setPaypalMode("LIVE"); // R-46: default LIVE conserva semántica histórica del @Builder.Default
        company.setPaypalEnabled(false);

        companyRepository.save(company);

        log.info("PayPal account disconnected — companyId={}", companyId);
    }

    @Override
    @Transactional(readOnly = true)
    public PaypalStatusDTO getStatus(Company company) {
        if (company == null) {
            throw new EntityNotFoundException("Empresa no proporcionada para consultar estado PayPal.");
        }
        return buildStatusDto(company);
    }

    /**
     * Construye el resumen de cuenta PayPal desde los campos persistidos en Company.
     *
     * Plan B documentado: NO llama a PayPal API /v1/identity/oauth2/userinfo porque
     * ese endpoint con client_credentials grant devuelve datos de la APP registrada,
     * no del MERCHANT Business. Los scopes (paypalattributes) para datos del merchant
     * requieren OAuth 2.0 con consentimiento del usuario — incompatible con Modelo 1.
     *
     * Enmascaramiento del webhookId: solo mostramos los últimos 4 caracteres con "****"
     * delante para que el owner pueda verificar visualmente que el ID correcto está
     * cargado sin exponer el valor completo (que si se filtrara permitiría registrar
     * webhooks espurios contra esta configuración en el panel de PayPal Developer).
     *
     * R-46: centralizado en este método para que el controller sea thin (solo auth +
     * orquestación) y la lógica de enmascaramiento esté en un solo lugar testeable.
     */
    @Override
    @Transactional(readOnly = true)
    public PaypalAccountInfoDTO getAccountInfo(Company company) {
        if (company == null) {
            throw new EntityNotFoundException("Empresa no proporcionada para consultar cuenta PayPal.");
        }

        // Guard: si no hay credenciales, el endpoint debe responder 422 (controller lo mapea).
        // Verificamos aquí para dar un error claro antes del enmascaramiento.
        if (!Boolean.TRUE.equals(company.getPaypalEnabled())
                || company.getPaypalClientId() == null
                || company.getPaypalClientId().isBlank()) {
            throw new IllegalStateException("La empresa no tiene PayPal conectado.");
        }

        // Ofuscar clientId: primeros 4 + "..." + últimos 3.
        // Nunca mostramos el clientId completo aunque sea técnicamente público —
        // es buena práctica UX no exponer credenciales innecesariamente.
        String clientId = company.getPaypalClientId();
        String clientIdMasked;
        if (clientId.length() > 10) {
            clientIdMasked = clientId.substring(0, 4) + "..." + clientId.substring(clientId.length() - 3);
        } else {
            clientIdMasked = clientId;
        }

        // Enmascarar webhookId: "****" + últimos 4 chars. Null si no está configurado.
        // Mostramos solo los últimos 4 para que el owner pueda confirmar que el ID que
        // tiene en su panel de PayPal Developer coincide con el guardado en VINDA.
        String webhookIdMasked = null;
        String webhookId = company.getPaypalWebhookId();
        if (webhookId != null && !webhookId.isBlank()) {
            if (webhookId.length() >= 4) {
                webhookIdMasked = "****" + webhookId.substring(webhookId.length() - 4);
            } else {
                // Webhook ID más corto de 4 chars (no debería ocurrir, pero fail-safe)
                webhookIdMasked = "****" + webhookId;
            }
        }

        // merchantId puede ser null hasta el primer webhook (trust-on-first-use).
        // Lo incluimos tal cual — el frontend muestra "Aún no recibido" si es null.
        String merchantId = company.getPaypalMerchantId();

        log.debug("PayPal account-info built — companyId={} merchantIdPresent={} webhookIdPresent={}",
                company.getId(), merchantId != null, webhookId != null);

        return PaypalAccountInfoDTO.builder()
                .clientIdMasked(clientIdMasked)
                .merchantId(merchantId)
                .mode(company.getPaypalMode())
                .webhookIdMasked(webhookIdMasked)
                .build();
    }

    /**
     * Valida credenciales PayPal llamando al endpoint OAuth /v1/oauth2/token.
     *
     * R-46: hacemos esto en un método aparte para que sea reutilizable en futuras
     * features (ej. botón "re-validar credenciales" en panel owner) y para aislar el
     * mapping de excepciones de PayPal a las nuestras (Auth vs Connection vs Invalid).
     *
     * NUNCA loguea el secret. Si PayPal devuelve 401, mapeamos a
     * {@link InvalidPaypalCredentialsException} con mensaje user-facing castellano.
     * Si devuelve 5xx/timeout/4xx≠401, mapeamos a {@link PaypalConnectionException}.
     */
    private void validateCredentialsAgainstPaypal(String clientId, String clientSecret, String mode) {
        // Resolver base URL según el modo declarado por el owner.
        // R-46: si el owner eligió LIVE pero pegó credenciales SANDBOX (caso típico), PayPal
        // devolverá 401 contra el host LIVE — el mensaje user-facing menciona "modo y
        // credenciales deben coincidir" para guiar el diagnóstico.
        String baseUrl = "SANDBOX".equalsIgnoreCase(mode) ? paypalSandboxBaseUrl : paypalLiveBaseUrl;

        try {
            // PaypalApiClient.getAccessToken hace POST /v1/oauth2/token con Basic Auth.
            // Si devuelve un access_token no nulo/blanco, las credenciales son válidas.
            String accessToken = paypalApiClient.getAccessToken(baseUrl, clientId, clientSecret);

            if (accessToken == null || accessToken.isBlank()) {
                // Defensa-en-profundidad: el client ya lanza PaypalRetriableException si
                // viene vacío, pero por las dudas validamos acá.
                throw new PaypalConnectionException(
                        "PayPal respondió OK pero sin access token. Intentá de nuevo en unos minutos.");
            }
            // Nunca logueamos el accessToken — lo descartamos por scope (sale del método).

        } catch (PaypalAuthException e) {
            // 401 de PayPal — credenciales malas o modo cruzado (LIVE↔SANDBOX).
            // R-11: mensaje user-facing castellano, accionable, sin revelar detalles internos.
            log.warn("PayPal connect validation rejected (401) — credenciales o modo inválidos");
            throw new InvalidPaypalCredentialsException(
                    "Las credenciales que ingresaste no son válidas. Verificá que estén correctas "
                            + "y que el modo (LIVE/SANDBOX) coincida con las credenciales que copiaste "
                            + "del panel PayPal Developer.",
                    e);

        } catch (PaypalRetriableException e) {
            // 5xx, timeout, 429, 4xx-no-401 — PayPal no nos puede validar AHORA.
            log.warn("PayPal connect validation could not complete (PayPal unavailable). httpStatus={}",
                    e.getHttpStatus());
            throw new PaypalConnectionException(
                    "No pudimos validar tus credenciales con PayPal en este momento. "
                            + "Intentá de nuevo en unos minutos.",
                    e);
        }
    }

    /**
     * Mapea una Company a PaypalStatusDTO para responder al frontend.
     * R-46: centralizado para que connect/disconnect/status devuelvan la misma estructura
     * (evita drift entre los tres). Nunca incluye el secret ni el clientId completo.
     */
    private PaypalStatusDTO buildStatusDto(Company company) {
        String clientId = company.getPaypalClientId();
        // Ofuscamos el clientId en UI: prefijo + "..." + últimos 3 chars.
        // Si es muy corto (no debería en realidad), no ofuscamos — mostramos el campo completo.
        String clientIdPrefix = null;
        if (clientId != null && !clientId.isBlank()) {
            if (clientId.length() > 10) {
                clientIdPrefix = clientId.substring(0, 4) + "..." + clientId.substring(clientId.length() - 3);
            } else {
                clientIdPrefix = clientId;
            }
        }

        boolean hasClientId = clientId != null && !clientId.isBlank();
        boolean hasWebhookId = company.getPaypalWebhookId() != null
                && !company.getPaypalWebhookId().isBlank();
        boolean webhookValidated = company.getPaypalMerchantId() != null
                && !company.getPaypalMerchantId().isBlank();

        // R-46: lastUpdatedAt deliberadamente NULL hasta que tengamos un campo de timestamp
        // específico de PayPal en Company. Company.updatedAt no es específico de la integración
        // — cambia con cualquier campo de la empresa. Mejor null que confundir al owner.
        LocalDateTime lastUpdatedAt = null;

        return PaypalStatusDTO.builder()
                .enabled(Boolean.TRUE.equals(company.getPaypalEnabled()))
                .mode(company.getPaypalMode())
                .clientIdPrefix(clientIdPrefix)
                .connected(hasClientId)
                .webhookConfigured(hasWebhookId)
                .webhookValidated(webhookValidated)
                .lastUpdatedAt(lastUpdatedAt)
                .errorMessage(null)
                .build();
    }

    private static String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s;
    }

    // ==================== createOrder ====================

    /**
     * Backward-compatible overload — delega a {@link #createOrder(Long, Long, boolean)} con
     * {@code isRemainingPayment=false} (seña = siempre al owner, sin split).
     *
     * <p>Este es el único método que hoy alguien podría estar invocando — no se rompe nada al
     * agregar la variante con bandera. Cuando exista un flujo "pagar saldo restante con PayPal"
     * desde el frontend, ese caller usará el overload de 3 argumentos con {@code true}.
     */
    @Override
    @Transactional
    public PaypalOrderDTO createOrder(Long appointmentId, Long companyId) {
        // Default: seña — sin split, owner cobra todo. Es el comportamiento histórico pre-LF-7
        // (antes de 2026-05-16 PayPal NUNCA usaba el split, todo iba al owner).
        return createOrder(appointmentId, companyId, false);
    }

    @Override
    @Transactional
    public PaypalOrderDTO createOrder(Long appointmentId, Long companyId, boolean isRemainingPayment) {
        log.info("PayPal createOrder started — appointmentId={} companyId={} isRemainingPayment={}",
                appointmentId, companyId, isRemainingPayment);

        // Load appointment with multi-tenant validation (R-04)
        Appointment appointment = appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new EntityNotFoundException("Turno no encontrado: " + appointmentId));

        // Multi-tenant guard: appointment must belong to the requesting company
        if (appointment.getCompany() == null || !appointment.getCompany().getId().equals(companyId)) {
            throw new SecurityException("Acceso denegado: el turno no pertenece a la empresa " + companyId);
        }

        Company company = appointment.getCompany();

        // Validate PayPal is enabled for this company
        validatePaypalEnabled(company);

        // Resolve amount: deposit if configured, full price otherwise
        String amountUsd = resolveAmountUsd(appointment);

        // LF-7 2026-05-16 (Q1=A invertido + Q3=B): resolver QUÉ cuenta PayPal recibe el cobro.
        // - Seña (isRemainingPayment=false): SIEMPRE owner — modelo Laura "la seña al dueño".
        //   No invocamos al split service para mantener el contrato semántico: la seña pertenece
        //   al negocio (owner), aunque el split global esté activo.
        // - Saldo restante (isRemainingPayment=true): consultamos al split service. Si retorna
        //   credenciales del profesional → cobramos a SU cuenta PayPal. Si retorna empty
        //   (split off, sin profesional, Q2=A bypass, credenciales vacías) → fallback owner.
        ResolvedPaypalCredentials resolved = resolveCredentialsForOrder(appointment, company, isRemainingPayment);

        // Obtain access token usando las credenciales resueltas (puede ser owner O profesional).
        // PaypalApiClient.getAccessToken acepta credenciales como parámetros (no singleton),
        // por eso podemos cambiar de cuenta destinataria por llamada sin tocar la HTTP layer.
        String accessToken = paypalApiClient.getAccessToken(
                resolved.baseUrl, resolved.clientId, resolved.clientSecret);

        // Call PayPal API to create the order — la orden queda vinculada a la cuenta del bearer token,
        // por eso usamos el accessToken resuelto arriba (no el del owner por defecto).
        JsonNode orderResponse = paypalApiClient.createOrder(
                resolved.baseUrl, accessToken, companyId, appointmentId, amountUsd,
                company.getName());

        // Extract order ID and approve URL from response
        String paypalOrderId = orderResponse.path("id").asText(null);
        String status = orderResponse.path("status").asText("CREATED");
        String approveUrl = extractApproveUrl(orderResponse);

        if (paypalOrderId == null || paypalOrderId.isBlank()) {
            throw new IllegalStateException("PayPal response missing order ID — appointmentId=" + appointmentId);
        }

        // Persist paypalOrderId so webhook can reconcile asynchronously
        // Status stays null until capture — PENDING is set after captureOrder completes
        appointment.setPaypalOrderId(paypalOrderId);
        // LF-7 audit trail: si el cobro fue al profesional (split aplicó), guardamos su ID.
        // Sirve para el dashboard "Mis cobros" del profesional (Q4=A, scope separado) y para
        // auditoría histórica. NULL = el cobro fue al owner (default Camino A o seña).
        appointment.setPaypalPayoutProfessionalId(resolved.professionalId);
        appointmentRepository.save(appointment);

        // R-46 logging: nunca el secret. Solo qué tipo de cobro, qué cuenta recibió, qué modo.
        log.info("PayPal createOrder complete — appointmentId={} companyId={} paypalOrderId={} payoutMode={} payoutProfessionalId={} mode={}",
                appointmentId, companyId, paypalOrderId, resolved.payoutMode, resolved.professionalId, resolved.mode);

        return PaypalOrderDTO.builder()
                .paypalOrderId(paypalOrderId)
                .approveUrl(approveUrl)
                .status(status)
                .build();
    }

    // ==================== captureOrder ====================

    @Override
    @Transactional
    public PaypalCaptureResultDTO captureOrder(String paypalOrderId, Long appointmentId) {
        log.info("PayPal captureOrder started — paypalOrderId={} appointmentId={}",
                paypalOrderId, appointmentId);

        Appointment appointment = appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new EntityNotFoundException("Turno no encontrado: " + appointmentId));

        Company company = appointment.getCompany();
        if (company == null) {
            throw new IllegalStateException("Turno " + appointmentId + " no tiene empresa asignada");
        }

        validatePaypalEnabled(company);

        // Idempotency: if already captured, return existing data without calling PayPal again
        if (appointment.getPaypalCaptureId() != null
                && appointment.getPaypalPaymentStatus() == OnlinePaymentStatus.APPROVED) {
            log.info("PayPal captureOrder idempotency hit — appointment already APPROVED — "
                    + "appointmentId={} captureId={}", appointmentId, appointment.getPaypalCaptureId());
            return PaypalCaptureResultDTO.builder()
                    .captureId(appointment.getPaypalCaptureId())
                    .status("COMPLETED")
                    .payerEmail(appointment.getPaypalPayerEmail())
                    .build();
        }

        // LF-7 plumbing 2026-05-17: resolver QUÉ cuenta PayPal capturar contra.
        // Si Appointment.paypalPayoutProfessionalId != null → la orden vive en la cuenta del
        // profesional (porque createOrder usó SUS credenciales). Usar credenciales del owner
        // acá daría 401 PayPal porque el bearer token no matchea el merchant que tiene la orden.
        // Si es null → owner cobró (caso seña / camino A fallback) → credenciales del owner.
        ResolvedPaypalCredentials resolved = resolveCredentialsForCapture(appointment, company);

        String accessToken = paypalApiClient.getAccessToken(
                resolved.baseUrl, resolved.clientId, resolved.clientSecret);
        String baseUrl = resolved.baseUrl;

        // Idempotency key: stable per (appointmentId + paypalOrderId) — survives client retries
        String idempotencyKey = "capture-apt-" + appointmentId + "-" + paypalOrderId;

        JsonNode captureResponse = paypalApiClient.captureOrder(
                baseUrl, accessToken, paypalOrderId, idempotencyKey,
                company.getId(), appointmentId);

        // Extract capture details from response
        // PayPal response structure: purchase_units[0].payments.captures[0]
        JsonNode captureNode = extractCaptureNode(captureResponse);
        String captureId = captureNode != null ? captureNode.path("id").asText(null) : null;
        String captureStatus = captureNode != null ? captureNode.path("status").asText("PENDING") : "PENDING";

        // Payer email: payer.email_address in the order-level response
        String payerEmail = captureResponse.path("payer").path("email_address").asText(null);

        // Amount captured: purchase_units[0].payments.captures[0].amount
        String amountCaptured = null;
        if (captureNode != null) {
            JsonNode amount = captureNode.path("amount");
            if (!amount.isMissingNode()) {
                amountCaptured = amount.path("currency_code").asText("USD")
                        + " " + amount.path("value").asText("0");
            }
        }

        // Update appointment: PENDING until webhook confirms (defense-in-depth §4.3 of plan)
        // The webhook PAYMENT.CAPTURE.COMPLETED will set APPROVED.
        // CR-03 fix (2026-05-17): guard contra 422 ORDER_ALREADY_CAPTURED — extractCaptureNode
        // retorna null cuando PayPal devuelve el shape "UNPROCESSABLE_ENTITY" (capture ya hecha
        // anteriormente). Sin este guard sobreescribíamos el captureId previo con null y el audit
        // trail quedaba huérfano. Mismo patrón que el guard del webhook en línea ~1066 que ya
        // hace el null-check.
        if (captureId != null) {
            appointment.setPaypalCaptureId(captureId);
        }
        appointment.setPaypalPayerEmail(payerEmail);
        // Set PENDING now; processWebhookEvent transitions to APPROVED
        appointment.setPaypalPaymentStatus(OnlinePaymentStatus.PENDING);
        appointmentRepository.save(appointment);

        log.info("PayPal captureOrder complete — appointmentId={} paypalOrderId={} captureId={} captureStatus={}",
                appointmentId, paypalOrderId, captureId, captureStatus);

        return PaypalCaptureResultDTO.builder()
                .captureId(captureId)
                .status(captureStatus)
                .payerEmail(payerEmail)
                .amountCaptured(amountCaptured)
                .build();
    }

    // ==================== processWebhookEvent ====================

    @Override
    @Transactional
    public void processWebhookEvent(String eventType, JsonNode payload, String rawBody,
                                    String authAlgo, String certUrl,
                                    String transmissionId, String transmissionSig, String transmissionTime) {
        log.info("PayPal webhook received — eventType={} transmissionId={}", eventType, transmissionId);

        // CR-01 fix (2026-05-17): dedup keyed by PAYPAL-TRANSMISSION-ID via UNIQUE-constraint
        // INSERT. Two concurrent retries of the same webhook (PayPal reintenta hasta 25 veces /
        // 3 días) — el primero gana la INSERT, el segundo recibe DataIntegrityViolationException
        // y short-circuita acá silencioso (return 200 OK al controller → no retry storm).
        // Atomic a nivel DB: NO hay TOCTOU race entre check-then-insert.
        if (transmissionId != null && !transmissionId.isBlank()) {
            try {
                PaypalWebhookEventLog dedupRow = PaypalWebhookEventLog.builder()
                        .transmissionId(transmissionId)
                        .eventType(eventType != null ? eventType : "UNKNOWN")
                        // paypalOrderId + appointmentId quedan null por ahora — se resolverían más
                        // abajo si avanzamos. Para dedup, lo único que importa es ganar la INSERT.
                        .build();
                paypalWebhookEventLogRepository.saveAndFlush(dedupRow);
                // saveAndFlush dispara la INSERT inmediatamente — sin flush manual el
                // DataIntegrityViolation se diferiría al commit del @Transactional outer y
                // perderíamos la oportunidad de short-circuitar.
            } catch (DataIntegrityViolationException dup) {
                // Duplicate transmission_id — segunda copia del mismo webhook llegó tras la primera.
                // Retornar silencioso = 200 OK al controller = PayPal no retransmite más.
                log.info("PayPal webhook dedup: transmissionId={} already processed — discarding duplicate retry",
                        transmissionId);
                return;
            }
        }

        // Signature verification (PP-T4 real, fail-closed).
        // We need a company-specific access token + webhookId to call PayPal verify endpoint.
        // The paypalOrderId is extracted first (before verify) ONLY to find the company.
        // Verification happens before any DB state mutation.
        String paypalOrderId = extractOrderIdFromWebhook(payload, eventType);

        if (paypalOrderId == null || paypalOrderId.isBlank()) {
            log.warn("PayPal webhook missing order ID — cannot resolve company for sig verify "
                    + "— discarding event eventType={} transmissionId={}", eventType, transmissionId);
            return;
        }

        Appointment appointmentForVerify = appointmentRepository.findByPaypalOrderId(paypalOrderId)
                .orElse(null);

        if (appointmentForVerify == null) {
            log.warn("PayPal webhook: no appointment found for paypalOrderId={} "
                    + "— cannot resolve company for sig verify — discarding eventType={} transmissionId={}",
                    paypalOrderId, eventType, transmissionId);
            // Return 200 so PayPal doesn't retry endlessly for an unknown order
            return;
        }

        Company companyForVerify = appointmentForVerify.getCompany();
        if (companyForVerify == null) {
            log.error("PayPal webhook: appointment {} has no company — cannot verify — discarding "
                    + "transmissionId={}", appointmentForVerify.getId(), transmissionId);
            return;
        }

        // LF-7 plumbing 2026-05-17: resolver QUÉ credenciales + webhookId usar para verificar firma.
        // Si la orden fue creada con credenciales del profesional (Appointment.paypalPayoutProfessionalId
        // != null), el webhook viene de la app PayPal del profesional → verificar con webhookId +
        // credenciales del profesional. Sino → owner. Sin esto, la verificación fallaría:
        // PayPal valida el webhook_id contra la app que tiene el bearer token, y el match es por app.
        WebhookVerifyContext ctx = resolveWebhookVerifyContext(appointmentForVerify, companyForVerify);
        if (ctx == null) {
            // CR-04 fix (2026-05-17): NO descartar silencioso. Persistir el webhook en
            // paypal_unverifiable_webhook con el rawBody completo para que (a) el owner
            // pueda ver "tenés un pago en limbo" en su panel, (b) un job futuro pueda
            // reprocesar cuando las credenciales del profesional se reconecten.
            // Antes de esta fix: cliente pagaba → dinero entraba a la cuenta del profesional →
            // VINDA dejaba el appointment en PENDING forever → cero recovery path.
            persistUnverifiableWebhook(appointmentForVerify, companyForVerify,
                    transmissionId, eventType, rawBody,
                    "credentials missing to verify webhook (professional disconnected post-createOrder?)");
            log.warn("PayPal webhook: missing credentials to verify — persisted in paypal_unverifiable_webhook "
                    + "for owner recovery — eventType={} transmissionId={} appointmentId={}",
                    eventType, transmissionId, appointmentForVerify.getId());
            return;
        }

        // Obtain access token usando las credenciales resueltas (owner O profesional).
        String accessToken = paypalApiClient.getAccessToken(
                ctx.baseUrl, ctx.clientId, ctx.clientSecret);

        // Signature verification: fail-closed — rejects forged webhooks (F6-CRITICAL PP-T4 fix).
        // Usamos ctx.webhookId que apunta al webhookId del profesional cuando split activo,
        // owner cuando no. Sin este desambiguación, webhooks de pagos split fallarían siempre.
        boolean signatureValid = webhookVerifier.verify(
                authAlgo, certUrl, transmissionId, transmissionSig, transmissionTime,
                ctx.webhookId, rawBody, ctx.baseUrl, accessToken);

        if (!signatureValid) {
            log.warn("PayPal webhook signature INVALID — discarding event "
                    + "eventType={} transmissionId={} companyId={} payoutProfessionalId={}",
                    eventType, transmissionId, companyForVerify.getId(), ctx.professionalId);
            return;
        }

        // Signature verified — reuse the appointment and company already resolved above.
        Appointment appointment = appointmentForVerify;
        Company company = companyForVerify;

        // Anti-IDOR (R-04): validate payee.merchant_id matches the registered merchantId.
        // Para split: matchea contra professional.paypalMerchantId. Sino: company.paypalMerchantId.
        // Defense-in-depth: una firma válida de un merchant DISTINTO al esperado no debe procesarse
        // (el order vive en una cuenta, y el merchant_id en payee dice EN QUÉ cuenta entró el cobro).
        String webhookMerchantId = extractMerchantId(payload);
        if (!validateAndCaptureMerchantId(webhookMerchantId, ctx, company)) {
            return; // Discard — return 200 to PayPal to avoid retry flood
        }

        // Map PayPal event type to OnlinePaymentStatus and update appointment.
        // CR-02 fix (2026-05-17): pasamos transmissionId + ctx para que processEventByType pueda
        // escribir el row de audit en paypal_payout_log cuando la transición sea PENDING→APPROVED.
        processEventByType(eventType, payload, appointment, transmissionId, ctx);

        // CR-01 fix: marcar el dedup row como processedAt para forensics (ops dashboards).
        // Best-effort: si falla, no abortamos — la idempotencia ya está garantizada por la
        // UNIQUE constraint, este timestamp es solo telemetría.
        if (transmissionId != null && !transmissionId.isBlank()) {
            try {
                paypalWebhookEventLogRepository.markProcessed(transmissionId, TimezoneUtils.nowDateTimeFallback());
            } catch (RuntimeException e) {
                log.warn("PayPal webhook: markProcessed failed for transmissionId={} (non-blocking)",
                        transmissionId, e);
            }
        }
    }

    /**
     * CR-04 fix (2026-05-17): persistir un webhook que NO podemos verificar para que el owner
     * pueda recuperar el pago manualmente (o un job futuro reprocesar automáticamente).
     *
     * <p>Best-effort: si la INSERT falla (DB hang, FK weirdness), logueamos WARN pero no tiramos
     * — el controller debe seguir devolviendo 200 a PayPal para que no haya retry storm. La pérdida
     * de un row es menos grave que un retry loop que satura.
     */
    private void persistUnverifiableWebhook(Appointment appointment, Company company,
                                             String transmissionId, String eventType,
                                             String rawBody, String reason) {
        try {
            PaypalUnverifiableWebhook row = PaypalUnverifiableWebhook.builder()
                    .companyId(company.getId())
                    .appointmentId(appointment.getId())
                    .professionalId(appointment.getPaypalPayoutProfessionalId())
                    .transmissionId(transmissionId)
                    .eventType(eventType)
                    .rawBody(rawBody)
                    .reason(reason)
                    .build();
            paypalUnverifiableWebhookRepository.save(row);
        } catch (RuntimeException e) {
            // Defensivo: si la INSERT falla, no escalar — el WARN log + el ya emitido del caller
            // basta para que ops detecte el evento. NO tirar excepción porque el controller
            // debe devolver 200 a PayPal.
            log.warn("PayPal webhook: failed to persist PaypalUnverifiableWebhook for appointmentId={} "
                    + "transmissionId={} — owner recovery hook lost — manual investigation required",
                    appointment.getId(), transmissionId, e);
        }
    }

    /**
     * LF-7 plumbing 2026-05-17: resuelve qué credenciales + webhookId usar para verificar la firma
     * de un webhook entrante. Si el Appointment fue cobrado por un profesional (split activo en
     * createOrder), el webhook viene de la app PayPal del profesional — necesitamos credenciales +
     * webhookId del profesional. Sino, owner.
     *
     * <p>Retorna {@code null} cuando el split debería aplicar (paypalPayoutProfessionalId != null)
     * pero el profesional no tiene credenciales/webhookId — fail-closed explícito (el webhook se
     * descarta porque no podemos verificarlo).
     */
    private WebhookVerifyContext resolveWebhookVerifyContext(Appointment appointment, Company company) {
        Long payoutProfessionalId = appointment.getPaypalPayoutProfessionalId();

        if (payoutProfessionalId == null) {
            // Owner cobró (caso seña, o saldo restante con fallback) — credenciales del owner.
            // Si owner no tiene credenciales válidas, no podemos verificar nada → null.
            if (company.getPaypalClientId() == null || company.getPaypalClientId().isBlank()
                    || company.getPaypalClientSecretEncrypted() == null || company.getPaypalClientSecretEncrypted().isBlank()) {
                log.warn("PayPal webhook: owner credentials missing for company {} — fail-closed", company.getId());
                return null;
            }
            return WebhookVerifyContext.fromOwner(
                    resolveBaseUrl(company),
                    company.getPaypalClientId(),
                    company.getPaypalClientSecretEncrypted(),
                    company.getPaypalWebhookId());
        }

        // Split activo: cargar el profesional cuyas credenciales se usaron en createOrder.
        // Si el owner desconectó el PayPal del profesional entre createOrder y el webhook, las
        // credenciales serán nulas y debemos fail-closed (en vez de caer al owner — el webhook
        // NO viene de la app del owner, viene de la del profesional, no hay forma de verificar).
        ProfessionalProfile professional = professionalProfileRepository.findById(payoutProfessionalId)
                .orElse(null);
        if (professional == null) {
            log.warn("PayPal webhook: paypalPayoutProfessionalId={} no encontrado en DB — fail-closed",
                    payoutProfessionalId);
            return null;
        }
        String profClientId = professional.getPaypalClientId();
        String profSecret = professional.getPaypalClientSecretEncrypted(); // JPA converter ya desencriptó
        if (profClientId == null || profClientId.isBlank() || profSecret == null || profSecret.isBlank()) {
            log.warn("PayPal webhook: professional {} sin credenciales PayPal (desconectado tras createOrder?) — fail-closed",
                    payoutProfessionalId);
            return null;
        }
        // baseUrl del profesional: respeta su propio modo (LIVE/SANDBOX), que puede diferir del owner.
        String profBaseUrl = "SANDBOX".equalsIgnoreCase(professional.getPaypalMode())
                ? paypalSandboxBaseUrl
                : paypalLiveBaseUrl;
        return WebhookVerifyContext.fromProfessional(
                profBaseUrl,
                profClientId,
                profSecret,
                professional.getPaypalWebhookId(), // null OK acá — PaypalWebhookVerifier hace fail-closed
                professional.getId(),
                professional.getPaypalMerchantId());
    }

    /**
     * Anti-IDOR check + trust-on-first-use capture del merchantId. Centralizado para no duplicar
     * la lógica entre owner y professional. Retorna {@code true} si el webhook puede procesarse;
     * {@code false} si hay mismatch (descartar).
     *
     * <p>Side effect: en caso trust-on-first-use, persiste el merchantId en la entity correcta
     * (Company O Professional según ctx).
     */
    private boolean validateAndCaptureMerchantId(String webhookMerchantId,
                                                  WebhookVerifyContext ctx,
                                                  Company company) {
        if (webhookMerchantId == null) {
            // PayPal a veces no incluye merchant_id (eventos no-CAPTURE). No es bloqueante.
            return true;
        }

        if (ctx.professionalId != null) {
            // Split: matchea contra professional.paypalMerchantId
            if (ctx.expectedMerchantId == null) {
                // Trust-on-first-use a nivel profesional
                ProfessionalProfile prof = professionalProfileRepository.findById(ctx.professionalId).orElse(null);
                if (prof != null) {
                    log.info("PayPal webhook first-time merchantId capture (professional) — "
                            + "professionalId={} merchantId={}", ctx.professionalId, webhookMerchantId);
                    prof.setPaypalMerchantId(webhookMerchantId);
                    professionalProfileRepository.save(prof);
                }
                return true;
            }
            if (!webhookMerchantId.equals(ctx.expectedMerchantId)) {
                log.warn("PayPal webhook merchantId mismatch (professional) — possible forged webhook. "
                        + "professionalId={} expectedMerchantId={} webhookMerchantId={}",
                        ctx.professionalId, ctx.expectedMerchantId, webhookMerchantId);
                return false;
            }
            return true;
        }

        // Owner path (sin split)
        if (company.getPaypalMerchantId() == null) {
            log.info("PayPal webhook first-time merchantId capture (owner) — companyId={} merchantId={}",
                    company.getId(), webhookMerchantId);
            company.setPaypalMerchantId(webhookMerchantId);
            companyRepository.save(company);
            return true;
        }
        if (!webhookMerchantId.equals(company.getPaypalMerchantId())) {
            log.warn("PayPal webhook merchantId mismatch (owner) — possible forged webhook. "
                    + "companyId={} expectedMerchantId={} webhookMerchantId={}",
                    company.getId(), company.getPaypalMerchantId(), webhookMerchantId);
            return false;
        }
        return true;
    }

    /**
     * Holder inmutable de credenciales + webhookId resueltos para verificar un webhook.
     * Mismo patrón que ResolvedPaypalCredentials pero con un campo extra ({@code webhookId} +
     * {@code expectedMerchantId} para anti-IDOR scoped). No reusamos el otro holder para no
     * mezclar contextos (createOrder vs webhook tienen requisitos distintos).
     */
    private static final class WebhookVerifyContext {
        final String baseUrl;
        final String clientId;
        final String clientSecret;
        final String webhookId;          // puede ser null → verifier hace fail-closed con log claro
        final Long professionalId;        // null = owner path
        final String expectedMerchantId;  // para anti-IDOR (null = trust-on-first-use)

        private WebhookVerifyContext(String baseUrl, String clientId, String clientSecret,
                                      String webhookId, Long professionalId, String expectedMerchantId) {
            this.baseUrl = baseUrl;
            this.clientId = clientId;
            this.clientSecret = clientSecret;
            this.webhookId = webhookId;
            this.professionalId = professionalId;
            this.expectedMerchantId = expectedMerchantId;
        }

        static WebhookVerifyContext fromOwner(String baseUrl, String clientId, String clientSecret,
                                               String webhookId) {
            // expectedMerchantId resuelto al momento del check (la Company puede haberse refrescado
            // dentro del transactional). NULL acá fuerza re-leerlo del entity en
            // validateAndCaptureMerchantId.
            return new WebhookVerifyContext(baseUrl, clientId, clientSecret, webhookId, null, null);
        }

        static WebhookVerifyContext fromProfessional(String baseUrl, String clientId, String clientSecret,
                                                      String webhookId, Long professionalId,
                                                      String expectedMerchantId) {
            return new WebhookVerifyContext(baseUrl, clientId, clientSecret, webhookId,
                    professionalId, expectedMerchantId);
        }
    }

    /**
     * LF-7 plumbing 2026-05-17: resuelve credenciales para CAPTURAR una orden ya creada.
     * Si Appointment.paypalPayoutProfessionalId != null → orden vive en cuenta del profesional →
     * usar SUS credenciales. Sino → owner. Mismo patrón que resolveCredentialsForOrder pero
     * SIN consultar al split service (la decisión ya fue tomada en createOrder y persistida).
     */
    private ResolvedPaypalCredentials resolveCredentialsForCapture(Appointment appointment, Company company) {
        Long payoutProfessionalId = appointment.getPaypalPayoutProfessionalId();

        if (payoutProfessionalId == null) {
            // Owner cobró (seña O fallback) → credenciales del owner.
            return ResolvedPaypalCredentials.fromOwner(
                    resolveBaseUrl(company),
                    company.getPaypalClientId(),
                    company.getPaypalClientSecretEncrypted(),
                    company.getPaypalMode(),
                    "owner-capture");
        }

        // Split activo: cargar profesional. Si fue desconectado entre createOrder y capture, fail
        // explícito con mensaje accionable (es un caso degenerado pero posible si owner desconectó
        // el PayPal del profesional en el medio del checkout).
        ProfessionalProfile professional = professionalProfileRepository.findById(payoutProfessionalId)
                .orElseThrow(() -> new IllegalStateException(
                        "Profesional " + payoutProfessionalId + " no encontrado al capturar orden PayPal. "
                                + "El profesional puede haber sido eliminado entre createOrder y capture."));
        String profClientId = professional.getPaypalClientId();
        String profSecret = professional.getPaypalClientSecretEncrypted();
        if (profClientId == null || profClientId.isBlank() || profSecret == null || profSecret.isBlank()) {
            // No caemos al owner: la orden vive en la cuenta del profesional y el owner no la puede capturar.
            // PayPal devolvería 404 ORDER_NOT_FOUND con credenciales del owner.
            throw new IllegalStateException(
                    "Profesional " + payoutProfessionalId + " perdió credenciales PayPal entre createOrder "
                            + "y capture. La orden " + appointment.getPaypalOrderId() + " no puede capturarse — "
                            + "reconectá PayPal del profesional en Ajustes para destrabar.");
        }
        String profBaseUrl = "SANDBOX".equalsIgnoreCase(professional.getPaypalMode())
                ? paypalSandboxBaseUrl
                : paypalLiveBaseUrl;
        String profMode = professional.getPaypalMode() != null ? professional.getPaypalMode() : "LIVE";
        return ResolvedPaypalCredentials.fromProfessional(
                profBaseUrl, profClientId, profSecret, profMode, payoutProfessionalId);
    }

    // ==================== Private helpers ====================

    /**
     * LF-7 (2026-05-16, Q1=A invertido + Q3=B): resuelve qué credenciales PayPal usar para la orden.
     *
     * <p>Reglas (modelo Laura):
     * <ul>
     *   <li>{@code isRemainingPayment=false} (seña): SIEMPRE owner. No invocamos al split service
     *       para mantener el contrato "la seña le pertenece al negocio". Aunque el split global
     *       esté activo, la seña no se divide.</li>
     *   <li>{@code isRemainingPayment=true} (saldo restante): consultamos a
     *       {@link PaypalProfessionalSplitService#resolveCredentialsForRemainingPayment}.
     *       Si retorna credenciales → cobro al profesional (split activo). Si retorna empty
     *       → fallback al owner (Camino A, Q2=A bypass, credenciales vacías, etc.).</li>
     * </ul>
     *
     * <p>El service de split ya implementa todas las guardas: split global apagado, profesional
     * null, profesional==owner (Q2=A bypass), paypalSplitActive=false, clientId/secret vacíos.
     * Acá NO duplicamos esas validaciones — confiamos en el contrato del service.
     *
     * @return holder inmutable con baseUrl + clientId + secret en claro + mode + (opcional) professionalId.
     */
    private ResolvedPaypalCredentials resolveCredentialsForOrder(Appointment appointment,
                                                                  Company company,
                                                                  boolean isRemainingPayment) {
        // Caso 1: SEÑA — modelo Laura impone owner siempre, sin importar el split.
        // Encapsula "la seña pertenece al dueño del negocio, el resto al profesional".
        if (!isRemainingPayment) {
            return ResolvedPaypalCredentials.fromOwner(
                    resolveBaseUrl(company),
                    company.getPaypalClientId(),
                    company.getPaypalClientSecretEncrypted(),
                    company.getPaypalMode(),
                    "owner-deposit");
        }

        // Caso 2: SALDO RESTANTE — intenta split al profesional asignado.
        // El split service retorna Optional.empty() en TODOS los caminos A:
        //   - Company.marketplaceSplitEnabled=false (reusa el toggle MP).
        //   - Appointment sin profesional asignado.
        //   - Profesional == owner (Q2=A bypass): owner cobra todo.
        //   - Profesional con paypalSplitActive=false.
        //   - Profesional con clientId/secret vacíos (log warning + fallback).
        Optional<PaypalCredentials> splitCreds =
                paypalProfessionalSplitService.resolveCredentialsForRemainingPayment(appointment, company);

        if (splitCreds.isPresent()) {
            // Caso feliz: dinero del cliente va DIRECTAMENTE a la cuenta PayPal del profesional.
            // VINDA no custodia el dinero — pass-through completo, como el modelo MP marketplace.
            PaypalCredentials c = splitCreds.get();
            // El baseUrl del PROFESIONAL puede diferir del owner si el profesional eligió SANDBOX
            // y el owner LIVE (o viceversa). Resolvemos por el modo del profesional, no del owner.
            String professionalBaseUrl = "SANDBOX".equalsIgnoreCase(c.getMode())
                    ? paypalSandboxBaseUrl
                    : paypalLiveBaseUrl;
            return ResolvedPaypalCredentials.fromProfessional(
                    professionalBaseUrl, c.getClientId(), c.getClientSecret(), c.getMode(), c.getProfessionalId());
        }

        // Caso 3 (fallback explícito): saldo restante pero split no aplicó → owner cobra el resto.
        // Es el equivalente PayPal del "Camino A" en MP — el owner es el destinatario por defecto
        // cuando el split no resuelve. NO es un error — es el comportamiento esperado.
        return ResolvedPaypalCredentials.fromOwner(
                resolveBaseUrl(company),
                company.getPaypalClientId(),
                company.getPaypalClientSecretEncrypted(),
                company.getPaypalMode(),
                "owner-remaining-fallback");
    }

    /**
     * Holder inmutable de credenciales resueltas para una orden PayPal específica.
     *
     * <p>Inmutable + fields finales para evitar mutación accidental durante el flujo de
     * createOrder. NO loguear {@code clientSecret} — debe ser tratado como secret en memoria.
     * Solo {@code payoutMode} + {@code professionalId} + {@code mode} son seguros para log.
     *
     * <p>{@code professionalId} es null cuando el cobro va al owner (deposit O remaining-fallback).
     * Se persiste tal cual en {@code Appointment.paypalPayoutProfessionalId} para audit trail.
     */
    private static final class ResolvedPaypalCredentials {
        final String baseUrl;
        final String clientId;
        final String clientSecret;
        final String mode;
        final Long professionalId; // null si owner cobra
        final String payoutMode;   // label para log: "owner-deposit" | "owner-remaining-fallback" | "professional-split"

        private ResolvedPaypalCredentials(String baseUrl, String clientId, String clientSecret,
                                          String mode, Long professionalId, String payoutMode) {
            this.baseUrl = baseUrl;
            this.clientId = clientId;
            this.clientSecret = clientSecret;
            this.mode = mode;
            this.professionalId = professionalId;
            this.payoutMode = payoutMode;
        }

        static ResolvedPaypalCredentials fromOwner(String baseUrl, String clientId, String clientSecret,
                                                    String mode, String payoutMode) {
            // owner: professionalId NULL en Appointment.paypalPayoutProfessionalId → audit "cobró owner".
            return new ResolvedPaypalCredentials(baseUrl, clientId, clientSecret, mode, null, payoutMode);
        }

        static ResolvedPaypalCredentials fromProfessional(String baseUrl, String clientId, String clientSecret,
                                                           String mode, Long professionalId) {
            return new ResolvedPaypalCredentials(baseUrl, clientId, clientSecret, mode, professionalId, "professional-split");
        }
    }

    private void validatePaypalEnabled(Company company) {
        if (!Boolean.TRUE.equals(company.getPaypalEnabled())) {
            throw new IllegalStateException(
                    "PayPal no está habilitado para esta empresa: " + company.getId());
        }
        if (company.getPaypalClientId() == null || company.getPaypalClientId().isBlank()) {
            throw new IllegalStateException(
                    "La empresa " + company.getId() + " no tiene PayPal Client ID configurado.");
        }
        if (company.getPaypalClientSecretEncrypted() == null
                || company.getPaypalClientSecretEncrypted().isBlank()) {
            throw new IllegalStateException(
                    "La empresa " + company.getId() + " no tiene PayPal Client Secret configurado. "
                    + "Completá la configuración PayPal en Ajustes.");
        }
    }

    /**
     * Resolves payment amount in USD for the appointment.
     *
     * Deposit-first logic:
     *   - If service.depositRequired and depositAmount is set → use depositAmount (seña)
     *   - If service.depositRequired and no depositAmount → use full price
     *   - Otherwise → use full service price
     *
     * Currency: USD hardcoded (PP-T0 confirmed ARS = 422 CURRENCY_NOT_SUPPORTED).
     * Scale: 2 decimal places, HALF_UP rounding (e.g. 10.005 → 10.01).
     */
    private String resolveAmountUsd(Appointment appointment) {
        if (appointment.getService() == null) {
            throw new IllegalStateException("Turno " + appointment.getId()
                    + " no tiene servicio asignado — no se puede calcular el monto PayPal.");
        }

        BigDecimal amount;

        // Deposit snapshot takes priority (computed at booking time, immutable)
        if (appointment.getDepositAmountAtBooking() != null
                && appointment.getDepositAmountAtBooking().compareTo(BigDecimal.ZERO) > 0) {
            amount = appointment.getDepositAmountAtBooking();
        } else {
            // PayPal Laura: se cobra en USD. Buscar precio USD del servicio.
            // Si el servicio no tiene precio USD configurado, lanzar excepción con mensaje claro.
            amount = appointment.getService().getPriceFor("USD")
                    .orElseThrow(() -> new IllegalStateException(
                        "Turno " + appointment.getId()
                        + ": el servicio '" + appointment.getService().getName()
                        + "' no tiene precio en USD configurado. Configurá un precio USD para cobrar con PayPal."));
        }

        // Minimum PayPal amount: $0.01 USD
        if (amount.compareTo(new BigDecimal("0.01")) < 0) {
            throw new IllegalStateException(
                    "El monto para PayPal debe ser mayor a USD 0.01. Monto calculado: " + amount);
        }

        return amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    // 2026-05-17: acquireToken(Company) removed. Token acquisition ahora delegado a
    // resolveCredentialsForOrder / resolveCredentialsForCapture / resolveWebhookVerifyContext —
    // los tres devuelven ResolvedPaypalCredentials / WebhookVerifyContext con el baseUrl correcto
    // y las credenciales (owner O profesional según LF-7 split). Sin la centralización en esos
    // helpers, el flujo split daría 401 PayPal al capturar porque acquireToken hardcodeaba
    // company. Mantener un helper genérico ahora sería tentación para usarlo "por costumbre".

    private String resolveBaseUrl(Company company) {
        // SANDBOX mode uses sandbox API URL; LIVE uses production
        return "SANDBOX".equalsIgnoreCase(company.getPaypalMode())
                ? paypalSandboxBaseUrl
                : paypalLiveBaseUrl;
    }

    private String extractApproveUrl(JsonNode orderResponse) {
        // PayPal HATEOAS links array: [{rel:"self",...},{rel:"approve",...},{rel:"update",...},{rel:"capture",...}]
        JsonNode links = orderResponse.path("links");
        if (links.isArray()) {
            for (JsonNode link : links) {
                if ("approve".equals(link.path("rel").asText(null))) {
                    return link.path("href").asText(null);
                }
            }
        }
        return null;
    }

    private JsonNode extractCaptureNode(JsonNode captureResponse) {
        // Capture response: purchase_units[0].payments.captures[0]
        JsonNode purchaseUnits = captureResponse.path("purchase_units");
        if (purchaseUnits.isArray() && purchaseUnits.size() > 0) {
            JsonNode captures = purchaseUnits.get(0).path("payments").path("captures");
            if (captures.isArray() && captures.size() > 0) {
                return captures.get(0);
            }
        }
        // Fallback: 422 ORDER_ALREADY_CAPTURED response may have different structure
        return null;
    }

    private String extractOrderIdFromWebhook(JsonNode payload, String eventType) {
        JsonNode resource = payload.path("resource");

        // Path 1: resource.supplementary_data.related_ids.order_id
        // (used by some PayPal event structures)
        JsonNode relatedIdsDirect = resource.path("supplementary_data").path("related_ids");
        if (!relatedIdsDirect.isMissingNode()) {
            String orderId = relatedIdsDirect.path("order_id").asText(null);
            if (orderId != null && !orderId.isBlank()) {
                return orderId;
            }
        }

        // Path 2: resource.purchase_units[0].supplementary_data.related_ids.order_id
        // PayPal PAYMENT.CAPTURE.COMPLETED webhook: supplementary_data is inside purchase_units
        JsonNode purchaseUnits = resource.path("purchase_units");
        if (purchaseUnits.isArray() && purchaseUnits.size() > 0) {
            JsonNode relatedIdsNested = purchaseUnits.get(0)
                    .path("supplementary_data")
                    .path("related_ids");
            if (!relatedIdsNested.isMissingNode()) {
                String orderId = relatedIdsNested.path("order_id").asText(null);
                if (orderId != null && !orderId.isBlank()) {
                    return orderId;
                }
            }
        }

        // Path 3: CHECKOUT.ORDER.APPROVED events — resource.id is the order ID directly
        if (eventType != null && eventType.startsWith("CHECKOUT.ORDER")) {
            return resource.path("id").asText(null);
        }

        // Path 4: last-resort fallback — resource.id (works for some legacy event shapes)
        return resource.path("id").asText(null);
    }

    private String extractMerchantId(JsonNode payload) {
        // PayPal webhook payload: resource.purchase_units[0].payee.merchant_id
        JsonNode purchaseUnits = payload.path("resource").path("purchase_units");
        if (purchaseUnits.isArray() && purchaseUnits.size() > 0) {
            return purchaseUnits.get(0).path("payee").path("merchant_id").asText(null);
        }
        return null;
    }

    private void processEventByType(String eventType, JsonNode payload, Appointment appointment,
                                     String transmissionId, WebhookVerifyContext ctx) {
        if (eventType == null) return;

        Long appointmentId = appointment.getId();

        switch (eventType) {
            case "PAYMENT.CAPTURE.COMPLETED" -> {
                // Idempotency: if already APPROVED (double webhook), no-op
                if (appointment.getPaypalPaymentStatus() == OnlinePaymentStatus.APPROVED) {
                    log.info("PayPal webhook PAYMENT.CAPTURE.COMPLETED — appointment already APPROVED (idempotent) "
                            + "— appointmentId={}", appointmentId);
                    return;
                }

                // Extract captureId from resource.id (if not already set by captureOrder)
                String captureId = payload.path("resource").path("id").asText(null);
                String payerEmail = payload.path("resource").path("payer").path("email_address").asText(null);

                if (captureId != null) {
                    appointment.setPaypalCaptureId(captureId);
                }
                if (payerEmail != null) {
                    appointment.setPaypalPayerEmail(payerEmail);
                }
                appointment.setPaypalPaymentStatus(OnlinePaymentStatus.APPROVED);
                appointmentRepository.save(appointment);

                // CR-02 fix (2026-05-17): escribir audit trail inmutable de este payout. Snapshot
                // de paypalPayoutProfessionalId (NULL = owner cobró) — si el owner reasigna el
                // professional del appointment post-cobro, este row preserva la verdad histórica.
                writePayoutLog(appointment, payload, transmissionId, ctx);

                log.info("PayPal webhook PAYMENT.CAPTURE.COMPLETED — appointmentId={} → APPROVED "
                        + "captureId={}", appointmentId, captureId);
            }

            case "PAYMENT.CAPTURE.REFUNDED" -> {
                appointment.setPaypalPaymentStatus(OnlinePaymentStatus.REFUNDED);
                appointmentRepository.save(appointment);
                log.info("PayPal webhook PAYMENT.CAPTURE.REFUNDED — appointmentId={} → REFUNDED",
                        appointmentId);
            }

            case "PAYMENT.CAPTURE.DENIED" -> {
                appointment.setPaypalPaymentStatus(OnlinePaymentStatus.REJECTED);
                appointmentRepository.save(appointment);
                log.info("PayPal webhook PAYMENT.CAPTURE.DENIED — appointmentId={} → REJECTED",
                        appointmentId);
            }

            case "CHECKOUT.ORDER.APPROVED" -> {
                // Informational: payer approved the order but capture hasn't happened yet.
                // No status change — captureOrder will set PENDING, webhook COMPLETED sets APPROVED.
                log.info("PayPal webhook CHECKOUT.ORDER.APPROVED — appointmentId={} (informational, no state change)",
                        appointmentId);
            }

            default -> log.debug("PayPal webhook event type '{}' not handled — appointmentId={} (ignoring)",
                    eventType, appointmentId);
        }
    }

    /**
     * CR-02 fix (2026-05-17): escribe el audit trail inmutable de un payout aprobado.
     *
     * <p>Snapshot fields del Appointment + ctx al momento del webhook. Si la INSERT falla,
     * loguear WARN pero NO escalar — el appointment ya pasó a APPROVED (el commit del save
     * anterior); romper el flujo por un fallo de audit deja un appointment APPROVED sin row
     * de payout (gap), pero un appointment APPROVED y un row de payout que rollbackea ambos
     * dejaría el cobro completamente invisible (peor). Best-effort.
     *
     * <p>{@code payoutMode} se deriva de paypalPayoutProfessionalId:
     * <ul>
     *   <li>NULL → "OWNER_DEPOSIT" si depositAmountAtBooking>0, sino "OWNER_REMAINING_FALLBACK".
     *       No tenemos un flag persistido para distinguir seña vs fallback exactamente, pero
     *       depositAmountAtBooking>0 es proxy razonable (seña explícita configurada).</li>
     *   <li>NOT NULL → "PROFESSIONAL_SPLIT" — la orden vivía en cuenta del profesional.</li>
     * </ul>
     */
    private void writePayoutLog(Appointment appointment, JsonNode payload,
                                 String transmissionId, WebhookVerifyContext ctx) {
        try {
            Long professionalId = appointment.getPaypalPayoutProfessionalId();
            String payoutMode;
            if (professionalId != null) {
                payoutMode = "PROFESSIONAL_SPLIT";
            } else if (appointment.getDepositAmountAtBooking() != null
                    && appointment.getDepositAmountAtBooking().compareTo(BigDecimal.ZERO) > 0) {
                payoutMode = "OWNER_DEPOSIT";
            } else {
                payoutMode = "OWNER_REMAINING_FALLBACK";
            }

            // Extraer monto + currency del payload. PayPal CAPTURE.COMPLETED tiene
            // resource.amount.value + resource.amount.currency_code en algunos shapes y
            // resource.purchase_units[0].payments.captures[0].amount en otros. Probamos ambos.
            JsonNode amountNode = payload.path("resource").path("amount");
            if (amountNode.isMissingNode() || amountNode.path("value").isMissingNode()) {
                // Fallback: shape "purchase_units[0].payments.captures[0].amount"
                JsonNode units = payload.path("resource").path("purchase_units");
                if (units.isArray() && units.size() > 0) {
                    JsonNode captures = units.get(0).path("payments").path("captures");
                    if (captures.isArray() && captures.size() > 0) {
                        amountNode = captures.get(0).path("amount");
                    }
                }
            }
            BigDecimal amount = null;
            String currency = null;
            if (!amountNode.isMissingNode() && !amountNode.path("value").isMissingNode()) {
                try {
                    amount = new BigDecimal(amountNode.path("value").asText("0"));
                    currency = amountNode.path("currency_code").asText("USD");
                } catch (NumberFormatException nfe) {
                    // Defensa: payload malformado — guardar row con amount=null para audit parcial.
                    log.warn("PayPal payout log: amount parse failed for appointmentId={} — "
                            + "row written with null amount", appointment.getId(), nfe);
                }
            }

            String captureId = appointment.getPaypalCaptureId();
            String mode = (ctx != null) ? extractModeFromBaseUrl(ctx.baseUrl) : null;

            PaypalPayoutLog row = PaypalPayoutLog.builder()
                    .companyId(appointment.getCompany().getId())
                    .appointmentId(appointment.getId())
                    .professionalId(professionalId)
                    .paypalOrderId(appointment.getPaypalOrderId())
                    .captureId(captureId)
                    .amount(amount)
                    .currency(currency)
                    .mode(mode)
                    .transmissionId(transmissionId)
                    .payoutMode(payoutMode)
                    .build();
            paypalPayoutLogRepository.save(row);

            log.info("PayPal payout log written — appointmentId={} payoutMode={} amount={} {}",
                    appointment.getId(), payoutMode, amount, currency);
        } catch (RuntimeException e) {
            // Best-effort: el appointment ya está APPROVED. Un fallo acá deja un gap en el
            // audit trail pero NO afecta el flujo de pago. Ops debe investigar el WARN.
            log.warn("PayPal payout log: failed to persist for appointmentId={} — audit gap, "
                    + "appointment is APPROVED but no PaypalPayoutLog row",
                    appointment.getId(), e);
        }
    }

    /**
     * CR-02 helper: deriva el mode (LIVE/SANDBOX) del baseUrl PayPal. Útil para audit row
     * cuando ctx no expone el mode directo. Default LIVE si no podemos clasificar.
     */
    private String extractModeFromBaseUrl(String baseUrl) {
        if (baseUrl == null) return "UNKNOWN";
        if (baseUrl.contains("sandbox")) return "SANDBOX";
        if (baseUrl.contains("api-m.paypal.com") || baseUrl.contains("api.paypal.com")) return "LIVE";
        return "UNKNOWN";
    }
}
