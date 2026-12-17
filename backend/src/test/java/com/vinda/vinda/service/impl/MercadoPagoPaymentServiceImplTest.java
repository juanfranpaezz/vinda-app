package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.payment.PaymentIntegrationStatusDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.PaymentIntegration;
import com.vinda.vinda.model.entity.Service;
import com.vinda.vinda.model.entity.ServicePrice;
import com.vinda.vinda.model.enums.OnlinePaymentStatus;
import com.vinda.vinda.model.enums.PaymentProvider;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.PaymentIntegrationRepository;
import com.vinda.vinda.repository.ProcessedWebhookEventRepository;
import com.vinda.vinda.service.EmailNotificationService;
import com.vinda.vinda.service.MpMarketplaceSplitService;
import com.vinda.vinda.service.RealTimeNotificationService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Unit tests for MercadoPagoPaymentServiceImpl.
 *
 * Notes on scope:
 * - Tests that call the real MP SDK (buildAuthorizationUrl, handleOAuthCallback,
 *   createPreference, processWebhook) require live network/SDK. They are skipped here.
 * - Tests that only use internal logic (validateOAuthState, getStatus, disconnect)
 *   are fully covered without SDK.
 *
 * Covers:
 * - validateOAuthState: valid nonce, invalid format, expired nonce, null input
 * - getStatus: connected / disconnected
 * - disconnect: deactivates active integration
 * - createPreference: throws when company has no MP integration
 * - createPreference: throws when appointment not found
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("MercadoPagoPaymentServiceImpl — Unit Tests")
class MercadoPagoPaymentServiceImplTest {

    @Mock private PaymentIntegrationRepository paymentIntegrationRepository;
    @Mock private AppointmentRepository appointmentRepository;
    @Mock private RealTimeNotificationService notificationService;
    @Mock private EntityManager entityManager;
    @Mock private EmailNotificationService emailNotificationService;
    @Mock private MpMarketplaceSplitService mpMarketplaceSplitService;
    // BUG-2 fix (2026-05-30): new constructor-injected field; must be present or @InjectMocks cannot wire.
    @Mock private ProcessedWebhookEventRepository processedWebhookEventRepository;

    @InjectMocks
    private MercadoPagoPaymentServiceImpl service;

    private Company company;

    @BeforeEach
    void setUp() {
        // Inject required @Value fields via ReflectionTestUtils
        ReflectionTestUtils.setField(service, "clientId", "test-client-id");
        ReflectionTestUtils.setField(service, "clientSecret", "test-client-secret");
        ReflectionTestUtils.setField(service, "sandbox", true);

        company = new Company();
        company.setId(1L);
        company.setName("Test Company");
        company.setIsActive(true);
    }

    /**
     * Helper: agrega un ServicePrice ARS a un Service para tests.
     * Reemplaza el antiguo svc.setPrice(BigDecimal) que ya no existe
     * desde la migración multi-moneda (Q8=B, 2026-05-10).
     */
    private static void addArsPrice(Service svc, BigDecimal amount) {
        ServicePrice sp = new ServicePrice();
        sp.setService(svc);
        sp.setCurrency("ARS");
        sp.setAmount(amount);
        sp.setActive(true);
        svc.getPrices().add(sp);
    }

    // ──────────────────────────────────────────────────────────────────────────
    // validateOAuthState
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("validateOAuthState")
    class ValidateOAuthState {

        @Test
        @DisplayName("validateOAuthState_NullState_ReturnsNull")
        void validateOAuthState_NullState_ReturnsNull() {
            assertThat(service.validateOAuthState(null)).isNull();
        }

        @Test
        @DisplayName("validateOAuthState_MissingCompanyPrefix_ReturnsNull")
        void validateOAuthState_MissingCompanyPrefix_ReturnsNull() {
            assertThat(service.validateOAuthState("invalid_format")).isNull();
        }

        @Test
        @DisplayName("validateOAuthState_NoNoncePart_ReturnsNull")
        void validateOAuthState_NoNoncePart_ReturnsNull() {
            // "company_123" without trailing nonce after second underscore
            assertThat(service.validateOAuthState("company_123")).isNull();
        }

        @Test
        @DisplayName("validateOAuthState_NonNumericCompanyId_ReturnsNull")
        void validateOAuthState_NonNumericCompanyId_ReturnsNull() {
            assertThat(service.validateOAuthState("company_abc_nonce123")).isNull();
        }

        @Test
        @DisplayName("validateOAuthState_ValidNonce_ReturnsCompanyIdAndConsumesNonce")
        void validateOAuthState_ValidNonce_ReturnsCompanyIdAndConsumesNonce() {
            // We need to inject a nonce into the internal Caffeine cache.
            // Do this by calling buildAuthorizationUrl and capturing its nonce would require
            // MP SDK. Instead, inject directly via the internal cache using ReflectionTestUtils.
            com.github.benmanes.caffeine.cache.Cache<Long, String> cache =
                    (com.github.benmanes.caffeine.cache.Cache<Long, String>)
                    ReflectionTestUtils.getField(service, "oauthNonceCache");

            cache.put(42L, "abc123xyz456");

            Long companyId = service.validateOAuthState("company_42_abc123xyz456");

            assertThat(companyId).isEqualTo(42L);
            // Nonce should be consumed — second call returns null
            assertThat(service.validateOAuthState("company_42_abc123xyz456")).isNull();
        }

        @Test
        @DisplayName("validateOAuthState_WrongNonce_ReturnsNull")
        void validateOAuthState_WrongNonce_ReturnsNull() {
            com.github.benmanes.caffeine.cache.Cache<Long, String> cache =
                    (com.github.benmanes.caffeine.cache.Cache<Long, String>)
                    ReflectionTestUtils.getField(service, "oauthNonceCache");

            cache.put(7L, "correct-nonce");

            Long result = service.validateOAuthState("company_7_wrong-nonce");

            assertThat(result).isNull();
        }

        @Test
        @DisplayName("validateOAuthState_NoNonceCached_ReturnsNull")
        void validateOAuthState_NoNonceCached_ReturnsNull() {
            // Company 999 has no nonce cached
            assertThat(service.validateOAuthState("company_999_anynonce")).isNull();
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // getStatus
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("getStatus")
    class GetStatus {

        @Test
        @DisplayName("getStatus_ActiveIntegration_ReturnsConnectedTrue")
        void getStatus_ActiveIntegration_ReturnsConnectedTrue() {
            PaymentIntegration integration = new PaymentIntegration();
            integration.setIsActive(true);
            integration.setProviderUserId("mp-user-123");
            integration.setPublicKey("APP_USR-xyz");

            when(paymentIntegrationRepository.findByCompanyAndProviderAndIsActiveTrue(
                    company, PaymentProvider.MERCADOPAGO))
                    .thenReturn(Optional.of(integration));

            PaymentIntegrationStatusDTO status = service.getStatus(company);

            assertThat(status.isConnected()).isTrue();
            assertThat(status.getMpUserId()).isEqualTo("mp-user-123");
            assertThat(status.getPublicKey()).isEqualTo("APP_USR-xyz");
        }

        @Test
        @DisplayName("getStatus_NoActiveIntegration_ReturnsConnectedFalse")
        void getStatus_NoActiveIntegration_ReturnsConnectedFalse() {
            when(paymentIntegrationRepository.findByCompanyAndProviderAndIsActiveTrue(
                    company, PaymentProvider.MERCADOPAGO))
                    .thenReturn(Optional.empty());

            PaymentIntegrationStatusDTO status = service.getStatus(company);

            assertThat(status.isConnected()).isFalse();
            assertThat(status.getMpUserId()).isNull();
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // disconnect
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("disconnect")
    class Disconnect {

        @Test
        @DisplayName("disconnect_ActiveIntegration_SetsIsActiveFalse")
        void disconnect_ActiveIntegration_SetsIsActiveFalse() {
            PaymentIntegration integration = new PaymentIntegration();
            integration.setIsActive(true);
            integration.setProvider(PaymentProvider.MERCADOPAGO);

            when(paymentIntegrationRepository.findByCompanyAndProviderAndIsActiveTrue(
                    company, PaymentProvider.MERCADOPAGO))
                    .thenReturn(Optional.of(integration));

            service.disconnect(company);

            assertThat(integration.getIsActive()).isFalse();
            verify(paymentIntegrationRepository).save(integration);
        }

        @Test
        @DisplayName("disconnect_NoActiveIntegration_DoesNothing")
        void disconnect_NoActiveIntegration_DoesNothing() {
            when(paymentIntegrationRepository.findByCompanyAndProviderAndIsActiveTrue(
                    company, PaymentProvider.MERCADOPAGO))
                    .thenReturn(Optional.empty());

            service.disconnect(company);

            verify(paymentIntegrationRepository, never()).save(any());
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // createPreference — error paths (no SDK call needed)
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("createPreference — error paths")
    class CreatePreferenceErrors {

        @Test
        @DisplayName("createPreference_AppointmentNotFound_ThrowsEntityNotFoundException")
        void createPreference_AppointmentNotFound_ThrowsEntityNotFoundException() {
            when(appointmentRepository.findByIdAndCompany(99L, company))
                    .thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.createPreference(99L, company, "https://app.vinda.io"))
                    .isInstanceOf(EntityNotFoundException.class);
        }

        @Test
        @DisplayName("createPreference_NoMPIntegration_ThrowsIllegalStateException")
        void createPreference_NoMPIntegration_ThrowsIllegalStateException() {
            Appointment appointment = new Appointment();
            appointment.setId(1L);
            appointment.setCompany(company);

            Service svc = new Service();
            svc.setName("Corte");
            addArsPrice(svc, BigDecimal.valueOf(1500));
            appointment.setService(svc);

            when(appointmentRepository.findByIdAndCompany(1L, company))
                    .thenReturn(Optional.of(appointment));
            when(paymentIntegrationRepository.findByCompanyAndProviderAndIsActiveTrue(
                    company, PaymentProvider.MERCADOPAGO))
                    .thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.createPreference(1L, company, "https://app.vinda.io"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("MercadoPago");
        }

        @Test
        @DisplayName("createPreference_AppointmentWithNoService_ThrowsIllegalStateException")
        void createPreference_AppointmentWithNoService_ThrowsIllegalStateException() {
            Appointment appointment = new Appointment();
            appointment.setId(2L);
            appointment.setCompany(company);
            appointment.setService(null); // no service

            PaymentIntegration integration = new PaymentIntegration();
            integration.setAccessToken("token-123");
            integration.setIsActive(true);

            when(appointmentRepository.findByIdAndCompany(2L, company))
                    .thenReturn(Optional.of(appointment));
            when(paymentIntegrationRepository.findByCompanyAndProviderAndIsActiveTrue(
                    company, PaymentProvider.MERCADOPAGO))
                    .thenReturn(Optional.of(integration));

            assertThatThrownBy(() -> service.createPreference(2L, company, "https://app.vinda.io"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("servicio");
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // LF-1 fix (2026-05-06) — resolvePaymentAmount priorities depositAmountAtBooking
    //
    // Bug pre-fix: PERCENT mode bookings cobraban precio completo porque
    // resolvePaymentAmount sólo leía service.getDepositAmount() (null en PERCENT mode).
    // Estos tests verifican que el snapshot persistido en booking se respete al cobrar.
    //
    // Use ReflectionTestUtils.invokeMethod to call the private resolvePaymentAmount method.
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("resolvePaymentAmount — LF-1 fix priority")
    class ResolvePaymentAmountLF1 {

        @Test
        @DisplayName("LF-1: PERCENT mode → uses depositAmountAtBooking (NOT service.depositAmount)")
        void resolvePaymentAmount_PercentMode_UsesSnapshotNotServiceAmount() {
            // Escenario Laura: servicio "Sesión kinesio $10000, seña 30%".
            // computeDepositSnapshot al booking calculó $3000 y lo persistió en depositAmountAtBooking.
            // Antes del fix: resolvePaymentAmount retornaba $10000 (basePrice fallback).
            // Después del fix: retorna $3000 (snapshot).
            Service svc = new Service();
            svc.setName("Sesión kinesio");
            addArsPrice(svc, BigDecimal.valueOf(10000));
            svc.setDepositRequired(true);
            // En modo PERCENT, service.depositAmount es null (sólo depositPercent está seteado).
            svc.setDepositAmount(null);

            Appointment appointment = new Appointment();
            appointment.setPriceAtBooking(BigDecimal.valueOf(10000));
            appointment.setDepositAmountAtBooking(BigDecimal.valueOf(3000));

            BigDecimal result = ReflectionTestUtils.invokeMethod(
                    service, "resolvePaymentAmount", appointment, svc);

            assertThat(result).isEqualByComparingTo(BigDecimal.valueOf(3000));
        }

        @Test
        @DisplayName("LF-1: FIXED mode legacy (no snapshot) → fallback to service.depositAmount")
        void resolvePaymentAmount_LegacyFixed_FallsBackToServiceAmount() {
            // Turno legacy pre-LF-1: no hay snapshot pero service tiene depositAmount.
            Service svc = new Service();
            addArsPrice(svc, BigDecimal.valueOf(8000));
            svc.setDepositRequired(true);
            svc.setDepositAmount(BigDecimal.valueOf(2000));

            Appointment appointment = new Appointment();
            appointment.setPriceAtBooking(BigDecimal.valueOf(8000));
            appointment.setDepositAmountAtBooking(null); // legacy

            BigDecimal result = ReflectionTestUtils.invokeMethod(
                    service, "resolvePaymentAmount", appointment, svc);

            assertThat(result).isEqualByComparingTo(BigDecimal.valueOf(2000));
        }

        @Test
        @DisplayName("LF-1: depositRequired=false → full priceAtBooking")
        void resolvePaymentAmount_NoDepositRequired_ReturnsFullPrice() {
            Service svc = new Service();
            addArsPrice(svc, BigDecimal.valueOf(5000));
            svc.setDepositRequired(false);

            Appointment appointment = new Appointment();
            appointment.setPriceAtBooking(BigDecimal.valueOf(5000));
            appointment.setDepositAmountAtBooking(null);

            BigDecimal result = ReflectionTestUtils.invokeMethod(
                    service, "resolvePaymentAmount", appointment, svc);

            assertThat(result).isEqualByComparingTo(BigDecimal.valueOf(5000));
        }

        @Test
        @DisplayName("LF-1: snapshot takes precedence over service.depositAmount when both set")
        void resolvePaymentAmount_BothPresent_PrefersSnapshot() {
            // Edge case: PERCENT changed to FIXED post-booking. Snapshot debe ganar
            // (billing integrity — el cliente pagó lo que vio al booking).
            Service svc = new Service();
            addArsPrice(svc, BigDecimal.valueOf(10000));
            svc.setDepositRequired(true);
            svc.setDepositAmount(BigDecimal.valueOf(5000)); // owner cambió a FIXED $5000 después

            Appointment appointment = new Appointment();
            appointment.setPriceAtBooking(BigDecimal.valueOf(10000));
            appointment.setDepositAmountAtBooking(BigDecimal.valueOf(3000)); // snapshot al booking

            BigDecimal result = ReflectionTestUtils.invokeMethod(
                    service, "resolvePaymentAmount", appointment, svc);

            // Snapshot wins — snapshot es el contrato que el cliente vio.
            assertThat(result).isEqualByComparingTo(BigDecimal.valueOf(3000));
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // LF-2 fix (2026-05-06) — calculateAndSetRemainingPaymentFields
    //
    // Bug pre-fix: stub vacío con sólo log.debug. El scheduler corre y la query phase 1
    // siempre devuelve 0 rows porque remainingAmount queda null. Estos tests verifican
    // que se setee el campo correctamente para los flows válidos y que se haga skip
    // silencioso para los casos no aplicables.
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("calculateAndSetRemainingPaymentFields — LF-2 impl")
    class CalculateAndSetRemainingPaymentFields {

        @Test
        @DisplayName("LF-2: Sets remainingAmount = priceAtBooking - depositAtBooking")
        void calculate_PercentBooking_SetsRemainingAmount() {
            // Laura: precio $10000, seña 30% → snapshot $3000 → restante $7000.
            Company c = new Company();
            c.setId(1L);
            c.setPreChargeHoursBeforeAppointment(24);

            Appointment appointment = new Appointment();
            appointment.setId(100L);
            appointment.setCompany(c);
            appointment.setPriceAtBooking(BigDecimal.valueOf(10000));
            appointment.setDepositAmountAtBooking(BigDecimal.valueOf(3000));
            appointment.setDate(LocalDate.now().plusDays(2));
            appointment.setStartTime(LocalTime.of(10, 0));

            ReflectionTestUtils.invokeMethod(service, "calculateAndSetRemainingPaymentFields", appointment);

            assertThat(appointment.getRemainingAmount())
                    .isEqualByComparingTo(BigDecimal.valueOf(7000));
            // Deadline = startAt (cliente tiene hasta el turno mismo para pagar)
            assertThat(appointment.getRemainingPaymentDeadline()).isEqualTo(appointment.getStartAt());
        }

        @Test
        @DisplayName("LF-2: priceAtBooking null → no-op (legacy appointment)")
        void calculate_LegacyAppointment_NoOp() {
            Appointment appointment = new Appointment();
            appointment.setId(101L);
            appointment.setPriceAtBooking(null); // legacy
            appointment.setDepositAmountAtBooking(BigDecimal.valueOf(3000));

            ReflectionTestUtils.invokeMethod(service, "calculateAndSetRemainingPaymentFields", appointment);

            assertThat(appointment.getRemainingAmount()).isNull();
            assertThat(appointment.getRemainingPaymentDeadline()).isNull();
        }

        @Test
        @DisplayName("LF-2: depositAtBooking null → no-op (no deposit configured)")
        void calculate_NoDeposit_NoOp() {
            Appointment appointment = new Appointment();
            appointment.setId(102L);
            appointment.setPriceAtBooking(BigDecimal.valueOf(5000));
            appointment.setDepositAmountAtBooking(null); // sin seña configurada

            ReflectionTestUtils.invokeMethod(service, "calculateAndSetRemainingPaymentFields", appointment);

            assertThat(appointment.getRemainingAmount()).isNull();
        }

        @Test
        @DisplayName("LF-2: deposit covers full price → no-op (remaining=0)")
        void calculate_FullyPaidAtBooking_NoOp() {
            // Cliente pagó 100% al booking (deposit = price). No hay restante.
            Appointment appointment = new Appointment();
            appointment.setId(103L);
            appointment.setPriceAtBooking(BigDecimal.valueOf(5000));
            appointment.setDepositAmountAtBooking(BigDecimal.valueOf(5000));

            ReflectionTestUtils.invokeMethod(service, "calculateAndSetRemainingPaymentFields", appointment);

            assertThat(appointment.getRemainingAmount()).isNull();
        }

        @Test
        @DisplayName("LF-2: company without preChargeHours → remainingAmount set, deadline null")
        void calculate_NoPreChargeHours_SetsRemainingButNoDeadline() {
            // Empresa cobra seña pero NO usa cobro automático restante (preCharge null).
            // Use case: gimnasio que cobra seña al booking pero el restante en mostrador.
            Company c = new Company();
            c.setId(1L);
            c.setPreChargeHoursBeforeAppointment(null); // LF-2 off

            Appointment appointment = new Appointment();
            appointment.setId(104L);
            appointment.setCompany(c);
            appointment.setPriceAtBooking(BigDecimal.valueOf(8000));
            appointment.setDepositAmountAtBooking(BigDecimal.valueOf(2000));
            appointment.setDate(LocalDate.now().plusDays(2));
            appointment.setStartTime(LocalTime.of(10, 0));

            ReflectionTestUtils.invokeMethod(service, "calculateAndSetRemainingPaymentFields", appointment);

            // Remaining se setea (registro audit-trail) pero deadline null = scheduler ignora.
            assertThat(appointment.getRemainingAmount())
                    .isEqualByComparingTo(BigDecimal.valueOf(6000));
            assertThat(appointment.getRemainingPaymentDeadline()).isNull();
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // LF-2 fix (2026-05-06) — processRemainingPaymentWebhook
    //
    // Bug pre-fix: stub vacío con sólo log.info. Si MP confirma cobro restante,
    // remainingPaymentStatus queda en PENDING y el scheduler de phase 2 cancela
    // erróneamente el turno (AUTO_CANCEL) aunque el cliente HAYA pagado.
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("processRemainingPaymentWebhook — LF-2 impl")
    class ProcessRemainingPaymentWebhook {

        @Test
        @DisplayName("LF-2: APPROVED → status=APPROVED + email success enviado")
        void webhook_Approved_SetsStatusAndSendsEmail() {
            // Setup: appointment con remaining pending.
            Appointment appointment = new Appointment();
            appointment.setId(200L);
            appointment.setCompany(company);
            appointment.setRemainingAmount(BigDecimal.valueOf(7000));
            appointment.setRemainingPaymentStatus(OnlinePaymentStatus.PENDING);

            when(appointmentRepository.findById(200L)).thenReturn(Optional.of(appointment));
            // Sin integration check (collector_id null skipea N-27).

            // Mock MP Payment SDK object — usamos Mockito porque es un POJO con getters.
            com.mercadopago.resources.payment.Payment mpPayment = mock(
                    com.mercadopago.resources.payment.Payment.class);
            when(mpPayment.getStatus()).thenReturn("approved");
            when(mpPayment.getCollectorId()).thenReturn(null); // skipea N-27

            ReflectionTestUtils.invokeMethod(service, "processRemainingPaymentWebhook",
                    mpPayment, "REMAINING_200", "mp-payment-id-xyz");

            assertThat(appointment.getRemainingPaymentStatus())
                    .isEqualTo(OnlinePaymentStatus.APPROVED);
            assertThat(appointment.getRemainingMpPaymentId()).isEqualTo("mp-payment-id-xyz");
            assertThat(appointment.getRemainingPaymentApprovedAt()).isNotNull();
            verify(appointmentRepository).save(appointment);
            verify(emailNotificationService).sendRemainingPaymentSuccess(appointment, BigDecimal.valueOf(7000));
        }

        @Test
        @DisplayName("LF-2: REJECTED → status=REJECTED + emails al cliente y owner (revenue alert)")
        void webhook_Rejected_SetsStatusAndSendsBothEmails() {
            Appointment appointment = new Appointment();
            appointment.setId(201L);
            appointment.setCompany(company);
            appointment.setRemainingAmount(BigDecimal.valueOf(5000));
            appointment.setRemainingPaymentStatus(OnlinePaymentStatus.PENDING);

            when(appointmentRepository.findById(201L)).thenReturn(Optional.of(appointment));

            com.mercadopago.resources.payment.Payment mpPayment = mock(
                    com.mercadopago.resources.payment.Payment.class);
            when(mpPayment.getStatus()).thenReturn("rejected");
            when(mpPayment.getCollectorId()).thenReturn(null);

            ReflectionTestUtils.invokeMethod(service, "processRemainingPaymentWebhook",
                    mpPayment, "REMAINING_201", "mp-payment-rejected");

            assertThat(appointment.getRemainingPaymentStatus())
                    .isEqualTo(OnlinePaymentStatus.REJECTED);
            // Webhook FAILED ≠ deadline expired → no aplicamos policy acá.
            // Status del appointment no cambia (el scheduler aplica policy si deadline expira).
            verify(emailNotificationService).sendRemainingPaymentFailedToClient(appointment, BigDecimal.valueOf(5000));
            verify(emailNotificationService).sendRemainingPaymentFailedToOwner(appointment, BigDecimal.valueOf(5000));
        }

        @Test
        @DisplayName("LF-2: idempotency — same status target → skip (MP retries on non-2xx)")
        void webhook_AlreadyApproved_Skips() {
            Appointment appointment = new Appointment();
            appointment.setId(202L);
            appointment.setCompany(company);
            appointment.setRemainingPaymentStatus(OnlinePaymentStatus.APPROVED); // ya procesado

            when(appointmentRepository.findById(202L)).thenReturn(Optional.of(appointment));

            com.mercadopago.resources.payment.Payment mpPayment = mock(
                    com.mercadopago.resources.payment.Payment.class);
            when(mpPayment.getStatus()).thenReturn("approved");
            when(mpPayment.getCollectorId()).thenReturn(null);

            ReflectionTestUtils.invokeMethod(service, "processRemainingPaymentWebhook",
                    mpPayment, "REMAINING_202", "mp-retry-id");

            verify(appointmentRepository, never()).save(any());
            verifyNoInteractions(emailNotificationService);
        }

        @Test
        @DisplayName("LF-2: invalid externalRef format → log warn, no-op")
        void webhook_InvalidExternalRef_NoOp() {
            com.mercadopago.resources.payment.Payment mpPayment = mock(
                    com.mercadopago.resources.payment.Payment.class);

            ReflectionTestUtils.invokeMethod(service, "processRemainingPaymentWebhook",
                    mpPayment, "REMAINING_notanumber", "mp-id");

            verifyNoInteractions(appointmentRepository);
            verifyNoInteractions(emailNotificationService);
        }

        @Test
        @DisplayName("LF-2: appointment not found → log warn, no-op")
        void webhook_AppointmentNotFound_NoOp() {
            when(appointmentRepository.findById(999L)).thenReturn(Optional.empty());

            com.mercadopago.resources.payment.Payment mpPayment = mock(
                    com.mercadopago.resources.payment.Payment.class);

            ReflectionTestUtils.invokeMethod(service, "processRemainingPaymentWebhook",
                    mpPayment, "REMAINING_999", "mp-id");

            verifyNoInteractions(emailNotificationService);
        }

        @Test
        @DisplayName("LF-2 N-27: collector_id mismatch → reject (defense-in-depth)")
        void webhook_CollectorIdMismatch_Rejects() {
            Appointment appointment = new Appointment();
            appointment.setId(203L);
            appointment.setCompany(company);
            appointment.setRemainingPaymentStatus(OnlinePaymentStatus.PENDING);

            PaymentIntegration integration = new PaymentIntegration();
            integration.setProviderUserId("REAL_COLLECTOR_123"); // empresa real
            integration.setIsActive(true);

            when(appointmentRepository.findById(203L)).thenReturn(Optional.of(appointment));
            when(paymentIntegrationRepository.findByCompanyAndProviderAndIsActiveTrue(
                    company, PaymentProvider.MERCADOPAGO))
                    .thenReturn(Optional.of(integration));

            com.mercadopago.resources.payment.Payment mpPayment = mock(
                    com.mercadopago.resources.payment.Payment.class);
            when(mpPayment.getCollectorId()).thenReturn(999L); // attacker

            ReflectionTestUtils.invokeMethod(service, "processRemainingPaymentWebhook",
                    mpPayment, "REMAINING_203", "mp-attack");

            // No status change, no save, no emails.
            assertThat(appointment.getRemainingPaymentStatus()).isEqualTo(OnlinePaymentStatus.PENDING);
            verify(appointmentRepository, never()).save(any());
            verifyNoInteractions(emailNotificationService);
        }
    }
}
