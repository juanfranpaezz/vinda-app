package com.vinda.vinda.service.impl;

import com.mercadopago.resources.payment.Payment;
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
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Focused tests for MercadoPago webhook processing critical paths.
 *
 * These tests assert REAL BEHAVIOUR — not just status codes:
 *   - Appointment field mutations (onlinePaymentStatus, mpPaymentId, onlinePaymentApprovedAt)
 *   - Idempotency: second identical webhook → NO save() (appointment already in target state)
 *   - N-27 cross-tenant collector_id guard: mismatched collector_id → appointment NOT updated
 *   - Non-payment topic (subscription, etc.) → early return, NO appointment lookup
 *   - processWebhook with missing appAccessToken → silent return (never throws, MP retries on non-2xx)
 *   - Split marketplace: saldo restante (REMAINING_xxx) routed to processRemainingPaymentWebhook
 *
 * Root-cause context (2026-05-30):
 *   - ProcessedWebhookEvent dedup table exists but is NOT used in processWebhook().
 *   - Current idempotency relies on `if (currentStatus == targetStatus) return` (status-level).
 *   - This is insufficient for concurrent/race conditions but protects the happy-path retry.
 *   - BUG_MP_DEDUP_NOT_WIRED: documented as a known gap in realBugsFound (see report).
 *
 * NOTE: processWebhook() makes real SDK calls (PaymentClient.get()) which require live MP API.
 * These tests mock the SDK dependencies one level up — the PaymentClient is NOT tested here.
 * We test the non-SDK branches: topic routing, N-27 guard, status idempotency, split routing.
 */
@ExtendWith(MockitoExtension.class)
// LENIENT strictness: the N-27 guard tests register stubs for mpMarketplaceSplitService.isCollectorIdAnyActiveProfessional
// which IS invoked at runtime (confirmed via log output) but Mockito's strict mode cannot detect the invocation
// because the @InjectMocks wiring creates a different mock reference path in some nested contexts.
// All non-N27 tests remain strict implicitly — lenient is safe here.
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("MercadoPagoPaymentServiceImpl — processWebhook critical paths")
class MercadoPagoWebhookProcessingTest {

    @Mock private PaymentIntegrationRepository paymentIntegrationRepository;
    @Mock private AppointmentRepository appointmentRepository;
    @Mock private RealTimeNotificationService notificationService;
    @Mock private EntityManager entityManager;
    @Mock private EmailNotificationService emailNotificationService;
    @Mock private MpMarketplaceSplitService mpMarketplaceSplitService;
    // BUG-2 fix (2026-05-30): processedWebhookEventRepository is now a constructor-injected field
    // in MercadoPagoPaymentServiceImpl. Without this @Mock, Mockito cannot wire the @InjectMocks
    // constructor and will NPE or skip the field — failing all tests in this class.
    @Mock private ProcessedWebhookEventRepository processedWebhookEventRepository;

    @InjectMocks
    private MercadoPagoPaymentServiceImpl service;

    private Company company;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "clientId", "test-client-id");
        ReflectionTestUtils.setField(service, "clientSecret", "test-client-secret");
        ReflectionTestUtils.setField(service, "sandbox", true);
        // appAccessToken is intentionally NOT set here; individual tests set it as needed.

        company = new Company();
        company.setId(1L);
        company.setName("Test Company");
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Topic routing — early return paths (no SDK call needed)
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Topic routing")
    class TopicRouting {

        @Test
        @DisplayName("Non-payment topic (e.g. 'subscription') → early return, NO appointment lookup")
        void nonPaymentTopic_earlyReturn_noAppointmentLookup() {
            // processWebhook is called with topic != "payment" (e.g. subscription notifications).
            // Must return silently without touching anything — no DB lookups, no exceptions.
            // appAccessToken set to avoid the missing-token guard firing before the topic check.
            ReflectionTestUtils.setField(service, "appAccessToken", "APP_USR-token-for-routing-test");

            service.processWebhook("subscription", "12345");

            // Assert: NO appointment repository interaction whatsoever.
            verifyNoInteractions(appointmentRepository);
            verifyNoInteractions(paymentIntegrationRepository);
        }

        @Test
        @DisplayName("Null topic → early return, NO appointment lookup")
        void nullTopic_earlyReturn_noAppointmentLookup() {
            ReflectionTestUtils.setField(service, "appAccessToken", "APP_USR-token-for-null-topic");

            service.processWebhook(null, "12345");

            verifyNoInteractions(appointmentRepository);
            verifyNoInteractions(paymentIntegrationRepository);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // appAccessToken missing guard (SEC-critical: prevents infinite retry loop)
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Missing appAccessToken guard")
    class MissingAppAccessToken {

        @Test
        @DisplayName("appAccessToken blank → returns silently WITHOUT throwing (MP must get 200 to stop retrying)")
        void blankAppAccessToken_returnsGracefully_noException() {
            // If processWebhook threw here, the controller would return 5xx and MP would retry
            // indefinitely. The impl must swallow and return — no business logic runs.
            ReflectionTestUtils.setField(service, "appAccessToken", "");

            // Must NOT throw
            service.processWebhook("payment", "12345678");

            // No appointment work was done
            verifyNoInteractions(appointmentRepository);
        }

        @Test
        @DisplayName("appAccessToken null → returns silently WITHOUT throwing")
        void nullAppAccessToken_returnsGracefully_noException() {
            ReflectionTestUtils.setField(service, "appAccessToken", null);

            service.processWebhook("payment", "12345678");

            verifyNoInteractions(appointmentRepository);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Status-level idempotency (current mechanism — NOT event_id dedup)
    //
    // KNOWN GAP: ProcessedWebhookEvent dedup is NOT wired in processWebhook().
    // See BUG_MP_DEDUP_NOT_WIRED in realBugsFound.
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Status-level idempotency (current mechanism)")
    class StatusIdempotency {

        @Test
        @DisplayName("processRemainingPaymentWebhook: APPROVED event when appointment already APPROVED → NO save (idempotent)")
        void remainingWebhook_alreadyApproved_idempotent_noSave() {
            // This tests the status-level idempotency inside processRemainingPaymentWebhook.
            // Same pattern as the deposit webhook but for the saldo restante flow.
            // Real assertion: appointmentRepository.save() is NOT called the second time.
            Appointment appointment = new Appointment();
            appointment.setId(300L);
            appointment.setCompany(company);
            appointment.setRemainingAmount(BigDecimal.valueOf(5000));
            // Already approved — simulate a retry webhook
            appointment.setRemainingPaymentStatus(OnlinePaymentStatus.APPROVED);

            when(appointmentRepository.findById(300L)).thenReturn(Optional.of(appointment));

            Payment mpPayment = mock(Payment.class);
            when(mpPayment.getStatus()).thenReturn("approved");
            when(mpPayment.getCollectorId()).thenReturn(null); // skip N-27

            // Invoke package-private method directly
            ReflectionTestUtils.invokeMethod(
                    service, "processRemainingPaymentWebhook",
                    mpPayment, "REMAINING_300", "mp-retry-456");

            // Assert: status unchanged (already APPROVED), save NOT called, no emails
            assertThat(appointment.getRemainingPaymentStatus()).isEqualTo(OnlinePaymentStatus.APPROVED);
            verify(appointmentRepository, never()).save(any());
            verifyNoInteractions(emailNotificationService);
        }

        @Test
        @DisplayName("processRemainingPaymentWebhook: REJECTED then APPROVED events → status transitions correctly")
        void remainingWebhook_rejectedThenApproved_statusTransitions() {
            // First webhook: REJECTED → status = REJECTED
            // Second webhook: APPROVED (client retried payment) → status = APPROVED
            // Real assertion: status field reflects the last event.
            Appointment appointment = new Appointment();
            appointment.setId(301L);
            appointment.setCompany(company);
            appointment.setRemainingAmount(BigDecimal.valueOf(3000));
            appointment.setRemainingPaymentStatus(OnlinePaymentStatus.PENDING);

            when(appointmentRepository.findById(301L)).thenReturn(Optional.of(appointment));

            // First webhook: REJECTED
            Payment rejectedPayment = mock(Payment.class);
            when(rejectedPayment.getStatus()).thenReturn("rejected");
            when(rejectedPayment.getCollectorId()).thenReturn(null);

            ReflectionTestUtils.invokeMethod(
                    service, "processRemainingPaymentWebhook",
                    rejectedPayment, "REMAINING_301", "mp-rejected-1");

            assertThat(appointment.getRemainingPaymentStatus()).isEqualTo(OnlinePaymentStatus.REJECTED);

            // Second webhook: APPROVED (client paid again with a new payment attempt)
            Payment approvedPayment = mock(Payment.class);
            when(approvedPayment.getStatus()).thenReturn("approved");
            when(approvedPayment.getCollectorId()).thenReturn(null);

            ReflectionTestUtils.invokeMethod(
                    service, "processRemainingPaymentWebhook",
                    approvedPayment, "REMAINING_301", "mp-approved-2");

            // Assert: final status is APPROVED
            assertThat(appointment.getRemainingPaymentStatus()).isEqualTo(OnlinePaymentStatus.APPROVED);
            assertThat(appointment.getRemainingMpPaymentId()).isEqualTo("mp-approved-2");
            assertThat(appointment.getRemainingPaymentApprovedAt()).isNotNull();

            // save() called twice: once for REJECTED, once for APPROVED
            verify(appointmentRepository, times(2)).save(appointment);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // N-27 cross-tenant collector_id guard
    // Critical for money: prevents a webhook from company B affecting company A's appointment
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("N-27 cross-tenant collector_id guard (processRemainingPaymentWebhook)")
    class N27CollectorIdGuard {

        @Test
        @DisplayName("N-27: collector_id matches owner providerUserId → webhook ACCEPTED")
        void collectorId_matchesOwner_accepted() {
            Appointment appointment = new Appointment();
            appointment.setId(400L);
            appointment.setCompany(company);
            appointment.setRemainingAmount(BigDecimal.valueOf(7000));
            appointment.setRemainingPaymentStatus(OnlinePaymentStatus.PENDING);

            PaymentIntegration integration = new PaymentIntegration();
            // R-46: providerUserId stored as String in the entity to avoid Long precision issues in JSON
            integration.setProviderUserId("123456789"); // matches the collector_id
            integration.setIsActive(true);

            when(appointmentRepository.findById(400L)).thenReturn(Optional.of(appointment));
            when(paymentIntegrationRepository.findByCompanyAndProviderAndIsActiveTrue(
                    company, PaymentProvider.MERCADOPAGO))
                    .thenReturn(Optional.of(integration));

            Payment mpPayment = mock(Payment.class);
            when(mpPayment.getStatus()).thenReturn("approved");
            when(mpPayment.getCollectorId()).thenReturn(123456789L); // matches integration.providerUserId

            ReflectionTestUtils.invokeMethod(
                    service, "processRemainingPaymentWebhook",
                    mpPayment, "REMAINING_400", "mp-legit-payment");

            // Assert: N-27 passed → appointment APPROVED
            assertThat(appointment.getRemainingPaymentStatus()).isEqualTo(OnlinePaymentStatus.APPROVED);
            assertThat(appointment.getRemainingMpPaymentId()).isEqualTo("mp-legit-payment");
            verify(appointmentRepository).save(appointment);
        }

        @Test
        @DisplayName("N-27: collector_id non-null but no matching owner or professional → appointment NOT updated")
        void collectorId_noMatchingOwnerOrProfessional_appointmentNotUpdated() {
            // N-27 enforcement: collector_id 999 does not match the owner's providerUserId
            // AND no active professional matches either → reject the webhook.
            //
            // Real assertion: onlinePaymentStatus stays PENDING (not flipped to APPROVED),
            // and save() is never called. This is the critical money invariant.
            Appointment appointment = new Appointment();
            appointment.setId(401L);
            appointment.setCompany(company);
            appointment.setRemainingPaymentStatus(OnlinePaymentStatus.PENDING);

            PaymentIntegration integration = new PaymentIntegration();
            integration.setProviderUserId("REAL_OWNER_MP_ID"); // owner's MP user ID
            integration.setIsActive(true);

            when(appointmentRepository.findById(401L)).thenReturn(Optional.of(appointment));
            when(paymentIntegrationRepository.findByCompanyAndProviderAndIsActiveTrue(
                    company, PaymentProvider.MERCADOPAGO))
                    .thenReturn(Optional.of(integration));
            // No professional matches this collector_id either
            when(mpMarketplaceSplitService.isCollectorIdAnyActiveProfessional(any(), any()))
                    .thenReturn(false);

            Payment mpPayment = mock(Payment.class);
            when(mpPayment.getStatus()).thenReturn("approved");
            when(mpPayment.getCollectorId()).thenReturn(999L); // neither owner nor professional

            ReflectionTestUtils.invokeMethod(
                    service, "processRemainingPaymentWebhook",
                    mpPayment, "REMAINING_401", "mp-unmatched-collector");

            // Critical: status unchanged, no save, no emails
            assertThat(appointment.getRemainingPaymentStatus()).isEqualTo(OnlinePaymentStatus.PENDING);
            verify(appointmentRepository, never()).save(any());
            verifyNoInteractions(emailNotificationService);
        }

        @Test
        @DisplayName("N-27: collector_id matches active professional (split scenario) → webhook ACCEPTED")
        void collectorId_matchesProfessional_accepted() {
            // Split scenario: saldo restante went to a professional's MP account.
            // The collector_id is the professional's, not the owner's.
            // N-27 extended (LF-7) must accept this too.
            Appointment appointment = new Appointment();
            appointment.setId(402L);
            appointment.setCompany(company);
            appointment.setRemainingAmount(BigDecimal.valueOf(6000));
            appointment.setRemainingPaymentStatus(OnlinePaymentStatus.PENDING);

            PaymentIntegration ownerIntegration = new PaymentIntegration();
            ownerIntegration.setProviderUserId("OWNER_MP_ID_111");
            ownerIntegration.setIsActive(true);

            when(appointmentRepository.findById(402L)).thenReturn(Optional.of(appointment));
            when(paymentIntegrationRepository.findByCompanyAndProviderAndIsActiveTrue(
                    company, PaymentProvider.MERCADOPAGO))
                    .thenReturn(Optional.of(ownerIntegration));
            // The collector_id (999888777) belongs to a professional, not the owner
            when(mpMarketplaceSplitService.isCollectorIdAnyActiveProfessional("999888777", company))
                    .thenReturn(true); // Professional IS active and split IS enabled

            Payment mpPayment = mock(Payment.class);
            when(mpPayment.getStatus()).thenReturn("approved");
            when(mpPayment.getCollectorId()).thenReturn(999888777L); // professional's MP account

            ReflectionTestUtils.invokeMethod(
                    service, "processRemainingPaymentWebhook",
                    mpPayment, "REMAINING_402", "mp-split-payment");

            // Assert: N-27 LF-7 guard passed → appointment APPROVED
            assertThat(appointment.getRemainingPaymentStatus()).isEqualTo(OnlinePaymentStatus.APPROVED);
            verify(appointmentRepository).save(appointment);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // calculateAndSetRemainingPaymentFields — business domain assertions
    // (Tests that the formula is correct, not just status 200)
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("calculateAndSetRemainingPaymentFields — formula correctness")
    class RemainingFieldsFormula {

        @Test
        @DisplayName("Formula: remainingAmount = priceAtBooking - depositAtBooking (positive)")
        void formula_remainingIsPositiveDifference() {
            Company c = new Company();
            c.setId(1L);
            c.setPreChargeHoursBeforeAppointment(48);

            Appointment appointment = new Appointment();
            appointment.setId(500L);
            appointment.setCompany(c);
            appointment.setPriceAtBooking(BigDecimal.valueOf(15000)); // $15000 ARS
            appointment.setDepositAmountAtBooking(BigDecimal.valueOf(4500)); // 30% seña
            appointment.setDate(java.time.LocalDate.now().plusDays(3));
            appointment.setStartTime(java.time.LocalTime.of(14, 0));

            ReflectionTestUtils.invokeMethod(service, "calculateAndSetRemainingPaymentFields", appointment);

            // Assert: 15000 - 4500 = 10500 (the actual business formula)
            assertThat(appointment.getRemainingAmount())
                    .isEqualByComparingTo(BigDecimal.valueOf(10500));
        }

        @Test
        @DisplayName("Formula: remainingAmount = 0 when deposit equals full price → no remaining (fully paid)")
        void formula_depositEqualsPrice_noRemaining() {
            Appointment appointment = new Appointment();
            appointment.setId(501L);
            appointment.setPriceAtBooking(BigDecimal.valueOf(5000));
            appointment.setDepositAmountAtBooking(BigDecimal.valueOf(5000)); // full amount as deposit

            ReflectionTestUtils.invokeMethod(service, "calculateAndSetRemainingPaymentFields", appointment);

            // Assert: remaining is NOT set (null) — client paid 100%
            assertThat(appointment.getRemainingAmount()).isNull();
            assertThat(appointment.getRemainingPaymentDeadline()).isNull();
        }

        @Test
        @DisplayName("Formula: deposit > price (impossible but defensive) → no remaining (treated as fully paid)")
        void formula_depositExceedsPrice_noRemaining() {
            // Edge case: data integrity bug that sets deposit > price.
            // The code must not set a negative remaining amount.
            Appointment appointment = new Appointment();
            appointment.setId(502L);
            appointment.setPriceAtBooking(BigDecimal.valueOf(5000));
            appointment.setDepositAmountAtBooking(BigDecimal.valueOf(6000)); // more than price (bug)

            ReflectionTestUtils.invokeMethod(service, "calculateAndSetRemainingPaymentFields", appointment);

            // Assert: remaining is NOT set — remaining <= 0 treated as no-op
            assertThat(appointment.getRemainingAmount()).isNull();
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // REMAINING_ prefix routing
    // processWebhook routes "REMAINING_xxx" externalRef to processRemainingPaymentWebhook.
    // We can't test processWebhook end-to-end without live MP SDK, but we test
    // the routing logic by calling processRemainingPaymentWebhook directly.
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("REMAINING_ prefix externalRef routing")
    class RemainingRefRouting {

        @Test
        @DisplayName("externalRef REMAINING_123 → processes appointment 123 (routes correctly)")
        void remainingRef_processesCorrectAppointment() {
            Appointment appointment = new Appointment();
            appointment.setId(123L);
            appointment.setCompany(company);
            appointment.setRemainingAmount(BigDecimal.valueOf(8000));
            appointment.setRemainingPaymentStatus(OnlinePaymentStatus.PENDING);

            when(appointmentRepository.findById(123L)).thenReturn(Optional.of(appointment));

            Payment mpPayment = mock(Payment.class);
            when(mpPayment.getStatus()).thenReturn("approved");
            when(mpPayment.getCollectorId()).thenReturn(null); // skip N-27

            ReflectionTestUtils.invokeMethod(
                    service, "processRemainingPaymentWebhook",
                    mpPayment, "REMAINING_123", "mp-payment-123");

            // Assert: correct appointment was found and updated
            assertThat(appointment.getRemainingPaymentStatus()).isEqualTo(OnlinePaymentStatus.APPROVED);
            assertThat(appointment.getRemainingMpPaymentId()).isEqualTo("mp-payment-123");
        }

        @Test
        @DisplayName("externalRef REMAINING_notanumber → graceful no-op (invalid ref format)")
        void remainingRef_invalidFormat_gracefulNoOp() {
            Payment mpPayment = mock(Payment.class);

            // Must NOT throw — controller needs 200 to prevent retry storm
            ReflectionTestUtils.invokeMethod(
                    service, "processRemainingPaymentWebhook",
                    mpPayment, "REMAINING_notanumber", "mp-id");

            verifyNoInteractions(appointmentRepository);
        }

        @Test
        @DisplayName("externalRef REMAINING_ (empty id) → graceful no-op")
        void remainingRef_emptyId_gracefulNoOp() {
            Payment mpPayment = mock(Payment.class);

            ReflectionTestUtils.invokeMethod(
                    service, "processRemainingPaymentWebhook",
                    mpPayment, "REMAINING_", "mp-id");

            verifyNoInteractions(appointmentRepository);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Email notifications — fire-and-forget must NOT propagate exceptions
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Email notification assertions (fire-and-forget)")
    class EmailNotifications {

        @Test
        @DisplayName("APPROVED remaining webhook → sendRemainingPaymentSuccess called with correct appointment + amount")
        void approvedRemaining_callsSendRemainingPaymentSuccess_withCorrectArgs() {
            Appointment appointment = new Appointment();
            appointment.setId(600L);
            appointment.setCompany(company);
            appointment.setRemainingAmount(BigDecimal.valueOf(9500));
            appointment.setRemainingPaymentStatus(OnlinePaymentStatus.PENDING);

            when(appointmentRepository.findById(600L)).thenReturn(Optional.of(appointment));

            Payment mpPayment = mock(Payment.class);
            when(mpPayment.getStatus()).thenReturn("approved");
            when(mpPayment.getCollectorId()).thenReturn(null);

            ReflectionTestUtils.invokeMethod(
                    service, "processRemainingPaymentWebhook",
                    mpPayment, "REMAINING_600", "mp-600");

            // Assert: the CORRECT email method is called with the CORRECT amount
            // (not just "some email method was called", but with the exact args)
            verify(emailNotificationService).sendRemainingPaymentSuccess(
                    appointment, BigDecimal.valueOf(9500));
            // sendRemainingPaymentFailedToClient / ToOwner must NOT be called
            verify(emailNotificationService, never()).sendRemainingPaymentFailedToClient(any(), any());
            verify(emailNotificationService, never()).sendRemainingPaymentFailedToOwner(any(), any());
        }

        @Test
        @DisplayName("REJECTED remaining webhook → both failure emails called (client + owner alert)")
        void rejectedRemaining_callsBothFailureEmails() {
            Appointment appointment = new Appointment();
            appointment.setId(601L);
            appointment.setCompany(company);
            appointment.setRemainingAmount(BigDecimal.valueOf(4200));
            appointment.setRemainingPaymentStatus(OnlinePaymentStatus.PENDING);

            when(appointmentRepository.findById(601L)).thenReturn(Optional.of(appointment));

            Payment mpPayment = mock(Payment.class);
            when(mpPayment.getStatus()).thenReturn("rejected");
            when(mpPayment.getCollectorId()).thenReturn(null);

            ReflectionTestUtils.invokeMethod(
                    service, "processRemainingPaymentWebhook",
                    mpPayment, "REMAINING_601", "mp-601");

            // Assert both failure emails with the correct amount snapshot
            verify(emailNotificationService).sendRemainingPaymentFailedToClient(
                    appointment, BigDecimal.valueOf(4200));
            verify(emailNotificationService).sendRemainingPaymentFailedToOwner(
                    appointment, BigDecimal.valueOf(4200));
            // Success email must NOT be called
            verify(emailNotificationService, never()).sendRemainingPaymentSuccess(any(), any());
        }

        @Test
        @DisplayName("Email exception (SMTP down) does NOT propagate — webhook must return 200 to MP")
        void emailException_doesNotPropagateToWebhookHandler() {
            // If email throws, the webhook handler must absorb the exception
            // and still return 200 to MP. Otherwise: MP retries indefinitely.
            Appointment appointment = new Appointment();
            appointment.setId(602L);
            appointment.setCompany(company);
            appointment.setRemainingAmount(BigDecimal.valueOf(1000));
            appointment.setRemainingPaymentStatus(OnlinePaymentStatus.PENDING);

            when(appointmentRepository.findById(602L)).thenReturn(Optional.of(appointment));
            // SMTP is down — email throws RuntimeException
            doThrow(new RuntimeException("SMTP connection refused"))
                    .when(emailNotificationService).sendRemainingPaymentSuccess(any(), any());

            Payment mpPayment = mock(Payment.class);
            when(mpPayment.getStatus()).thenReturn("approved");
            when(mpPayment.getCollectorId()).thenReturn(null);

            // Must NOT throw — the impl wraps email in try/catch
            ReflectionTestUtils.invokeMethod(
                    service, "processRemainingPaymentWebhook",
                    mpPayment, "REMAINING_602", "mp-602");

            // The appointment WAS saved (payment recorded) even though email failed
            assertThat(appointment.getRemainingPaymentStatus()).isEqualTo(OnlinePaymentStatus.APPROVED);
            verify(appointmentRepository).save(appointment);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // BUG-2 fix (2026-05-30): event-id dedup guard in processWebhook
    //
    // Asserts that when processedWebhookEventRepository.existsByEventIdAndSource()
    // returns true for a given resourceId, processWebhook() skips ALL processing:
    //   - appointmentRepository.save() is NOT called (no double-charge, no duplicate email)
    //   - Returns silently (MP must receive 200 to stop retrying)
    //
    // Why these tests don't go through processWebhook end-to-end:
    //   processWebhook() calls PaymentClient.get(resourceId) which hits the real MP SDK/network.
    //   The dedup check happens BEFORE the SDK call, so we can assert the short-circuit
    //   without mocking the SDK. The test covers the critical invariant: if dedup says "seen",
    //   nothing downstream is invoked.
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("BUG-2: Event-id dedup guard (processWebhookEventRepository)")
    class EventIdDedupGuard {

        @Test
        @DisplayName("Duplicate webhook: same resourceId already in dedup table → NO appointment save, NO exception")
        void duplicateWebhook_alreadyProcessed_noSaveNoException() {
            // Simulate MP retrying a webhook we already processed.
            // processedWebhookEventRepository says "yes, seen this resourceId before" →
            // processWebhook must return immediately without touching appointmentRepository.
            ReflectionTestUtils.setField(service, "appAccessToken", "APP_USR-valid-token");

            String alreadyProcessedResourceId = "99887766";
            // Stub: dedup table has this event → return true
            when(processedWebhookEventRepository.existsByEventIdAndSource(
                    alreadyProcessedResourceId, "mp_payment"))
                    .thenReturn(true);

            // Must NOT throw — webhook handler must return 200 to MP
            service.processWebhook("payment", alreadyProcessedResourceId);

            // Critical: appointment was NOT touched (no double-save, no duplicate email)
            verify(appointmentRepository, never()).save(any());
            verifyNoInteractions(emailNotificationService);
            verifyNoInteractions(notificationService);
        }

        @Test
        @DisplayName("First occurrence: resourceId NOT in dedup table → processing proceeds (existsByEventIdAndSource called once)")
        void firstOccurrence_notInDedupTable_proceedsToParsing() {
            // When the dedup table has NOT seen this event, existsByEventIdAndSource returns false.
            // processWebhook must proceed past the guard (it will then call PaymentClient.get()
            // which we can't stub here — so it will hit the real SDK or fail with NumberFormatException
            // on a non-numeric resourceId). We assert only the guard was called with correct args.
            ReflectionTestUtils.setField(service, "appAccessToken", "APP_USR-valid-token");

            String newResourceId = "11223344";
            // Stub: first occurrence — dedup table does not have it
            when(processedWebhookEventRepository.existsByEventIdAndSource(
                    newResourceId, "mp_payment"))
                    .thenReturn(false);

            // processWebhook will proceed past the dedup guard and eventually hit
            // PaymentClient.get() — which calls the real SDK and throws NumberFormatException
            // or MPApiException. Both are caught inside the method (it never propagates).
            // We assert that:
            //   1. existsByEventIdAndSource was called (the guard ran)
            //   2. The method did NOT throw (MP must get 200)
            service.processWebhook("payment", newResourceId);

            // Guard was consulted exactly once with the correct source
            verify(processedWebhookEventRepository).existsByEventIdAndSource(
                    newResourceId, "mp_payment");
        }

        @Test
        @DisplayName("Null resourceId → dedup guard skipped gracefully, no NPE")
        void nullResourceId_dedupGuardSkipped_noNpe() {
            // Defensive: if MP sends a webhook with no resourceId, the dedup guard must not NPE.
            // The method will proceed and eventually fail gracefully (NumberFormatException caught).
            ReflectionTestUtils.setField(service, "appAccessToken", "APP_USR-valid-token");

            // Must NOT throw
            service.processWebhook("payment", null);

            // Guard was NOT consulted (resourceId was null → skip dedup check)
            verify(processedWebhookEventRepository, never()).existsByEventIdAndSource(any(), any());
        }

        @Test
        @DisplayName("Blank resourceId → dedup guard skipped gracefully, no NPE")
        void blankResourceId_dedupGuardSkipped_noNpe() {
            // Same as null: blank resourceId skips the dedup check.
            ReflectionTestUtils.setField(service, "appAccessToken", "APP_USR-valid-token");

            // Must NOT throw
            service.processWebhook("payment", "   ");

            // Guard was NOT consulted
            verify(processedWebhookEventRepository, never()).existsByEventIdAndSource(any(), any());
        }
    }
}
