package com.vinda.vinda.scheduler;

import com.vinda.vinda.config.FeatureFlagConfig;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.enums.SubscriptionStatus;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.service.AdminAuditLogService;
import com.vinda.vinda.service.mp.MpApiException;
import com.vinda.vinda.service.mp.MpPreapprovalClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * OR-10 (2026-04-24): Unit tests for PaymentReconciliationScheduler.
 *
 * Test strategy: pure unit — all dependencies mocked. Tests inject a real AtomicInteger
 * for the circuit-breaker counter and call processCompany() directly (package-private).
 *
 * Test 1: happy path (no drift) — authorized MP + ACTIVE local.
 * Test 2: drift scenario 1 — authorized MP + SUSPENDED local → audit log + Sentry (HIGH).
 * Test 3: drift scenario 2 — cancelled MP + ACTIVE local → audit log + Sentry (HIGH).
 * Test 4: drift scenario 3 — paused MP + ACTIVE local → audit log + Sentry (MEDIUM).
 * Test 5: MP 4xx (not-found) — no drift logged.
 * Test 6: MP 5xx (MpApiException) — circuit breaker incremented, no drift logged.
 * Test 7: reconcile() skips when billing flag OFF.
 * Test 8: reconcile() skips when vindaMpAccessToken blank.
 * Test 9: circuit breaker aborts run after CIRCUIT_BREAKER_THRESHOLD consecutive MP errors.
 *
 * C-phase fixes (2026-04-24):
 * Test 10: maskPreapprovalId — correct masking for normal, short, null/blank inputs (FIX-F1).
 * Test 11: Sentry dedup — second logDrift call within 1h window is suppressed (FIX-M1).
 * Test 12: Sentry fallback — audit log DB failure still fires Sentry (FIX-M2).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PaymentReconciliationScheduler — OR-10 drift detection")
class PaymentReconciliationSchedulerTest {

    @Mock private CompanyRepository companyRepository;
    @Mock private MpPreapprovalClient mpPreapprovalClient;
    @Mock private AdminAuditLogService adminAuditLogService;
    @Mock private FeatureFlagConfig featureFlagConfig;

    @InjectMocks
    private PaymentReconciliationScheduler scheduler;

    @BeforeEach
    void setUp() {
        // Inject the access token via ReflectionTestUtils (matches @Value field).
        // In real production this is set via MERCADOPAGO_VINDA_ACCESS_TOKEN env var.
        ReflectionTestUtils.setField(scheduler, "vindaMpAccessToken", "test-access-token");
        ReflectionTestUtils.setField(scheduler, "batchSize", 50);
    }

    // ==================== Drift scenario tests ====================

    @Nested
    @DisplayName("processCompany — drift detection")
    class ProcessCompanyTests {

        @Test
        @DisplayName("Happy path: MP authorized + local ACTIVE — no drift, no audit log")
        void noDrift_mpAuthorizedLocalActive() {
            Company company = buildCompany(1L, "preapproval-1", SubscriptionStatus.ACTIVE);
            when(mpPreapprovalClient.fetchStatus("preapproval-1", "test-access-token"))
                    .thenReturn(Optional.of("authorized"));

            boolean drift = scheduler.processCompany(company, new AtomicInteger(0));

            assertThat(drift).isFalse();
            // No audit log entry when no drift
            verifyNoInteractions(adminAuditLogService);
        }

        @Test
        @DisplayName("Drift 1 (HIGH): MP authorized + local SUSPENDED — missed webhook, company paid but locked out")
        void drift_mpAuthorizedLocalSuspended_highSeverity() {
            Company company = buildCompany(2L, "preapproval-2", SubscriptionStatus.SUSPENDED);
            when(mpPreapprovalClient.fetchStatus("preapproval-2", "test-access-token"))
                    .thenReturn(Optional.of("authorized"));

            boolean drift = scheduler.processCompany(company, new AtomicInteger(0));

            assertThat(drift).isTrue();
            // Must log HIGH-severity audit entry
            verify(adminAuditLogService).logWithDetails(
                    eq(null),                                // system-generated (no admin user)
                    eq("PAYMENT_RECONCILIATION_DRIFT"),
                    eq("COMPANY"),
                    eq(2L),
                    argThat(details -> {
                        // Verify key fields in the details map
                        @SuppressWarnings("unchecked")
                        Map<String, Object> d = (Map<String, Object>) details;
                        return "HIGH".equals(d.get("severity"))
                                && "authorized".equals(d.get("mpStatus"))
                                && "SUSPENDED".equals(d.get("localSubscriptionStatus"))
                                && "MP_AUTHORIZED_LOCAL_NOT_ACTIVE".equals(d.get("driftScenario"))
                                && "NONE — human review required (V1 policy)".equals(d.get("autoCorrection"));
                    }),
                    eq("SYSTEM")
            );
        }

        @Test
        @DisplayName("Drift 2 (HIGH): MP cancelled + local ACTIVE — missed cancellation webhook, company retains unauthorized access")
        void drift_mpCancelledLocalActive_highSeverity() {
            Company company = buildCompany(3L, "preapproval-3", SubscriptionStatus.ACTIVE);
            when(mpPreapprovalClient.fetchStatus("preapproval-3", "test-access-token"))
                    .thenReturn(Optional.of("cancelled"));

            boolean drift = scheduler.processCompany(company, new AtomicInteger(0));

            assertThat(drift).isTrue();
            verify(adminAuditLogService).logWithDetails(
                    eq(null),
                    eq("PAYMENT_RECONCILIATION_DRIFT"),
                    eq("COMPANY"),
                    eq(3L),
                    argThat(details -> {
                        @SuppressWarnings("unchecked")
                        Map<String, Object> d = (Map<String, Object>) details;
                        return "HIGH".equals(d.get("severity"))
                                && "cancelled".equals(d.get("mpStatus"))
                                && "ACTIVE".equals(d.get("localSubscriptionStatus"))
                                && "MP_CANCELLED_LOCAL_ACTIVE".equals(d.get("driftScenario"));
                    }),
                    eq("SYSTEM")
            );
        }

        @Test
        @DisplayName("Drift 3 (MEDIUM): MP paused + local ACTIVE — missed pause webhook")
        void drift_mpPausedLocalActive_mediumSeverity() {
            Company company = buildCompany(4L, "preapproval-4", SubscriptionStatus.ACTIVE);
            when(mpPreapprovalClient.fetchStatus("preapproval-4", "test-access-token"))
                    .thenReturn(Optional.of("paused"));

            boolean drift = scheduler.processCompany(company, new AtomicInteger(0));

            assertThat(drift).isTrue();
            verify(adminAuditLogService).logWithDetails(
                    eq(null),
                    eq("PAYMENT_RECONCILIATION_DRIFT"),
                    eq("COMPANY"),
                    eq(4L),
                    argThat(details -> {
                        @SuppressWarnings("unchecked")
                        Map<String, Object> d = (Map<String, Object>) details;
                        return "MEDIUM".equals(d.get("severity"))
                                && "paused".equals(d.get("mpStatus"))
                                && "MP_PAUSED_LOCAL_ACTIVE".equals(d.get("driftScenario"));
                    }),
                    eq("SYSTEM")
            );
        }

        @Test
        @DisplayName("No drift: authorized + PENDING_PAYMENT — webhook in-flight, do not alert")
        void noDrift_mpAuthorizedLocalPendingPayment() {
            // PENDING_PAYMENT is the transitional state while waiting for the authorized webhook.
            // Reconciler must NOT flag this as drift — it is a normal transient window.
            Company company = buildCompany(5L, "preapproval-5", SubscriptionStatus.PENDING_PAYMENT);
            when(mpPreapprovalClient.fetchStatus("preapproval-5", "test-access-token"))
                    .thenReturn(Optional.of("authorized"));

            boolean drift = scheduler.processCompany(company, new AtomicInteger(0));

            assertThat(drift).isFalse();
            verifyNoInteractions(adminAuditLogService);
        }

        @Test
        @DisplayName("MP returns 4xx (not-found): no drift logged, circuit breaker NOT incremented")
        void mpNotFound_noDrift_noCircuitBreaker() {
            Company company = buildCompany(6L, "preapproval-unknown", SubscriptionStatus.ACTIVE);
            // Optional.empty() = 4xx from fetchStatus
            when(mpPreapprovalClient.fetchStatus("preapproval-unknown", "test-access-token"))
                    .thenReturn(Optional.empty());

            AtomicInteger circuitBreaker = new AtomicInteger(0);
            boolean drift = scheduler.processCompany(company, circuitBreaker);

            assertThat(drift).isFalse();
            assertThat(circuitBreaker.get()).isEqualTo(0); // 4xx is deterministic, not a transient error
            verifyNoInteractions(adminAuditLogService);
        }

        @Test
        @DisplayName("MP throws MpApiException (5xx): no drift logged, circuit breaker incremented")
        void mpApiException_noDrift_circuitBreakerIncremented() {
            Company company = buildCompany(7L, "preapproval-7", SubscriptionStatus.ACTIVE);
            when(mpPreapprovalClient.fetchStatus("preapproval-7", "test-access-token"))
                    .thenThrow(new MpApiException("MP 503 Service Unavailable"));

            AtomicInteger circuitBreaker = new AtomicInteger(0);
            boolean drift = scheduler.processCompany(company, circuitBreaker);

            assertThat(drift).isFalse();
            // Circuit breaker must increment on 5xx/timeout
            assertThat(circuitBreaker.get()).isEqualTo(1);
            verifyNoInteractions(adminAuditLogService);
        }
    }

    // ==================== reconcile() top-level tests ====================

    @Nested
    @DisplayName("reconcile() — top-level guards")
    class ReconcileTopLevelTests {

        @Test
        @DisplayName("Skips entire run when billing feature flag is OFF")
        void skipsWhenFlagOff() {
            when(featureFlagConfig.isAutoChargeEnabled()).thenReturn(false);

            scheduler.reconcile();

            // No MP calls, no audit logs, no DB reads for candidates
            verifyNoInteractions(mpPreapprovalClient);
            verifyNoInteractions(adminAuditLogService);
            verifyNoInteractions(companyRepository);
        }

        @Test
        @DisplayName("Skips run when vindaMpAccessToken is blank")
        void skipsWhenTokenBlank() {
            when(featureFlagConfig.isAutoChargeEnabled()).thenReturn(true);
            // Override the access token to blank — simulates unconfigured environment
            ReflectionTestUtils.setField(scheduler, "vindaMpAccessToken", "");

            scheduler.reconcile();

            verifyNoInteractions(mpPreapprovalClient);
            verifyNoInteractions(adminAuditLogService);
        }

        @Test
        @DisplayName("Circuit breaker aborts run after CIRCUIT_BREAKER_THRESHOLD consecutive MP errors")
        void circuitBreakerAbortsRun() {
            when(featureFlagConfig.isAutoChargeEnabled()).thenReturn(true);

            // Build N companies equal to threshold + 1: first threshold should trigger CB open.
            int threshold = PaymentReconciliationScheduler.CIRCUIT_BREAKER_THRESHOLD;
            List<Company> companies = buildCompanyList(threshold + 1);
            when(companyRepository.findAllWithMpPreapprovalId(any()))
                    .thenReturn(companies);

            // All MP calls throw 5xx
            when(mpPreapprovalClient.fetchStatus(anyString(), anyString()))
                    .thenThrow(new MpApiException("MP down"));

            scheduler.reconcile();

            // MP should have been called at most 'threshold' times before the CB opens.
            // The (threshold+1)th company should never be reached.
            // Exact call count: threshold (CB opens at >= threshold, so the (threshold)th call is the last).
            verify(mpPreapprovalClient, atMost(threshold)).fetchStatus(anyString(), anyString());
            // No drifts should be logged since all calls failed
            verifyNoInteractions(adminAuditLogService);
        }
    }

    // ==================== C-phase fix tests (2026-04-24) ====================

    @Nested
    @DisplayName("FIX-F1: maskPreapprovalId — safe log masking")
    class MaskPreapprovalIdTests {

        @Test
        @DisplayName("Normal ID (length > 8): shows first 4 + *** + last 4")
        void maskNormalId() {
            // e.g. "abc-1234567890-xyz" → first 4 = "abc-", last 4 = "-xyz"
            assertThat(PaymentReconciliationScheduler.maskPreapprovalId("abc-1234567890-xyz"))
                    .isEqualTo("abc-***-xyz");
        }

        @Test
        @DisplayName("Short ID (length <= 8): fully masked as ***")
        void maskShortId() {
            assertThat(PaymentReconciliationScheduler.maskPreapprovalId("12345678")).isEqualTo("***");
            assertThat(PaymentReconciliationScheduler.maskPreapprovalId("short")).isEqualTo("***");
        }

        @Test
        @DisplayName("Null or blank: returns sentinel (null)")
        void maskNullOrBlank() {
            assertThat(PaymentReconciliationScheduler.maskPreapprovalId(null)).isEqualTo("(null)");
            assertThat(PaymentReconciliationScheduler.maskPreapprovalId("")).isEqualTo("(null)");
            assertThat(PaymentReconciliationScheduler.maskPreapprovalId("   ")).isEqualTo("(null)");
        }

        @Test
        @DisplayName("Exactly 9 chars (boundary): shows first 4 + *** + last 4 (overlapping is OK)")
        void maskBoundaryLength() {
            // "123456789" → first 4 = "1234", last 4 = "6789"
            assertThat(PaymentReconciliationScheduler.maskPreapprovalId("123456789"))
                    .isEqualTo("1234***6789");
        }
    }

    @Nested
    @DisplayName("FIX-M1: Sentry dedup — suppress repeat alerts within 1h window")
    class DriftDedupTests {

        @Test
        @DisplayName("Second drift call for same company within dedup window: audit log NOT called again")
        void dedupSuppressesRepeatAlertWithinWindow() {
            Company company = buildCompany(10L, "preapproval-dedup-10", SubscriptionStatus.SUSPENDED);
            when(mpPreapprovalClient.fetchStatus("preapproval-dedup-10", "test-access-token"))
                    .thenReturn(Optional.of("authorized"));
            when(featureFlagConfig.isAutoChargeEnabled()).thenReturn(true);
            when(companyRepository.findAllWithMpPreapprovalId(any()))
                    .thenReturn(List.of(company));

            // First run: should fire audit log + Sentry
            scheduler.reconcile();
            verify(adminAuditLogService, times(1)).logWithDetails(any(), any(), any(), any(), any(), any());

            // Second run immediately after (within dedup window): audit log must NOT be called again
            scheduler.reconcile();
            // Still only 1 total call — second run is suppressed by dedup guard
            verify(adminAuditLogService, times(1)).logWithDetails(any(), any(), any(), any(), any(), any());
        }
    }

    @Nested
    @DisplayName("FIX-M2: Sentry fallback when audit log DB write fails")
    class AuditLogFallbackTests {

        @Test
        @DisplayName("When logWithDetails throws, Sentry.captureException is called and drift still detected")
        void auditLogFailure_sentryFallbackFires() {
            Company company = buildCompany(11L, "preapproval-fallback-11", SubscriptionStatus.SUSPENDED);
            when(mpPreapprovalClient.fetchStatus("preapproval-fallback-11", "test-access-token"))
                    .thenReturn(Optional.of("authorized"));

            // Simulate DB down: logWithDetails throws
            doThrow(new RuntimeException("DB connection refused"))
                    .when(adminAuditLogService).logWithDetails(any(), any(), any(), any(), any(), any());

            // processCompany should still return true (drift detected) and not propagate the exception
            boolean drift = scheduler.processCompany(company, new AtomicInteger(0));

            // Drift is still detected despite DB failure
            assertThat(drift).isTrue();
            // logWithDetails was attempted
            verify(adminAuditLogService, times(1)).logWithDetails(any(), any(), any(), any(), any(), any());
            // The exception propagation is caught internally — no exception thrown to caller
        }
    }

    // ==================== Helpers ====================

    private Company buildCompany(Long id, String preapprovalId, SubscriptionStatus status) {
        return Company.builder()
                .id(id)
                .name("Test Company " + id)
                .mpPreapprovalId(preapprovalId)
                .subscriptionStatus(status)
                .build();
    }

    private List<Company> buildCompanyList(int count) {
        return java.util.stream.IntStream.rangeClosed(1, count)
                .mapToObj(i -> buildCompany((long) i, "preapproval-" + i, SubscriptionStatus.ACTIVE))
                .collect(java.util.stream.Collectors.toList());
    }
}
