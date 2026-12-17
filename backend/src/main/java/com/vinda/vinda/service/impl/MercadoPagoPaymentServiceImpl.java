package com.vinda.vinda.service.impl;

import com.mercadopago.client.oauth.OauthClient;
import com.mercadopago.client.payment.PaymentClient;
import com.mercadopago.client.preference.PreferenceBackUrlsRequest;
import com.mercadopago.client.user.UserClient;
import com.mercadopago.resources.user.User;
import com.mercadopago.client.preference.PreferenceClient;
import com.mercadopago.client.preference.PreferenceItemRequest;
import com.mercadopago.client.preference.PreferenceRequest;
import com.mercadopago.core.MPRequestOptions;
import com.mercadopago.exceptions.MPApiException;
import com.mercadopago.exceptions.MPException;
import com.mercadopago.resources.oauth.CreateOauthCredential;
import com.mercadopago.resources.oauth.RefreshOauthCredential;
import com.mercadopago.resources.payment.Payment;
import com.mercadopago.resources.preference.Preference;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.payment.MpAccountInfoDTO;
import com.vinda.vinda.model.dto.payment.PaymentIntegrationStatusDTO;
import com.vinda.vinda.model.dto.payment.PaymentPreferenceResponseDTO;
import com.vinda.vinda.model.dto.payment.PendingMpPaymentsDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.PaymentIntegration;
import com.vinda.vinda.model.entity.Service;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.NotificationType;
import com.vinda.vinda.model.enums.OnlinePaymentStatus;
import com.vinda.vinda.model.enums.PaymentProvider;
import com.vinda.vinda.model.entity.ProcessedWebhookEvent;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.PaymentIntegrationRepository;
import com.vinda.vinda.repository.ProcessedWebhookEventRepository;
import com.vinda.vinda.service.MpMarketplaceSplitService;
import com.vinda.vinda.service.RealTimeNotificationService;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import jakarta.persistence.EntityManager;

import java.math.BigDecimal;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import com.vinda.vinda.utils.TimezoneUtils;
import com.vinda.vinda.util.PiiMaskUtil;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * MercadoPago payment service implementation.
 *
 * OAuth Marketplace model — VINDA acts as a marketplace:
 * - Each company connects their own MP account via OAuth
 * - Payments go directly to the company's MP account
 * - marketplace_fee = 0% (D5)
 * - Payment expiry: 30 minutes (D7)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MercadoPagoPaymentServiceImpl implements com.vinda.vinda.service.MercadoPagoPaymentService {

    private final PaymentIntegrationRepository paymentIntegrationRepository;
    private final AppointmentRepository appointmentRepository;
    private final RealTimeNotificationService notificationService;
    private final EntityManager entityManager;
    // LF-3 (2026-04-28): email notifications on payment events — injected lazily via @RequiredArgsConstructor
    private final com.vinda.vinda.service.EmailNotificationService emailNotificationService;
    // LF-6 (2026-04-28): MP Marketplace split — Camino B per professional; Camino A fallback when off
    private final MpMarketplaceSplitService mpMarketplaceSplitService;
    // BUG-2 fix (2026-05-30): event-id dedup guard — mirrors MpPreapprovalServiceImpl B04 adjustment #2.
    // Prevents race conditions where two concurrent webhook deliveries of the same event both pass
    // the status-level idempotency check and duplicate emails/saves.
    private final ProcessedWebhookEventRepository processedWebhookEventRepository;

    // Source label for ProcessedWebhookEvent rows from this payment webhook stream.
    // Distinct from "mp_preapproval" to prevent collision if MP ever reuses event IDs across streams.
    private static final String WEBHOOK_SOURCE_MP_PAYMENT = "mp_payment";

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    @Value("${mercadopago.client-id}")
    private String clientId;

    @Value("${mercadopago.client-secret}")
    private String clientSecret;

    @Value("${mercadopago.sandbox:true}")
    private boolean sandbox;

    /**
     * Token de aplicación marketplace VINDA (APP_USR-...).
     * Requerido para el intercambio OAuth code→token y el refresh de tokens de empresas.
     * Q1=D (CEO 2026-05-12): appAccessToken separado de clientSecret — son conceptualmente
     * distintos aunque hoy sean la misma cuenta. Default vacío para no romper arranque local.
     * Si está vacío en producción, handleOAuthCallback y refreshAccessToken fallan con
     * IllegalStateException explícita antes de llamar al SDK (evita el MPApiException opaco).
     */
    @Value("${mercadopago.app-access-token:}")
    private String appAccessToken;

    /**
     * Short-lived nonce store: companyId → nonce.
     * OAuth flows must complete within 10 minutes or the nonce expires.
     * Prevents CSRF/state-injection attacks by verifying the callback state
     * matches what we issued for that company.
     */
    private final Cache<Long, String> oauthNonceCache = Caffeine.newBuilder()
            .maximumSize(1_000)
            .expireAfterWrite(10, TimeUnit.MINUTES)
            .build();

    // ==================== OAuth ====================

    @Override
    public String buildAuthorizationUrl(Company company, String baseUrl) {
        // SEC-NONCE-128: nonce de 128 bits (16 bytes SecureRandom) para prevenir birthday collision.
        // Antes era substring(0,12) de UUID = 48 bits — insuficiente contra ataques de colisión.
        // 128 bits = 2^128 posibilidades, imposible colisionar en la práctica (NIST SP 800-90A).
        byte[] nonceBytes = new byte[16];
        new SecureRandom().nextBytes(nonceBytes);
        String nonce = Base64.getUrlEncoder().withoutPadding().encodeToString(nonceBytes);
        oauthNonceCache.put(company.getId(), nonce);

        String state = "company_" + company.getId() + "_" + nonce;
        String redirectUri = buildRedirectUri(baseUrl);

        // 2026-05-12 FIX: el SDK MP `OauthClient.getAuthorizationURL()` hace una llamada interna
        // a UserClient.get() para validar el merchant, lo cual requiere un access_token global
        // seteado en MercadoPagoConfig — y nunca pasamos uno válido (le mandábamos el clientSecret
        // como access_token via MPRequestOptions, pero appRequestOptions NUNCA se pasaba al
        // método getAuthorizationURL). Resultado: MPApiException "Api error" determinístico.
        //
        // La URL OAuth MP es string concatenation pura, no requiere API call ni SDK. Construyo
        // manual con URL encoding. Endpoint oficial: https://auth.mercadopago.com.ar/authorization
        // Docs: https://www.mercadopago.com.ar/developers/es/docs/security/oauth/integration
        String encodedRedirect = java.net.URLEncoder.encode(redirectUri, java.nio.charset.StandardCharsets.UTF_8);
        String encodedState = java.net.URLEncoder.encode(state, java.nio.charset.StandardCharsets.UTF_8);
        return "https://auth.mercadopago.com.ar/authorization"
                + "?client_id=" + clientId
                + "&response_type=code"
                + "&platform_id=mp"
                + "&redirect_uri=" + encodedRedirect
                + "&state=" + encodedState;
    }

    @Override
    public Long validateOAuthState(String state) {
        if (state == null) return null;
        // Expected format: "company_{id}_{nonce}" donde nonce es Base64URL (puede contener '_' y '-').
        // 2026-05-12 FIX: antes usábamos lastIndexOf('_') asumiendo que el nonce no tenía '_',
        // pero Base64URLEncoder.encode() del SecureRandom de 16 bytes puede generar nonces que
        // empiezan o contienen '_'. Resultado: state como "company_2__NONCE..." fallaba.
        // Fix: indexOf('_') del primer underscore separa el id del resto (nonce completo).
        String prefix = "company_";
        if (!state.startsWith(prefix)) return null;
        String remainder = state.substring(prefix.length()); // "{id}_{nonce}"
        int firstUnderscore = remainder.indexOf('_');
        if (firstUnderscore <= 0) return null; // no nonce part
        String idPart = remainder.substring(0, firstUnderscore);
        String receivedNonce = remainder.substring(firstUnderscore + 1);
        Long companyId;
        try {
            companyId = Long.parseLong(idPart);
        } catch (NumberFormatException e) {
            return null;
        }
        String expectedNonce = oauthNonceCache.getIfPresent(companyId);
        if (expectedNonce == null || !expectedNonce.equals(receivedNonce)) {
            log.warn("MP OAuth: invalid or expired nonce for company {}. received={}", companyId, receivedNonce);
            return null;
        }
        // Consume the nonce so it can't be replayed
        oauthNonceCache.invalidate(companyId);
        return companyId;
    }

    @Override
    @Transactional
    public void handleOAuthCallback(String code, Long companyId, String baseUrl) {
        log.info("Processing MP OAuth callback for company {}", companyId);

        // Q1=D (CEO 2026-05-12): validación explícita antes de llamar al SDK MP.
        // El SDK lanza MPApiException opaca si el accessToken está vacío o es inválido.
        // Este guard convierte ese error opaco en un mensaje accionable para el operador.
        // Root cause del bug en prod 2026-05-12: se pasaba clientSecret donde el SDK
        // necesita el appAccessToken de la aplicación marketplace VINDA (APP_USR-...).
        if (appAccessToken == null || appAccessToken.isBlank()) {
            log.error("MP_ACCESS_TOKEN no configurado — flujo OAuth roto. "
                    + "Configurar la variable de entorno MP_ACCESS_TOKEN en el servidor.");
            throw new IllegalStateException(
                    "Token de aplicación MP no configurado. Contactá al administrador.");
        }

        try {
            // N-49: Use per-call MPRequestOptions instead of global config mutation.
            // Q1=D (CEO 2026-05-12): usar appAccessToken (APP_USR-... de la app marketplace VINDA),
            // NO clientSecret. El SDK OauthClient requiere el access_token de la aplicación,
            // no el client secret. Usar clientSecret aquí era la causa raíz del MPApiException
            // "Api error" en el intercambio code→token.
            MPRequestOptions appRequestOptions = MPRequestOptions.builder()
                    .accessToken(appAccessToken)
                    .build();
            OauthClient oauthClient = new OauthClient();
            // createCredential(authorizationCode, redirectUri, requestOptions)
            CreateOauthCredential credential = oauthClient.createCredential(code, buildRedirectUri(baseUrl), appRequestOptions);

            // Upsert: reuse existing record if company reconnects
            Company companyRef = buildCompanyRef(companyId);
            PaymentIntegration integration = paymentIntegrationRepository
                    .findByCompanyAndProvider(companyRef, PaymentProvider.MERCADOPAGO)
                    .orElseGet(() -> PaymentIntegration.builder()
                            .company(companyRef)
                            .provider(PaymentProvider.MERCADOPAGO)
                            .build());

            integration.setAccessToken(credential.getAccessToken());
            integration.setRefreshToken(credential.getRefreshToken());
            integration.setPublicKey(credential.getPublicKey());
            integration.setIsActive(true);

            // MP tokens expire in expiresIn seconds
            if (credential.getExpiresIn() != null && credential.getExpiresIn() > 0) {
                integration.setExpiresAt(TimezoneUtils.nowDateTimeFallback().plusSeconds(credential.getExpiresIn()));
            }

            paymentIntegrationRepository.save(integration);
            log.info("MP integration saved for company {}", companyId);

        } catch (MPApiException e) {
            // Q1=D (CEO 2026-05-12): loguear statusCode + body para diagnóstico sin exponer secrets.
            // El body de error MP contiene error_code + message (ej. "invalid_grant", "unauthorized_client") —
            // no contiene access_tokens ni secrets. Ver logs del VPS 2026-05-12 05:27/05:31 UTC.
            log.error("MP OAuth callback error — statusCode={} body={} companyId={}",
                    e.getApiResponse() != null ? e.getApiResponse().getStatusCode() : "N/A",
                    e.getApiResponse() != null ? e.getApiResponse().getContent() : e.getMessage(),
                    companyId, e);
            throw new IllegalStateException("Error al conectar con MercadoPago: " + e.getMessage(), e);
        } catch (MPException e) {
            log.error("MP OAuth error for company {}: {}", companyId, e.getMessage(), e);
            throw new IllegalStateException("Error al conectar con MercadoPago: " + e.getMessage(), e);
        }
    }

    @Override
    @Transactional
    public void disconnect(Company company) {
        paymentIntegrationRepository
                .findByCompanyAndProviderAndIsActiveTrue(company, PaymentProvider.MERCADOPAGO)
                .ifPresent(integration -> {
                    integration.setIsActive(false);
                    paymentIntegrationRepository.save(integration);
                    log.info("MP integration disconnected for company {}", company.getId());
                });
    }

    @Override
    @Transactional(readOnly = true)
    public PendingMpPaymentsDTO getPendingPaymentsForCompany(Company company) {
        // Una sola query COUNT + SUM: sin N+1 ni carga de entidades completas.
        // Si la empresa no tiene MP activo, los filtros de provider + status simplemente
        // devuelven count=0 — no lanzamos excepción para no bloquear el flujo del modal.
        // 2026-05-12 fix prod: Spring Data JPA con Hibernate 6 retorna List<Object[]> en queries
        // multi-columna sin GROUP BY (no hace unwrap automático a Object[]). Sin esto: ClassCastException
        // "[Ljava.lang.Object; cannot be cast to Number" en MercadoPagoPaymentServiceImpl.java:268.
        // Agregados COUNT+SUM sin GROUP BY siempre retornan exactamente 1 fila (COUNT=0, SUM=null cuando vacía).
        List<Object[]> rows = appointmentRepository.countAndSumPendingMpPaymentsByCompany(company);
        Object[] result = rows.isEmpty() ? new Object[]{0L, null} : rows.get(0);

        // result[0] = COUNT (nunca null — COUNT de cero filas = 0)
        // result[1] = SUM  (null si no hay filas con COALESCE aún: devolvemos BigDecimal.ZERO)
        long count = result[0] != null ? ((Number) result[0]).longValue() : 0L;
        BigDecimal totalAmount = result[1] != null ? (BigDecimal) result[1] : BigDecimal.ZERO;

        return PendingMpPaymentsDTO.builder()
                .count((int) count)
                .totalAmount(totalAmount)
                // MP Argentina solo opera en ARS — moneda fija en V1.0.
                // Si en el futuro se expande a otras monedas, este campo lo expresa sin cambiar el contrato.
                .currency("ARS")
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public PaymentIntegrationStatusDTO getStatus(Company company) {
        return paymentIntegrationRepository
                .findByCompanyAndProviderAndIsActiveTrue(company, PaymentProvider.MERCADOPAGO)
                .map(i -> PaymentIntegrationStatusDTO.builder()
                        .connected(true)
                        .mpUserId(i.getProviderUserId())
                        .publicKey(i.getPublicKey())
                        .build())
                .orElseGet(() -> PaymentIntegrationStatusDTO.builder().connected(false).build());
    }

    // ==================== Checkout Pro ====================

    @Override
    @Transactional
    @CircuitBreaker(name = "mercadopago", fallbackMethod = "createPreferenceFallback")
    public PaymentPreferenceResponseDTO createPreference(Long appointmentId, Company company, String baseUrl) {
        // Load appointment — validates it belongs to this company
        Appointment appointment = appointmentRepository.findByIdAndCompany(appointmentId, company)
                .orElseThrow(() -> new EntityNotFoundException("Turno", appointmentId));

        // N-28: Guard — if already paid (APPROVED), return existing preference or reject
        if (appointment.getOnlinePaymentStatus() == OnlinePaymentStatus.APPROVED) {
            log.warn("createPreference called on already-APPROVED appointment {} — rejecting", appointmentId);
            throw new IllegalStateException(
                    "Este turno ya fue pagado. No se puede generar una nueva preferencia de pago.");
        }

        // Load MP integration for this company
        PaymentIntegration integration = paymentIntegrationRepository
                .findByCompanyAndProviderAndIsActiveTrue(company, PaymentProvider.MERCADOPAGO)
                .orElseThrow(() -> new IllegalStateException(
                        "La empresa no tiene MercadoPago conectado. Conéctalo en Configuración > Integraciones."));

        // N-05: Check token expiry and auto-refresh using stored refresh_token.
        if (integration.isTokenExpired()) {
            log.info("MP access token expired for company {} (expiresAt={}). Attempting auto-refresh.",
                    company.getId(), integration.getExpiresAt());
            refreshAccessToken(integration);
        }

        Service service = appointment.getService();
        if (service == null) {
            throw new IllegalStateException("El turno no tiene servicio asignado, no se puede cobrar seña.");
        }

        // D4: Determine amount (deposit or full price).
        // Billing integrity: if priceAtBooking is set, use it as the base price instead of
        // the current service price. This prevents charging the client a new price if the
        // owner changed the service price after the booking was confirmed.
        BigDecimal amount = resolvePaymentAmount(appointment, service);
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalStateException("El servicio no tiene precio configurado para cobrar seña.");
        }

        try {
            // LF-7 (2026-05-16, Q1=A invertido — modelo Laura): la SEÑA siempre va a la cuenta MP
            // del OWNER, sin importar si el split está activo. Antes de LF-7 (modelo LF-6), si el
            // profesional asignado tenía OAuth + split activo, la seña iba al PROFESIONAL — eso era
            // exactamente lo opuesto al modelo que pide Laura.
            //
            // El saldo restante SÍ usa split (ver RemainingPaymentLinkServiceImpl), pero la seña no.
            // Esto encapsula el modelo Laura: "seña al dueño, resto al profesional asignado".
            String resolvedAccessToken = integration.getAccessToken();
            MPRequestOptions requestOptions = MPRequestOptions.builder()
                    .accessToken(resolvedAccessToken)
                    .build();

            String itemTitle = company.getName() + " - " + service.getName();
            // MP solo acepta ARS (Peso Argentino) — obtener precio ARS de la lista de precios.
            // Si el servicio no tiene precio ARS configurado, el pago no puede procesarse:
            // MP Argentina requiere currencyId="ARS" y la empresa no puede cobrar en otra moneda
            // a través de la integración de MercadoPago Argentina (restricción de la API MP).
            String currency = service.getPriceFor("ARS")
                    .map(p -> "ARS")
                    .orElseThrow(() -> new IllegalStateException(
                        "El servicio '" + service.getName() + "' no tiene precio en ARS configurado. "
                        + "Configurá un precio en ARS para poder cobrar la seña por MercadoPago."));

            PreferenceItemRequest item = PreferenceItemRequest.builder()
                    .title(itemTitle)
                    .quantity(1)
                    .unitPrice(amount)
                    .currencyId(currency)
                    .build();

            // D7: 30-minute expiry
            OffsetDateTime expiration = OffsetDateTime.now().plusMinutes(30);

            PreferenceBackUrlsRequest backUrls = PreferenceBackUrlsRequest.builder()
                    .success(baseUrl + "/booking/payment/success?appointmentId=" + appointmentId)
                    .failure(baseUrl + "/booking/payment/failure?appointmentId=" + appointmentId)
                    .pending(baseUrl + "/booking/payment/pending?appointmentId=" + appointmentId)
                    .build();

            // D5: marketplace_fee = 0%
            // Q2=A (CEO 2026-05-12 voto 6): account_money (saldo MP) habilitado para clientes.
            // Antes se excluía para evitar complicaciones de clearing, pero el CEO resolvió
            // habilitarlo para mejorar conversión (clientes con saldo MP pueden pagar directo).
            // La exclusión era la única entrada en paymentMethods — al eliminarla, pasamos null
            // al builder en vez de un objeto vacío (MP API rechaza objeto sin atributos útiles).
            PreferenceRequest preferenceRequest = PreferenceRequest.builder()
                    .items(List.of(item))
                    .backUrls(backUrls)
                    .notificationUrl(baseUrl + "/api/payments/webhook")
                    .externalReference(String.valueOf(appointmentId))
                    .expirationDateTo(expiration)
                    .expires(true)
                    .marketplaceFee(BigDecimal.ZERO)
                    .build();

            PreferenceClient preferenceClient = new PreferenceClient();
            Preference preference = preferenceClient.create(preferenceRequest, requestOptions);

            // Persist preference ID on appointment for webhook correlation
            appointment.setMpPreferenceId(preference.getId());
            appointment.setOnlinePaymentProvider(PaymentProvider.MERCADOPAGO);
            appointment.setOnlinePaymentStatus(OnlinePaymentStatus.PENDING);
            appointment.setOnlinePaymentAmount(amount);
            appointmentRepository.save(appointment);

            log.info("MP preference created: {} for appointment {} (company {})",
                    preference.getId(), appointmentId, company.getId());

            // MP M-04: Resolve the correct checkout URL based on the sandbox flag.
            // Frontend must use checkoutUrl exclusively — do not implement sandbox logic on the client.
            String resolvedCheckoutUrl = sandbox
                    ? preference.getSandboxInitPoint()
                    : preference.getInitPoint();

            return PaymentPreferenceResponseDTO.builder()
                    .preferenceId(preference.getId())
                    .initPoint(preference.getInitPoint())
                    .sandboxInitPoint(preference.getSandboxInitPoint())
                    .checkoutUrl(resolvedCheckoutUrl)
                    .amount(amount)
                    .currency(currency)
                    .appointmentId(appointmentId)
                    .build();

        } catch (MPApiException | MPException e) {
            // BUG-5 fix: MP upstream rejected the request → 502 BAD_GATEWAY, not 422.
            // 422 (IllegalStateException via GlobalExceptionHandler) signals a client-side
            // invariant violation. MP API failures are upstream errors — the client sent
            // valid data; the upstream provider is unavailable or rejected the token.
            // Same pattern already used in getMpAccountInfo (lines ~828-833).
            log.error("MP preference creation error for appointment {}: statusCode={} body={}",
                    appointmentId,
                    (e instanceof MPApiException mpEx && mpEx.getApiResponse() != null)
                            ? mpEx.getApiResponse().getStatusCode() : "N/A",
                    (e instanceof MPApiException mpEx && mpEx.getApiResponse() != null)
                            ? mpEx.getApiResponse().getContent() : e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "No pudimos procesar el pago en Mercado Pago. Intentá de nuevo en unos minutos.");
        }
    }

    // ==================== Webhook ====================

    @Override
    @Transactional
    public void processWebhook(String topic, String resourceId) {
        if (!"payment".equals(topic)) {
            log.debug("Ignoring MP webhook topic: {}", topic);
            return;
        }

        log.info("Processing MP webhook: topic={}, resourceId={}", topic, resourceId);

        // 2026-05-12 fix M-1 (R-phase): SDK MP requiere access_token de aplicación VINDA, no clientSecret —
        // mismo bug que Q1=D fix en handleOAuthCallback. Sin esto, webhooks de pago entrantes fallarían
        // silenciosamente y los cobros llegarían a MP pero no se registrarían en VINDA.
        if (appAccessToken == null || appAccessToken.isBlank()) {
            log.error("MP_ACCESS_TOKEN no configurado — webhook MP omitido. Cobros NO se registrarán hasta corregir configuración.");
            return;  // 2026-05-12 R-phase fix: NO throw en webhook handler — MP reintenta indefinidamente si recibe non-2xx. Log + skip + 200 OK al caller. La acción correctiva la toma el operador al ver el log.
        }

        // BUG-2 fix (2026-05-30): event-id dedup — mirrors MpPreapprovalServiceImpl B04 adjustment #2.
        // resourceId is MP's payment id, which is stable across retries for the same payment event.
        // Checked BEFORE calling the MP SDK to short-circuit as early as possible and avoid
        // unnecessary network round-trips on retries.
        // Race condition handled at DB level: UNIQUE constraint on (event_id, source) means that
        // even if two threads both see existsByEventIdAndSource=false simultaneously, only one
        // INSERT will succeed; the other catches the ConstraintViolationException in recordPaymentProcessed().
        if (resourceId != null && !resourceId.isBlank()
                && processedWebhookEventRepository.existsByEventIdAndSource(resourceId, WEBHOOK_SOURCE_MP_PAYMENT)) {
            log.info("MP payment webhook resourceId={} already processed — skipping (dedup).", resourceId);
            return;
        }

        try {
            // Step 1: Initial fetch with app-level credentials to get the externalReference.
            // This is needed to identify which appointment/company owns this payment.
            MPRequestOptions appRequestOptions = MPRequestOptions.builder()
                    .accessToken(appAccessToken)
                    .build();
            PaymentClient paymentClient = new PaymentClient();
            Payment payment = paymentClient.get(Long.parseLong(resourceId), appRequestOptions);

            String externalRef = payment.getExternalReference();
            if (externalRef == null) {
                log.warn("MP webhook: payment {} has no external_reference, skipping", resourceId);
                return;
            }

            // LF-2 disambiguation: externalReference starting with "REMAINING_" belongs to
            // the remaining balance payment, not the initial deposit (D4 2026-04-28).
            // Route to the dedicated handler and return early — deposit logic does not apply.
            if (externalRef.startsWith(RemainingPaymentLinkServiceImpl.REMAINING_REF_PREFIX)) {
                processRemainingPaymentWebhook(payment, externalRef, resourceId);
                return;
            }

            Long appointmentId = Long.parseLong(externalRef);
            // Use JpaRepository findById (no tenant filter — webhook is server-to-server)
            Appointment appointment = appointmentRepository.findById(appointmentId).orElse(null);

            if (appointment == null) {
                log.warn("MP webhook: appointment {} not found for payment {}", appointmentId, resourceId);
                return;
            }

            // Step 2: Fetch the company's PaymentIntegration to get their access token.
            PaymentIntegration integration = null;
            if (appointment.getCompany() != null) {
                integration = paymentIntegrationRepository
                        .findByCompanyAndProviderAndIsActiveTrue(appointment.getCompany(), PaymentProvider.MERCADOPAGO)
                        .orElse(null);
            }

            // Step 3: Re-fetch payment with the company's access token for authoritative data.
            // The company's token has full access to their own payment details.
            if (integration != null && integration.getAccessToken() != null) {
                try {
                    MPRequestOptions companyRequestOptions = MPRequestOptions.builder()
                            .accessToken(integration.getAccessToken())
                            .build();
                    payment = paymentClient.get(Long.parseLong(resourceId), companyRequestOptions);
                    log.debug("MP webhook: re-fetched payment {} with company {} access token",
                            resourceId, appointment.getCompany().getId());
                } catch (MPApiException | MPException tokenEx) {
                    log.warn("MP webhook: failed to fetch payment {} with company {} token ({}). " +
                            "Falling back to app-level credentials.",
                            resourceId, appointment.getCompany().getId(), tokenEx.getMessage());
                    // payment variable still holds the app-level fetch result — proceed with it
                }
            } else {
                log.warn("MP webhook: no active integration or access token for company {} (appointment {}). " +
                        "Using app-level credentials as fallback.",
                        appointment.getCompany() != null ? appointment.getCompany().getId() : "null", appointmentId);
            }

            // N-27: Cross-tenant guard — verify collector_id matches the company's stored MP account.
            // Prevents a webhook from one company's MP account affecting another company's appointments.
            Long paymentCollectorId = payment.getCollectorId();
            if (paymentCollectorId != null && appointment.getCompany() != null && integration != null) {
                if (integration.getProviderUserId() != null) {
                    if (!integration.getProviderUserId().equals(String.valueOf(paymentCollectorId))) {
                        log.warn("MP webhook N-27: collector_id mismatch for appointment {}. " +
                                "Expected={}, Got={}. Rejecting webhook.",
                                appointmentId, integration.getProviderUserId(), paymentCollectorId);
                        return;
                    }
                }
            }

            String mpStatus = payment.getStatus();
            log.info("MP payment {} status={} for appointment {}", resourceId, mpStatus, appointmentId);

            // MP C-01: Idempotency — map MP status to our enum and skip if already in that state
            OnlinePaymentStatus targetStatus = mapMpStatus(mpStatus);
            if (targetStatus == null) {
                log.debug("MP payment {} status '{}' — no action taken", resourceId, mpStatus);
                return;
            }

            OnlinePaymentStatus currentStatus = appointment.getOnlinePaymentStatus();
            if (currentStatus == targetStatus) {
                log.info("MP C-01 idempotency: appointment {} already in status {} for payment {} — skipping",
                        appointmentId, currentStatus, resourceId);
                return;
            }

            appointment.setOnlinePaymentStatus(targetStatus);
            appointment.setMpPaymentId(resourceId);

            switch (targetStatus) {
                case APPROVED -> {
                    appointment.setOnlinePaymentApprovedAt(TimezoneUtils.nowDateTimeFallback());
                    log.info("Appointment {} marked as PAID (MP payment {})", appointmentId, resourceId);

                    // LF-2 (2026-04-28): calculate remainingAmount and remainingPaymentDeadline
                    // when the deposit is confirmed. Both use price snapshots (not service.price)
                    // to be immune to owner price changes after booking.
                    calculateAndSetRemainingPaymentFields(appointment);
                }
                case REJECTED  -> log.info("Appointment {} payment REJECTED (MP payment {})", appointmentId, resourceId);
                case EXPIRED   -> log.info("Appointment {} payment CANCELLED/EXPIRED (MP payment {})", appointmentId, resourceId);
                case REFUNDED  -> log.warn("MP C-02 REFUNDED: appointment {} payment {} refunded — owner notified via log", appointmentId, resourceId);
                case CHARGED_BACK -> log.warn("MP C-02 CHARGED_BACK: appointment {} payment {} charged back — URGENT, owner notified via log", appointmentId, resourceId);
                case IN_MEDIATION -> log.warn("MP C-02 IN_MEDIATION: appointment {} payment {} in mediation — owner notified via log", appointmentId, resourceId);
                default -> log.debug("MP payment {} targetStatus {}", resourceId, targetStatus);
            }

            appointmentRepository.save(appointment);

            // T-07: Send in-app + push notifications after saving
            sendPaymentNotifications(appointment, targetStatus);

            // BUG-2 fix (2026-05-30): persist dedup row AFTER successful save.
            // Done after save() so a failure during processing leaves no dedup row and MP will retry.
            // Same ordering convention as MpPreapprovalServiceImpl.recordProcessed().
            recordPaymentProcessed(resourceId);

        } catch (MPApiException e) {
            // Logging enriquecido post M-1 fix: status + body del SDK para diagnóstico rápido.
            // Do NOT rethrow — MP retries on non-2xx; return 200 to avoid infinite retry loop
            int mpStatus = (e.getApiResponse() != null) ? e.getApiResponse().getStatusCode() : -1;
            String mpBody = (e.getApiResponse() != null) ? e.getApiResponse().getContent() : "null";
            log.error("MP webhook MPApiException for payment {}: status={}, body={}, message={}",
                    resourceId, mpStatus, mpBody, e.getMessage(), e);
        } catch (MPException e) {
            log.error("MP webhook processing error for payment {}: {}", resourceId, e.getMessage(), e);
            // Do NOT rethrow — MP retries on non-2xx; return 200 to avoid infinite retry loop
        } catch (NumberFormatException e) {
            log.error("MP webhook: invalid resourceId or externalReference format: {}", resourceId);
        }
    }

    // ==================== Private helpers ====================

    /**
     * T-07 + LF-3: Sends in-app + push notifications AND emails after a payment status change.
     *
     * APPROVED  → in-app PAYMENT_CONFIRMED (client + owner) + email sendDepositPaymentSuccess (client)
     * REJECTED  → in-app PAYMENT_FAILED (client) + email client (failed) + email owner alert (failed)
     * Other statuses → log only (already handled above)
     *
     * LF-3 (2026-04-28): emails are sent fire-and-forget via @Async — they NEVER block this method.
     * V1.0 note: all webhook payments are treated as the deposit (seña) charge because the remaining
     * payment flow (LF-2) is not yet built. When LF-2 ships, add remainingMpPaymentId disambiguation
     * here to route APPROVED to sendRemainingPaymentSuccess instead of sendDepositPaymentSuccess.
     */
    private void sendPaymentNotifications(Appointment appointment, OnlinePaymentStatus status) {
        try {
            Map<String, Object> data = buildPaymentNotificationData(appointment);

            if (status == OnlinePaymentStatus.APPROVED) {
                // In-app: notify client
                UserAccount clientUser = resolveClientUser(appointment);
                if (clientUser != null) {
                    notificationService.createAndSendNotification(clientUser, NotificationType.PAYMENT_CONFIRMED, data);
                    log.info("PAYMENT_CONFIRMED notification sent to client {} for appointment {}",
                            PiiMaskUtil.maskEmail(clientUser.getEmail()), appointment.getId());
                }
                // In-app: notify owner (skip if owner == client, unlikely but defensive)
                if (appointment.getCompany() != null && appointment.getCompany().getOwner() != null) {
                    UserAccount ownerUser = appointment.getCompany().getOwner();
                    Map<String, Object> ownerData = new HashMap<>(data);
                    ownerData.put("clientName", appointment.getClientName() != null ? appointment.getClientName() : "Cliente");
                    notificationService.createAndSendNotification(ownerUser, NotificationType.PAYMENT_CONFIRMED, ownerData);
                    log.info("PAYMENT_CONFIRMED notification sent to owner {} for appointment {}",
                            PiiMaskUtil.maskEmail(ownerUser.getEmail()), appointment.getId());
                }

                // LF-3 email: deposit confirmed → client receives "Seña recibida" email
                // onlinePaymentAmount is the deposit charged; remaining = priceAtBooking - deposit (null if unknown)
                BigDecimal depositAmount = appointment.getOnlinePaymentAmount();
                BigDecimal remaining = null;
                if (appointment.getPriceAtBooking() != null && depositAmount != null) {
                    BigDecimal diff = appointment.getPriceAtBooking().subtract(depositAmount);
                    if (diff.compareTo(BigDecimal.ZERO) > 0) {
                        remaining = diff;
                    }
                }
                emailNotificationService.sendDepositPaymentSuccess(appointment, depositAmount, remaining);

            } else if (status == OnlinePaymentStatus.REJECTED) {
                // In-app: notify client
                UserAccount clientUser = resolveClientUser(appointment);
                if (clientUser != null) {
                    notificationService.createAndSendNotification(clientUser, NotificationType.PAYMENT_FAILED, data);
                    log.info("PAYMENT_FAILED notification sent to client {} for appointment {}",
                            PiiMaskUtil.maskEmail(clientUser.getEmail()), appointment.getId());
                }

                // LF-3 emails: failed payment → notify client + alert owner
                BigDecimal pendingAmount = appointment.getOnlinePaymentAmount();
                emailNotificationService.sendRemainingPaymentFailedToClient(appointment, pendingAmount);
                emailNotificationService.sendRemainingPaymentFailedToOwner(appointment, pendingAmount);
            }
        } catch (Exception e) {
            log.error("Error sending payment notifications for appointment {}: {}", appointment.getId(), e.getMessage());
            // Non-propagating — webhook must return 200
        }
    }

    /**
     * Resolves the UserAccount for the client in the appointment.
     * Uses bookedByUser first (family bookings), then client profile.
     */
    private UserAccount resolveClientUser(Appointment appointment) {
        if (appointment.getBookedByUser() != null) {
            return appointment.getBookedByUser();
        }
        if (appointment.getClient() != null && appointment.getClient().getUserAccount() != null) {
            return appointment.getClient().getUserAccount();
        }
        return null;
    }

    /**
     * Builds the common notification data map for payment notifications.
     */
    private Map<String, Object> buildPaymentNotificationData(Appointment appointment) {
        Map<String, Object> data = new HashMap<>();
        data.put("appointmentId", appointment.getId());
        if (appointment.getService() != null) {
            data.put("serviceName", appointment.getService().getName());
        }
        if (appointment.getDate() != null) {
            data.put("appointmentDate", appointment.getDate().format(DATE_FMT));
        }
        if (appointment.getStartTime() != null) {
            data.put("startTime", appointment.getStartTime().format(TIME_FMT));
        }
        return data;
    }

    /**
     * Auto-refreshes the MP OAuth access token using the stored refresh_token.
     * Updates the integration entity in-place and persists to DB.
     * Falls back to asking the owner to reconnect if refresh_token is missing or refresh fails.
     */
    private void refreshAccessToken(PaymentIntegration integration) {
        if (integration.getRefreshToken() == null || integration.getRefreshToken().isBlank()) {
            log.warn("MP refresh_token missing for company {}. Owner must reconnect via OAuth.",
                    integration.getCompany().getId());
            throw new IllegalStateException(
                    "El token de MercadoPago venció y no hay refresh token. Por favor, reconectá tu cuenta en Configuración > Integraciones.");
        }

        // Q1=D (CEO 2026-05-12): igual que handleOAuthCallback — validar appAccessToken antes
        // de llamar al SDK. El SDK rechaza con MPApiException opaca si está vacío/inválido.
        if (appAccessToken == null || appAccessToken.isBlank()) {
            log.error("MP_ACCESS_TOKEN no configurado — flujo de renovación de token roto. "
                    + "Configurar la variable de entorno MP_ACCESS_TOKEN en el servidor.");
            throw new IllegalStateException(
                    "Token de aplicación MP no configurado. El owner debe reconectar la cuenta manualmente.");
        }

        try {
            // Q1=D (CEO 2026-05-12): usar appAccessToken en vez de clientSecret.
            // Mismo fix que handleOAuthCallback — el SDK OauthClient requiere el access_token
            // de la aplicación marketplace (APP_USR-...), no el client secret.
            MPRequestOptions appRequestOptions = MPRequestOptions.builder()
                    .accessToken(appAccessToken)
                    .build();
            OauthClient oauthClient = new OauthClient();
            RefreshOauthCredential credential = oauthClient.refreshCredential(
                    integration.getRefreshToken(), appRequestOptions);

            integration.setAccessToken(credential.getAccessToken());
            if (credential.getRefreshToken() != null) {
                integration.setRefreshToken(credential.getRefreshToken());
            }
            if (credential.getExpiresIn() != null && credential.getExpiresIn() > 0) {
                integration.setExpiresAt(TimezoneUtils.nowDateTimeFallback().plusSeconds(credential.getExpiresIn()));
            }

            paymentIntegrationRepository.save(integration);
            log.info("MP access token refreshed successfully for company {}", integration.getCompany().getId());

        } catch (MPApiException e) {
            // Q1=D (CEO 2026-05-12): mismo logging mejorado que handleOAuthCallback.
            // statusCode + body de MP ayudan a diagnosticar "invalid_grant" (refresh token expiró)
            // vs "unauthorized_client" (appAccessToken incorrecto). Sin exponer secrets.
            log.error("MP token refresh failed — statusCode={} body={} companyId={}. Owner must reconnect.",
                    e.getApiResponse() != null ? e.getApiResponse().getStatusCode() : "N/A",
                    e.getApiResponse() != null ? e.getApiResponse().getContent() : e.getMessage(),
                    integration.getCompany().getId(), e);
            throw new IllegalStateException(
                    "No se pudo renovar el token de MercadoPago. Por favor, reconectá tu cuenta en Configuración > Integraciones.");
        } catch (MPException e) {
            log.error("MP token refresh failed for company {}: {}. Owner must reconnect.",
                    integration.getCompany().getId(), e.getMessage(), e);
            throw new IllegalStateException(
                    "No se pudo renovar el token de MercadoPago. Por favor, reconectá tu cuenta en Configuración > Integraciones.");
        }
    }

    // ==================== Account Info ====================

    @Override
    @Transactional(readOnly = true)
    public MpAccountInfoDTO getMpAccountInfo(Company company) {
        // R-04 multi-tenant: la integración se obtiene por company — nunca se acepta companyId externo aquí.
        // El controller ya derivó la company del JWT del owner autenticado antes de llamar a este método.
        PaymentIntegration integration = paymentIntegrationRepository
                .findByCompanyAndProviderAndIsActiveTrue(company, PaymentProvider.MERCADOPAGO)
                .orElseThrow(() -> new IllegalStateException(
                        "La empresa no tiene MercadoPago conectado."));

        // N-05: proactive token refresh si el token está por vencer (mismo patrón que createPreference).
        // Sin este guard, la llamada a /users/me fallaría con 401 y el owner vería un error opaco.
        // El refresh falla con IllegalStateException si el refresh_token es inválido — propagamos hacia 502.
        if (integration.isTokenExpired()) {
            log.info("MP access token expired for company {} before account-info fetch. Attempting refresh.",
                    company.getId());
            refreshAccessToken(integration);
        }

        // SEC-ACCOUNT-INFO: el accessToken se usa SOLO para la llamada al SDK — NUNCA se incluye
        // en el DTO de respuesta ni en los logs. Solo se loguea el companyId.
        String companyAccessToken = integration.getAccessToken();

        try {
            // Reusamos el patrón MPRequestOptions per-call (N-49) ya establecido en createPreference.
            // UserClient.get() con MPRequestOptions equivale a GET /users/me con Bearer <token>.
            // No existe un overload get(Long id, MPRequestOptions) en el SDK 2.1.28 —
            // el método correcto es get(MPRequestOptions) sin ID (retorna el usuario del token).
            MPRequestOptions requestOptions = MPRequestOptions.builder()
                    .accessToken(companyAccessToken)
                    .build();
            UserClient userClient = new UserClient();
            User user = userClient.get(requestOptions);

            if (user == null) {
                log.warn("MP /users/me returned null for company {}", company.getId());
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "No pudimos obtener la información de la cuenta de Mercado Pago.");
            }

            // Construimos fullName concatenando first_name + last_name.
            // Cualquiera de los dos puede ser null en cuentas MP con perfil incompleto.
            String firstName = user.getFirstName();
            String lastName = user.getLastName();
            String fullName = null;
            if (firstName != null || lastName != null) {
                fullName = ((firstName != null ? firstName : "") + " " + (lastName != null ? lastName : "")).trim();
                if (fullName.isEmpty()) fullName = null;
            }

            log.info("MP account info fetched for company {}", company.getId());
            // SEC-ACCOUNT-INFO: solo los 5 campos públicos — accessToken fuera del DTO.
            return MpAccountInfoDTO.builder()
                    .email(user.getEmail())
                    .fullName(fullName)
                    .nickname(user.getNickname())
                    // mpUserId: MP devuelve un Long; lo convertimos a String para consistencia con el DTO
                    // y para evitar problemas de precisión en JSON (JS no representa Long > 2^53).
                    .mpUserId(user.getId() != null ? String.valueOf(user.getId()) : null)
                    .countryId(user.getCountryId())
                    .build();

        } catch (ResponseStatusException e) {
            throw e; // re-propagamos la 502 que ya construimos arriba
        } catch (MPApiException e) {
            // 401 = token expirado post-refresh-fallido o refresh_token inválido.
            // Cualquier error MP API → 502 BAD_GATEWAY al cliente (no exponemos el body MP).
            log.error("MP API error fetching account info for company {}: statusCode={} body={}",
                    company.getId(),
                    e.getApiResponse() != null ? e.getApiResponse().getStatusCode() : "N/A",
                    e.getApiResponse() != null ? e.getApiResponse().getContent() : e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "No pudimos obtener la información de la cuenta de Mercado Pago. La conexión sigue activa.");
        } catch (MPException e) {
            log.error("MP exception fetching account info for company {}: {}", company.getId(), e.getMessage(), e);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "No pudimos obtener la información de la cuenta de Mercado Pago. La conexión sigue activa.");
        }
    }

    private String buildRedirectUri(String baseUrl) {
        return baseUrl + "/api/integrations/mercadopago/callback";
    }

    /**
     * N-29: Builds a Company proxy reference via EntityManager.getReference().
     * This is the JPA-correct way to set a FK without loading the full entity.
     * Avoids the previous reflection hack (new Company() + setAccessible).
     */
    private Company buildCompanyRef(Long companyId) {
        return entityManager.getReference(Company.class, companyId);
    }

    /**
     * BUG-2 fix (2026-05-30): persists a dedup row for a successfully processed payment webhook.
     *
     * <p>Mirrors {@code MpPreapprovalServiceImpl.recordProcessed()} — see that class for the
     * rationale on ordering (record AFTER processing so failures leave no dedup row and MP retries).
     *
     * <p>A {@link org.springframework.dao.DataIntegrityViolationException} on INSERT means another
     * thread raced and already recorded the same eventId — that is the happy case for concurrent
     * dedup. Any other exception is logged and swallowed: a missing dedup row is suboptimal but
     * recoverable (worst case: one extra no-op webhook re-processed), whereas propagating would
     * cause MP to retry forever on non-2xx.
     *
     * @param eventId MP payment id — stable across retries for the same payment event.
     */
    private void recordPaymentProcessed(String eventId) {
        if (eventId == null || eventId.isBlank()) {
            // Defensive: should not happen because processWebhook guards on resourceId before calling,
            // but guard here too so the method is safe to call independently.
            return;
        }
        try {
            processedWebhookEventRepository.save(
                    ProcessedWebhookEvent.builder()
                            .eventId(eventId)
                            .source(WEBHOOK_SOURCE_MP_PAYMENT)
                            .build());
            log.debug("Recorded dedup row for MP payment eventId={}", eventId);
        } catch (Exception e) {
            // UNIQUE constraint violation = another thread already recorded — happy-path race.
            // Any other exception: log and continue; missing dedup row is recoverable.
            log.warn("Could not record ProcessedWebhookEvent for MP payment eventId={}: {}", eventId, e.getMessage());
        }
    }

    /**
     * MP C-01 / MP C-02: Maps an MP payment status string to our OnlinePaymentStatus enum.
     * Returns null for statuses that require no state change (e.g. unknown/ignored).
     *
     * Covered statuses (per MercadoPago documentation):
     *   approved      → APPROVED
     *   rejected      → REJECTED
     *   cancelled     → EXPIRED  (preference expired or user cancelled)
     *   refunded      → REFUNDED (MP C-02)
     *   in_process    → IN_PROCESS (MP C-02; under review, no action needed)
     *   in_mediation  → IN_MEDIATION (MP C-02; dispute opened)
     *   charged_back  → CHARGED_BACK (MP C-02; credit card chargeback — urgent)
     */
    private OnlinePaymentStatus mapMpStatus(String mpStatus) {
        if (mpStatus == null) return null;
        return switch (mpStatus) {
            case "approved"     -> OnlinePaymentStatus.APPROVED;
            case "rejected"     -> OnlinePaymentStatus.REJECTED;
            case "cancelled"    -> OnlinePaymentStatus.EXPIRED;
            case "refunded"     -> OnlinePaymentStatus.REFUNDED;
            case "in_process"   -> OnlinePaymentStatus.IN_PROCESS;
            case "in_mediation" -> OnlinePaymentStatus.IN_MEDIATION;
            case "charged_back" -> OnlinePaymentStatus.CHARGED_BACK;
            default             -> null;
        };
    }

    /**
     * Fallback for createPreference when the MercadoPago circuit breaker is OPEN.
     * Returns an error response instead of propagating the exception to the client.
     */
    @SuppressWarnings("unused")
    public PaymentPreferenceResponseDTO createPreferenceFallback(Long appointmentId, Company company, String baseUrl, Throwable ex) {
        log.warn("[CircuitBreaker/mercadopago] OPEN — createPreference fallback triggered. cause={}", ex.getMessage());
        throw new IllegalStateException(
                "El servicio de pagos no está disponible en este momento. Por favor intentá de nuevo en unos minutos.");
    }

    /**
     * Resolves the amount to charge based on service deposit configuration.
     * D4: seña configurable — owner decides deposit amount or full price.
     *
     * Billing integrity: uses appointment.priceAtBooking as the base full price when available,
     * falling back to service.getPrice() for legacy appointments where priceAtBooking is null.
     * This prevents charging the client a price that was changed after the booking was made.
     *
     * <p>Priority order (LF-1 fix 2026-05-06):
     * <ol>
     *   <li>{@code appointment.depositAmountAtBooking} — snapshot capturado al booking
     *       (computeDepositSnapshot ya resolvió PERCENT * basePrice o FIXED amount).
     *       Inmutable post-booking; el cliente paga exactamente lo que vio.</li>
     *   <li>Fallback legacy: si snapshot null pero {@code service.depositAmount > 0} →
     *       usar ese (turnos viejos pre-LF-1, modo FIXED sin snapshot).</li>
     *   <li>Default: precio completo (sin seña configurada o seña inválida).</li>
     * </ol>
     *
     * <p>Por qué importa: antes del fix, modo PERCENT no llegaba al cobro — el snapshot
     * se calculaba bien en booking ($3000 = 30% de $10000) pero {@code resolvePaymentAmount}
     * leía {@code service.getDepositAmount()} (null en modo PERCENT) y caía a basePrice ($10000).
     *
     * @param appointment the appointment being paid (used for priceAtBooking + depositAmountAtBooking)
     * @param service     the associated service (used for deposit config and legacy fallback)
     */
    private BigDecimal resolvePaymentAmount(Appointment appointment, Service service) {
        // Billing integrity: prefer captured price over current service price.
        // El precio ARS es el que MP usa (currencyId="ARS"). Fallback: precio ARS activo del servicio.
        // Si tampoco existe, null → el caller detecta amount == null y lanza excepción.
        BigDecimal basePrice = (appointment.getPriceAtBooking() != null)
                ? appointment.getPriceAtBooking()
                : service.getPriceFor("ARS").orElse(null);

        // LF-1 fix 2026-05-06: el snapshot captura PERCENT correctamente al booking.
        // Esto debe leerse PRIMERO — antes el código solo leía service.depositAmount (null en PERCENT).
        BigDecimal snapshot = appointment.getDepositAmountAtBooking();
        if (snapshot != null && snapshot.compareTo(BigDecimal.ZERO) > 0) {
            return snapshot;
        }

        if (Boolean.TRUE.equals(service.getDepositRequired())) {
            // Legacy fallback: turnos pre-LF-1 sin snapshot, FIXED amount.
            if (service.getDepositAmount() != null && service.getDepositAmount().compareTo(BigDecimal.ZERO) > 0) {
                return service.getDepositAmount();
            }
        }
        return basePrice;
    }

    /**
     * @deprecated Use {@link #resolvePaymentAmount(Appointment, Service)} instead.
     * Kept for any internal callers that may exist; delegates to the new signature.
     * El precio ARS es el que MP usa como base (restricción currencyId="ARS" de MP Argentina).
     */
    @Deprecated
    private BigDecimal resolvePaymentAmount(Service service) {
        if (Boolean.TRUE.equals(service.getDepositRequired())) {
            if (service.getDepositAmount() != null && service.getDepositAmount().compareTo(BigDecimal.ZERO) > 0) {
                return service.getDepositAmount();
            }
        }
        return service.getPriceFor("ARS").orElse(null);
    }

    // ==================== LF-2 implementation (2026-05-06) ====================

    /**
     * LF-2 (2026-05-06): handler para webhooks MP del cobro restante.
     *
     * <p>Disparado desde {@link #processWebhook} cuando externalRef tiene prefix
     * {@link RemainingPaymentLinkServiceImpl#REMAINING_REF_PREFIX}. Extrae el appointmentId
     * del prefix, hace lookup, mapea estado MP → {@link OnlinePaymentStatus} y persiste.
     *
     * <p>Idempotencia: si {@code remainingPaymentStatus} ya está en el estado target → skip
     * (espejo de la lógica del deposit en {@link #processWebhook}).
     *
     * <p>Cross-tenant guard (N-27 espejo): valida {@code collector_id} del payment contra
     * {@code integration.providerUserId} de la empresa. Si mismatch → reject.
     *
     * <p>Policy NOT applied here. Webhook FAILED no es lo mismo que deadline expirado:
     * el cliente puede reintentar antes del deadline. Las políticas
     * {@link com.vinda.vinda.model.enums.CancellationPolicyOnUnpaid} (AUTO_CANCEL,
     * ALERT_OWNER, STRIKE_SYSTEM, CUSTOM) las aplica
     * {@link com.vinda.vinda.scheduler.RemainingPaymentDeadlineScheduler#applyDeadlinePolicies()}
     * cuando expira el deadline sin éxito. Acá sólo registramos el resultado del intento.
     *
     * <p>Emails LF-3 (fire-and-forget):
     * <ul>
     *   <li>APPROVED → {@code sendRemainingPaymentSuccess(client)}.</li>
     *   <li>REJECTED → {@code sendRemainingPaymentFailedToClient} + {@code ToOwner} (alert revenue).</li>
     * </ul>
     *
     * <p>Package-private para tests unitarios.
     */
    void processRemainingPaymentWebhook(com.mercadopago.resources.payment.Payment payment,
                                         String externalRef, String resourceId) {
        // Parse appointmentId from externalRef format "REMAINING_{appointmentId}"
        Long appointmentId;
        try {
            String idPart = externalRef.substring(RemainingPaymentLinkServiceImpl.REMAINING_REF_PREFIX.length());
            appointmentId = Long.parseLong(idPart);
        } catch (NumberFormatException | IndexOutOfBoundsException e) {
            log.warn("[RemainingPayment] Invalid externalRef format: {} (resourceId={})", externalRef, resourceId);
            return;
        }

        // Webhook is server-to-server: bypass tenant filter (server already authenticated by signature).
        Appointment appointment = appointmentRepository.findById(appointmentId).orElse(null);
        if (appointment == null) {
            log.warn("[RemainingPayment] Appointment {} not found for resourceId={}", appointmentId, resourceId);
            return;
        }

        // LF-7 Q5=A (2026-05-16): cross-tenant guard del saldo restante extendido para split.
        // Bajo modelo Laura, el resto puede ir a la cuenta MP del PROFESIONAL (no del owner).
        // El guard original solo acepta collector_id == owner.providerUserId — rechazaría todos
        // los webhooks del resto cuando el split está activo. Extensión: aceptar también
        // collector_id que coincida con mpUserId de algún profesional con split activo en la empresa.
        // Si no matchea ninguno (owner ni profesional activo) → rechazar (defense-in-depth).
        Long paymentCollectorId = payment.getCollectorId();
        if (paymentCollectorId != null && appointment.getCompany() != null) {
            String collectorIdStr = String.valueOf(paymentCollectorId);
            PaymentIntegration integration = paymentIntegrationRepository
                    .findByCompanyAndProviderAndIsActiveTrue(appointment.getCompany(), PaymentProvider.MERCADOPAGO)
                    .orElse(null);
            boolean matchesOwner = integration != null
                    && integration.getProviderUserId() != null
                    && integration.getProviderUserId().equals(collectorIdStr);
            boolean matchesActiveProfessional = !matchesOwner && mpMarketplaceSplitService
                    .isCollectorIdAnyActiveProfessional(collectorIdStr, appointment.getCompany());
            if (!matchesOwner && !matchesActiveProfessional) {
                log.warn("[RemainingPayment] N-27 (LF-7) collector_id mismatch for appointment {}. " +
                        "Got={} but neither owner.providerUserId={} nor any active professional matches. Rejecting.",
                        appointmentId, collectorIdStr,
                        integration != null ? integration.getProviderUserId() : "null");
                return;
            }
            if (matchesActiveProfessional) {
                log.info("[RemainingPayment] LF-7 split-aware guard: collector_id {} matches active professional for appointment {} — accepted",
                        collectorIdStr, appointmentId);
            }
        }

        String mpStatus = payment.getStatus();
        OnlinePaymentStatus targetStatus = mapMpStatus(mpStatus);
        if (targetStatus == null) {
            log.debug("[RemainingPayment] Payment {} status '{}' for appointment {} — no action",
                    resourceId, mpStatus, appointmentId);
            return;
        }

        // Idempotency: skip if already in target state (MP retries on non-2xx).
        OnlinePaymentStatus currentStatus = appointment.getRemainingPaymentStatus();
        if (currentStatus == targetStatus) {
            log.info("[RemainingPayment] Idempotency: appointment {} already in status {} — skipping",
                    appointmentId, currentStatus);
            return;
        }

        appointment.setRemainingPaymentStatus(targetStatus);
        appointment.setRemainingMpPaymentId(resourceId);

        BigDecimal amount = appointment.getRemainingAmount();

        switch (targetStatus) {
            case APPROVED -> {
                appointment.setRemainingPaymentApprovedAt(TimezoneUtils.nowDateTimeFallback());
                log.info("[RemainingPayment] Appointment {} marked APPROVED (resourceId={}, amount={})",
                        appointmentId, resourceId, amount);
            }
            case REJECTED -> log.info("[RemainingPayment] Appointment {} payment REJECTED (resourceId={})",
                    appointmentId, resourceId);
            case EXPIRED -> log.info("[RemainingPayment] Appointment {} payment EXPIRED (resourceId={})",
                    appointmentId, resourceId);
            case REFUNDED -> log.warn("[RemainingPayment] Appointment {} REFUNDED (resourceId={}) — owner notified via log",
                    appointmentId, resourceId);
            case CHARGED_BACK -> log.warn("[RemainingPayment] Appointment {} CHARGED_BACK (resourceId={}) — URGENT",
                    appointmentId, resourceId);
            case IN_MEDIATION -> log.warn("[RemainingPayment] Appointment {} IN_MEDIATION (resourceId={})",
                    appointmentId, resourceId);
            default -> log.debug("[RemainingPayment] Appointment {} targetStatus {}", appointmentId, targetStatus);
        }

        appointmentRepository.save(appointment);

        // LF-3 emails: fire-and-forget, never block webhook (must return 200 to MP).
        // Wrapped in try/catch — email failure must not propagate.
        try {
            if (targetStatus == OnlinePaymentStatus.APPROVED) {
                emailNotificationService.sendRemainingPaymentSuccess(appointment, amount);
            } else if (targetStatus == OnlinePaymentStatus.REJECTED) {
                emailNotificationService.sendRemainingPaymentFailedToClient(appointment, amount);
                emailNotificationService.sendRemainingPaymentFailedToOwner(appointment, amount);
            }
        } catch (Exception e) {
            log.error("[RemainingPayment] Email notification failed for appointment {}: {}",
                    appointmentId, e.getMessage());
        }
    }

    /**
     * LF-2 (2026-05-06): calcula y persiste {@code remainingAmount} +
     * {@code remainingPaymentDeadline} cuando se confirma la seña.
     *
     * <p>Disparado desde {@link #processWebhook} en el case APPROVED del deposit.
     * Sin este cálculo, el scheduler de phase 1 nunca encuentra candidatos
     * ({@code remainingAmount IS NOT NULL AND > 0}) y la feature LF-2 entera
     * queda inerte (síntoma observado: query devuelve 0 rows siempre).
     *
     * <p>Fórmulas:
     * <ul>
     *   <li>{@code remainingAmount = priceAtBooking - depositAmountAtBooking}.
     *       Ambos snapshots — inmunes a cambios post-booking del precio del servicio.</li>
     *   <li>{@code remainingPaymentDeadline = startAt - preChargeHoursBeforeAppointment}.
     *       Es el momento en que el scheduler genera el link de pago al cliente.
     *       Si la empresa no configuró pre-charge → null = empresa no usa LF-2.</li>
     * </ul>
     *
     * <p>No-op cases (todos válidos, no errores):
     * <ul>
     *   <li>{@code priceAtBooking} o {@code depositAmountAtBooking} null → turno legacy o sin seña configurada.</li>
     *   <li>{@code remainingAmount <= 0} → cliente pagó 100% al booking, no hay restante.</li>
     *   <li>{@code preChargeHoursBeforeAppointment} null → empresa no usa cobro restante automático.</li>
     *   <li>{@code startAt} null → datos corruptos (defensive).</li>
     * </ul>
     *
     * <p>NO persiste — el caller {@link #processWebhook} hace {@code save(appointment)}
     * después de mutar varios campos en la misma transacción.
     *
     * <p>Package-private para tests unitarios.
     */
    void calculateAndSetRemainingPaymentFields(Appointment appointment) {
        BigDecimal priceAtBooking = appointment.getPriceAtBooking();
        BigDecimal depositAtBooking = appointment.getDepositAmountAtBooking();

        // No snapshot disponible → turno legacy o sin seña configurada. No hay restante a calcular.
        if (priceAtBooking == null || depositAtBooking == null) {
            log.debug("[RemainingPayment] Appointment {} skipped: priceAtBooking={}, depositAtBooking={} (legacy/no-deposit)",
                    appointment.getId(), priceAtBooking, depositAtBooking);
            return;
        }

        BigDecimal remaining = priceAtBooking.subtract(depositAtBooking);
        if (remaining.compareTo(BigDecimal.ZERO) <= 0) {
            // Cliente pagó 100% al booking (deposit cubre todo) — no hay restante.
            log.debug("[RemainingPayment] Appointment {} fully paid at booking (price={}, deposit={}) — no remaining charge",
                    appointment.getId(), priceAtBooking, depositAtBooking);
            return;
        }

        appointment.setRemainingAmount(remaining);

        // Deadline: scheduler usa esto para detectar cuándo cobrar. Sin preChargeHours → no se cobra automático.
        if (appointment.getCompany() != null
                && appointment.getCompany().getPreChargeHoursBeforeAppointment() != null
                && appointment.getStartAt() != null) {
            int preChargeHours = appointment.getCompany().getPreChargeHoursBeforeAppointment();
            // Deadline para que el cliente pague el saldo: el scheduler genera el link
            // en startAt - preChargeHours, y le da preChargeHours al cliente para pagar.
            // remainingPaymentDeadline = startAt (el deadline final = empieza el turno).
            // El scheduler phase 2 corre cuando deadline <= now, i.e., el turno ya empezó.
            //
            // Decisión 2026-05-06: deadline = startAt (no startAt-preChargeHours).
            // Razón: el cliente recibe el link en startAt-preChargeHours y tiene HASTA
            // el turno mismo para pagar. Si llega al turno sin pagar → deadline expirado
            // → policy aplica (AUTO_CANCEL/ALERT_OWNER/etc).
            appointment.setRemainingPaymentDeadline(appointment.getStartAt());
            log.info("[RemainingPayment] Appointment {} remaining={}, deadline={} (preCharge={}h)",
                    appointment.getId(), remaining, appointment.getStartAt(), preChargeHours);
        } else {
            // Empresa no configuró LF-2: remainingAmount queda seteado pero deadline null.
            // El scheduler de phase 1 NO encontrará este turno (filtra por preChargeHoursBeforeAppointment != null
            // a nivel CompanyRepository.findAllWithRemainingPaymentConfig).
            log.info("[RemainingPayment] Appointment {} remaining={} (no preCharge configured — manual collection)",
                    appointment.getId(), remaining);
        }
    }
}
