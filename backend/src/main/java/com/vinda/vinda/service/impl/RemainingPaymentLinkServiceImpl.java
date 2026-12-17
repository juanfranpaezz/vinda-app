package com.vinda.vinda.service.impl;

import com.mercadopago.client.preference.PreferenceBackUrlsRequest;
import com.mercadopago.client.preference.PreferenceClient;
import com.mercadopago.client.preference.PreferenceItemRequest;
import com.mercadopago.client.preference.PreferencePaymentMethodsRequest;
import com.mercadopago.client.preference.PreferencePaymentTypeRequest;
import com.mercadopago.client.preference.PreferenceRequest;
import com.mercadopago.core.MPRequestOptions;
import com.mercadopago.exceptions.MPApiException;
import com.mercadopago.exceptions.MPException;
import com.mercadopago.resources.preference.Preference;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.PaymentIntegration;
import com.vinda.vinda.model.enums.OnlinePaymentStatus;
import com.vinda.vinda.model.enums.PaymentProvider;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.PaymentIntegrationRepository;
import com.vinda.vinda.service.MpMarketplaceSplitService;
import com.vinda.vinda.service.RemainingPaymentLinkService;
import com.vinda.vinda.utils.TimezoneUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Genera la preferencia de pago MP para el saldo restante de un turno.
 *
 * <p>El externalReference usa el prefijo "REMAINING_{appointmentId}" para que el webhook handler
 * en MercadoPagoPaymentServiceImpl.processWebhook pueda distinguir este pago
 * del pago inicial de la seña (que usa solo "{appointmentId}").
 *
 * <p>Idempotente: si ya existe remainingMpPreferenceId, retorna el checkoutUrl sin crear
 * una nueva preferencia en MP. Esto permite re-enviar el link al cliente sin duplicar cobros.
 *
 * (LF-2 2026-04-28)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RemainingPaymentLinkServiceImpl implements RemainingPaymentLinkService {

    // Prefix used in externalReference to route MP webhooks to remaining payment handler
    // Must be checked in MercadoPagoPaymentServiceImpl.processWebhook for disambiguation
    public static final String REMAINING_REF_PREFIX = "REMAINING_";

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    private final AppointmentRepository appointmentRepository;
    private final PaymentIntegrationRepository paymentIntegrationRepository;
    // LF-7 (2026-05-16, Q1=A invertido): inyectado para resolver si el resto va al profesional
    // (split activo + profesional ≠ owner) o al owner (Camino A o Q2=A bypass).
    private final MpMarketplaceSplitService mpMarketplaceSplitService;

    @Value("${mercadopago.sandbox:true}")
    private boolean sandbox;

    @Value("${mercadopago.client-secret}")
    private String clientSecret;

    @Override
    @Transactional
    public String generateRemainingPaymentLink(Appointment appointment, String baseUrl) {
        // Idempotency: if preference already exists, return the existing checkout URL
        // This prevents double-charge if the scheduler or a manual retry calls this twice
        if (appointment.getRemainingMpPreferenceId() != null) {
            log.info("Remaining payment link already exists for appointment {} — returning existing preference {}",
                    appointment.getId(), appointment.getRemainingMpPreferenceId());
            // Return the MP sandbox/prod URL based on the existing preferenceId
            return buildCheckoutUrl(appointment.getRemainingMpPreferenceId());
        }

        if (appointment.getRemainingAmount() == null || appointment.getRemainingAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalStateException(
                    "No hay saldo restante a cobrar para el turno " + appointment.getId());
        }

        if (appointment.getCompany() == null) {
            throw new IllegalStateException("El turno " + appointment.getId() + " no tiene empresa asociada.");
        }

        PaymentIntegration integration = paymentIntegrationRepository
                .findByCompanyAndProviderAndIsActiveTrue(appointment.getCompany(), PaymentProvider.MERCADOPAGO)
                .orElseThrow(() -> new IllegalStateException(
                        "La empresa no tiene MercadoPago conectado para cobrar el saldo restante."));

        try {
            // LF-7 (2026-05-16, Q1=A invertido + Q2=A bypass): el saldo restante puede ir al
            // profesional asignado (no al owner) si split está activo y el profesional NO es el owner.
            // Antes de LF-7 esto SIEMPRE usaba el token del owner — eso era exactamente lo opuesto
            // al modelo Laura ("la seña al dueño, el resto a la profesional asignada").
            // Si el split está apagado, no hay profesional, profesional==owner (Q2=A), o el OAuth
            // del profesional no es válido → fallback al token del owner (sin pérdida — el owner cobra).
            String resolvedAccessToken = mpMarketplaceSplitService
                    .resolveAccessTokenForRemainingPayment(appointment, appointment.getCompany())
                    .orElse(integration.getAccessToken());
            MPRequestOptions requestOptions = MPRequestOptions.builder()
                    .accessToken(resolvedAccessToken)
                    .build();

            String serviceName = appointment.getService() != null
                    ? appointment.getService().getName()
                    : "Turno";
            String companyName = appointment.getCompany().getName();
            String dateStr = appointment.getDate() != null ? appointment.getDate().format(DATE_FMT) : "";
            String timeStr = appointment.getStartTime() != null ? appointment.getStartTime().format(TIME_FMT) : "";

            String itemTitle = companyName + " - Saldo restante: " + serviceName + " " + dateStr + " " + timeStr;
            // MP Argentina solo acepta currencyId="ARS". El monto lo da appointment.getRemainingAmount().
            // La moneda aquí es siempre ARS — el campo currency del servicio fue migrado a ServicePrice.
            String currency = "ARS";

            PreferenceItemRequest item = PreferenceItemRequest.builder()
                    .title(itemTitle)
                    .quantity(1)
                    .unitPrice(appointment.getRemainingAmount())
                    .currencyId(currency)
                    .build();

            // Remaining payment expiry: 24h (longer than deposit 30min — client has more time)
            OffsetDateTime expiration = OffsetDateTime.now().plusHours(24);

            Long apptId = appointment.getId();
            PreferenceBackUrlsRequest backUrls = PreferenceBackUrlsRequest.builder()
                    .success(baseUrl + "/booking/payment/remaining/success?appointmentId=" + apptId)
                    .failure(baseUrl + "/booking/payment/remaining/failure?appointmentId=" + apptId)
                    .pending(baseUrl + "/booking/payment/remaining/pending?appointmentId=" + apptId)
                    .build();

            PreferencePaymentMethodsRequest paymentMethods = PreferencePaymentMethodsRequest.builder()
                    .excludedPaymentTypes(List.of(
                            PreferencePaymentTypeRequest.builder().id("account_money").build()
                    ))
                    .build();

            // externalReference uses REMAINING_ prefix so the webhook handler can route this
            // to remainingPaymentStatus instead of onlinePaymentStatus (D4 disambiguation).
            String externalRef = REMAINING_REF_PREFIX + apptId;

            PreferenceRequest preferenceRequest = PreferenceRequest.builder()
                    .items(List.of(item))
                    .backUrls(backUrls)
                    .notificationUrl(baseUrl + "/api/payments/webhook")
                    .externalReference(externalRef)
                    .expirationDateTo(expiration)
                    .expires(true)
                    .marketplaceFee(BigDecimal.ZERO) // D5: marketplace_fee = 0%
                    .paymentMethods(paymentMethods)
                    .build();

            PreferenceClient preferenceClient = new PreferenceClient();
            Preference preference = preferenceClient.create(preferenceRequest, requestOptions);

            // Persist state on appointment — PENDING means link generated but not paid yet
            appointment.setRemainingMpPreferenceId(preference.getId());
            appointment.setRemainingPaymentStatus(OnlinePaymentStatus.PENDING);
            appointmentRepository.save(appointment);

            log.info("Remaining payment preference {} created for appointment {} (company {}, amount={})",
                    preference.getId(), apptId, appointment.getCompany().getId(), appointment.getRemainingAmount());

            // Return sandbox or prod checkout URL based on flag (same pattern as deposit payment)
            return sandbox ? preference.getSandboxInitPoint() : preference.getInitPoint();

        } catch (MPApiException | MPException e) {
            log.error("MP error creating remaining payment preference for appointment {}: {}",
                    appointment.getId(), e.getMessage(), e);
            throw new IllegalStateException(
                    "Error al crear el link de pago del saldo restante: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean requiresRemainingPaymentLink(Appointment appointment) {
        // Must have a positive remaining amount
        if (appointment.getRemainingAmount() == null
                || appointment.getRemainingAmount().compareTo(BigDecimal.ZERO) <= 0) {
            return false;
        }
        // Must not already have a payment link generated (idempotency check)
        if (appointment.getRemainingPaymentStatus() != null) {
            return false;
        }
        // Must be a future appointment (no point generating a link for a past appointment)
        if (appointment.getStartAt() == null || !appointment.getStartAt().isAfter(TimezoneUtils.nowDateTimeFallback())) {
            return false;
        }
        return true;
    }

    /**
     * Builds the MP checkout URL from a preferenceId.
     * Used when the link was already generated (idempotency path) and we just need to return
     * the URL. We reconstruct it using the sandbox flag and the stored preferenceId.
     *
     * Note: MP SDK does not expose a "get preference by ID" URL builder directly —
     * we reconstruct from the known URL pattern.
     *
     * Also exposed via the RemainingPaymentLinkService interface for the LF-2 pending-payments
     * endpoint, which needs URLs without triggering a new MP preference creation.
     */
    @Override
    public String buildCheckoutUrl(String preferenceId) {
        // MP sandbox and production checkout URLs differ only by subdomain
        if (sandbox) {
            return "https://sandbox.mercadopago.com.ar/checkout/v1/redirect?pref_id=" + preferenceId;
        }
        return "https://www.mercadopago.com.ar/checkout/v1/redirect?pref_id=" + preferenceId;
    }
}
