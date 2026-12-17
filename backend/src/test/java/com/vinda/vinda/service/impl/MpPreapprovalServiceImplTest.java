package com.vinda.vinda.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.config.FeatureFlagConfig;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProcessedWebhookEvent;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import com.vinda.vinda.model.enums.SubscriptionStatus;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.ProcessedWebhookEventRepository;
import com.vinda.vinda.service.EmailNotificationService;
import com.vinda.vinda.service.mp.MpCardTokenClient;
import com.vinda.vinda.service.mp.MpPreapprovalClient;
import com.vinda.vinda.service.mp.MpPreapprovalResponse;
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
import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Unit tests for MpPreapprovalServiceImpl.
 *
 * Critical invariant: createPreapproval() MUST return null and MUST NOT call any
 * MP API when vinda.billing.auto-charge.enabled=false. This ensures billing stays
 * dormant (no external HTTP calls, no charges) until CEO flips the flag.
 *
 * B04 (2026-04-21) added: payment-first reactivation + webhook event-id dedup.
 * Tests cover flag-gate, webhook dedup same/different id, PENDING_PAYMENT -> ACTIVE
 * transition + email fire, and CANCELLED revert on rejected action.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("MpPreapprovalServiceImpl — SaaS billing")
class MpPreapprovalServiceImplTest {

    @Mock private CompanyRepository companyRepository;
    @Mock private FeatureFlagConfig featureFlagConfig;
    // Service depends on the card-token client for pre-persist validation (B03 fix). Not
    // exercised here but required for @InjectMocks constructor satisfaction.
    @Mock private MpCardTokenClient mpCardTokenClient;
    @Mock private MpPreapprovalClient mpPreapprovalClient;
    @Mock private ProcessedWebhookEventRepository processedWebhookEventRepository;
    @Mock private EmailNotificationService emailNotificationService;
    @Mock private ObjectMapper objectMapper;

    @InjectMocks
    private MpPreapprovalServiceImpl service;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "vindaMpAccessToken", "");
        ReflectionTestUtils.setField(service, "vindaWebhookSecret", "");
        ReflectionTestUtils.setField(service, "publicWebBaseUrl", "https://vinda.app");
    }

    private Company buildCompany(Long id, SubscriptionStatus status) {
        UserAccount owner = new UserAccount();
        owner.setId(id + 100);
        owner.setEmail("owner" + id + "@example.com");
        return Company.builder()
                .id(id)
                .owner(owner)
                .subscriptionPlan(SubscriptionPlan.ASISTENTE)
                .subscriptionStatus(status)
                .subscriptionStartedAt(LocalDateTime.now().minusDays(10))
                .build();
    }

    @Nested
    @DisplayName("createPreapproval — feature flag OFF")
    class CreatePreapprovalFlagDisabled {

        @Test
        @DisplayName("returns null immediately when auto-charge flag is false (legacy signature)")
        void createPreapproval_flagDisabled_returnsNull() {
            when(featureFlagConfig.isAutoChargeEnabled()).thenReturn(false);

            String result = service.createPreapproval(42L);

            // Must return null and never touch CompanyRepository or any MP API.
            assertThat(result).isNull();
            verify(companyRepository, never()).findById(anyLong());
            verify(mpPreapprovalClient, never()).create(anyString(), anyString(), anyString(),
                    any(), anyString(), anyString(), anyString(), anyString());
        }

        @Test
        @DisplayName("B04 overload also returns null when flag OFF — never calls MP client")
        void createPreapprovalOverload_flagDisabled_returnsNull() {
            when(featureFlagConfig.isAutoChargeEnabled()).thenReturn(false);

            MpPreapprovalResponse result = service.createPreapproval(42L, "card-token", "idem-key");

            assertThat(result).isNull();
            verify(mpPreapprovalClient, never()).create(anyString(), anyString(), anyString(),
                    any(), anyString(), anyString(), anyString(), anyString());
        }
    }

    @Nested
    @DisplayName("createPreapproval — B04 happy path (flag ON)")
    class CreatePreapprovalFlagEnabled {

        @Test
        @DisplayName("persists mpPreapprovalId after MP confirms; does NOT flip subscriptionStatus")
        void createPreapproval_flagOn_persistsPreapprovalId() {
            when(featureFlagConfig.isAutoChargeEnabled()).thenReturn(true);
            ReflectionTestUtils.setField(service, "vindaMpAccessToken", "TEST_ACCESS_TOKEN");
            Company company = buildCompany(1L, SubscriptionStatus.SUSPENDED);
            when(companyRepository.findById(1L)).thenReturn(Optional.of(company));
            when(mpPreapprovalClient.create(eq("card-token"), eq("owner1@example.com"), anyString(),
                    eq(new BigDecimal("29900")), anyString(), eq("company-1"), eq("idem-key"),
                    eq("TEST_ACCESS_TOKEN")))
                    .thenReturn(new MpPreapprovalResponse("mp-preapproval-xyz", "pending", null));

            MpPreapprovalResponse result = service.createPreapproval(1L, "card-token", "idem-key");

            assertThat(result).isNotNull();
            assertThat(result.id()).isEqualTo("mp-preapproval-xyz");
            // Service persists mpPreapprovalId on success — this is what webhooks use to reverse-lookup.
            assertThat(company.getMpPreapprovalId()).isEqualTo("mp-preapproval-xyz");
            // B04 contract: service must NOT flip subscriptionStatus. The caller (reactivate endpoint)
            // owns the PENDING_PAYMENT transition inside its own @Transactional + row lock.
            assertThat(company.getSubscriptionStatus()).isEqualTo(SubscriptionStatus.SUSPENDED);
            verify(companyRepository, times(1)).save(company);
        }

        @Test
        @DisplayName("rejects blank cardTokenId with IllegalArgumentException")
        void createPreapproval_blankToken_throws() {
            when(featureFlagConfig.isAutoChargeEnabled()).thenReturn(true);

            try {
                service.createPreapproval(1L, "  ", "idem-key");
            } catch (IllegalArgumentException e) {
                assertThat(e.getMessage()).contains("cardTokenId");
                return;
            }
            throw new AssertionError("Expected IllegalArgumentException for blank cardTokenId");
        }

        @Test
        @DisplayName("rejects blank idempotencyKey with IllegalArgumentException")
        void createPreapproval_blankIdempotencyKey_throws() {
            when(featureFlagConfig.isAutoChargeEnabled()).thenReturn(true);

            try {
                service.createPreapproval(1L, "card-token", "");
            } catch (IllegalArgumentException e) {
                assertThat(e.getMessage()).contains("idempotencyKey");
                return;
            }
            throw new AssertionError("Expected IllegalArgumentException for blank idempotencyKey");
        }
    }

    @Nested
    @DisplayName("handleWebhook — V3 BLOCK fixes (flag-gate, authorized invariants, amount-check)")
    class HandleWebhookV3Fixes {

        private static final String VALID_SECRET = "v3-test-secret";

        @BeforeEach
        void setup() {
            ReflectionTestUtils.setField(service, "vindaWebhookSecret", VALID_SECRET);
        }

        @Test
        @DisplayName("V3-14: handleWebhook returns early when feature flag is OFF — no signature check, no state change")
        void handleWebhook_flagOff_returnsImmediately() throws Exception {
            // Flag OFF must short-circuit the entire webhook handler. MP must receive 200 (caller
            // returns ResponseEntity.ok()) so MP does not enter retry storm.
            when(featureFlagConfig.isAutoChargeEnabled()).thenReturn(false);

            // We pass garbage payload + signature — they must never be inspected.
            service.handleWebhook("{\"id\":\"evt-ff\",\"action\":\"authorized\"}", "ts=0,v1=bad");

            // Nothing downstream should have been called.
            verify(objectMapper, never()).readTree(anyString());
            verify(processedWebhookEventRepository, never()).existsByEventIdAndSource(anyString(), anyString());
            verify(companyRepository, never()).findByMpPreapprovalId(anyString());
            verify(emailNotificationService, never()).sendSubscriptionActivated(any());
        }

        @Test
        @DisplayName("V3-14: authorized + current=ACTIVE is NO-OP — state not changed, no email fired")
        void handleWebhook_authorizedCurrentActive_noOp() throws Exception {
            ReflectionTestUtils.setField(service, "vindaMpAccessToken", "test-token");
            when(featureFlagConfig.isAutoChargeEnabled()).thenReturn(true);

            String payload = "{\"id\":\"evt-active\",\"action\":\"authorized\",\"data\":{\"id\":\"mp-pa-active\"}}";
            String sig = buildValidSignature(payload, VALID_SECRET);

            when(objectMapper.readTree(payload)).thenReturn(new ObjectMapper().readTree(payload));
            when(processedWebhookEventRepository.existsByEventIdAndSource("evt-active", "mp_preapproval"))
                    .thenReturn(false);
            Company company = buildCompany(10L, SubscriptionStatus.ACTIVE); // Already ACTIVE
            when(companyRepository.findByMpPreapprovalId("mp-pa-active")).thenReturn(Optional.of(company));
            when(companyRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(company));

            service.handleWebhook(payload, sig);

            // Status must remain ACTIVE — no state flip, no double activation.
            assertThat(company.getSubscriptionStatus()).isEqualTo(SubscriptionStatus.ACTIVE);
            verify(companyRepository, never()).save(company);
            verify(emailNotificationService, never()).sendSubscriptionActivated(any());
            // Dedup row still recorded so MP retries are short-circuited.
            verify(processedWebhookEventRepository, times(1)).save(any(ProcessedWebhookEvent.class));
        }

        @Test
        @DisplayName("V3-14: authorized + current=SUSPENDED is NO-OP — invariant blocks non-PENDING_PAYMENT transition")
        void handleWebhook_authorizedCurrentSuspended_noOp() throws Exception {
            ReflectionTestUtils.setField(service, "vindaMpAccessToken", "test-token");
            when(featureFlagConfig.isAutoChargeEnabled()).thenReturn(true);

            String payload = "{\"id\":\"evt-susp\",\"action\":\"authorized\",\"data\":{\"id\":\"mp-pa-susp\"}}";
            String sig = buildValidSignature(payload, VALID_SECRET);

            when(objectMapper.readTree(payload)).thenReturn(new ObjectMapper().readTree(payload));
            when(processedWebhookEventRepository.existsByEventIdAndSource("evt-susp", "mp_preapproval"))
                    .thenReturn(false);
            Company company = buildCompany(11L, SubscriptionStatus.SUSPENDED);
            when(companyRepository.findByMpPreapprovalId("mp-pa-susp")).thenReturn(Optional.of(company));
            when(companyRepository.findByIdForUpdate(11L)).thenReturn(Optional.of(company));

            service.handleWebhook(payload, sig);

            // V3-14: SUSPENDED must NOT flip to ACTIVE — only PENDING_PAYMENT is allowed.
            assertThat(company.getSubscriptionStatus()).isEqualTo(SubscriptionStatus.SUSPENDED);
            verify(companyRepository, never()).save(company);
            verify(emailNotificationService, never()).sendSubscriptionActivated(any());
        }

        @Test
        @DisplayName("V3-01: authorized + amount-mismatch is NO-OP — company stays PENDING_PAYMENT")
        void handleWebhook_authorizedAmountMismatch_noOp() throws Exception {
            ReflectionTestUtils.setField(service, "vindaMpAccessToken", "test-token");
            when(featureFlagConfig.isAutoChargeEnabled()).thenReturn(true);

            String payload = "{\"id\":\"evt-tamper\",\"action\":\"authorized\",\"data\":{\"id\":\"mp-pa-tamper\"}}";
            String sig = buildValidSignature(payload, VALID_SECRET);

            when(objectMapper.readTree(payload)).thenReturn(new ObjectMapper().readTree(payload));
            when(processedWebhookEventRepository.existsByEventIdAndSource("evt-tamper", "mp_preapproval"))
                    .thenReturn(false);
            // Company on ASISTENTE plan (expected = 29900 ARS).
            Company company = buildCompany(12L, SubscriptionStatus.PENDING_PAYMENT);
            when(companyRepository.findByMpPreapprovalId("mp-pa-tamper")).thenReturn(Optional.of(company));
            when(companyRepository.findByIdForUpdate(12L)).thenReturn(Optional.of(company));

            // MP reports a tampered amount: 9900 instead of expected 29900.
            when(mpPreapprovalClient.fetchTransactionAmount("mp-pa-tamper", "test-token"))
                    .thenReturn(Optional.of(new java.math.BigDecimal("9900")));

            service.handleWebhook(payload, sig);

            // V3-01: amount mismatch → NO transition. Company stays PENDING_PAYMENT for operator review.
            assertThat(company.getSubscriptionStatus()).isEqualTo(SubscriptionStatus.PENDING_PAYMENT);
            verify(companyRepository, never()).save(company);
            verify(emailNotificationService, never()).sendSubscriptionActivated(any());
        }

        private String buildValidSignature(String payload, String secret) throws Exception {
            long ts = System.currentTimeMillis() / 1000L;
            String manifest = "ts:" + ts + ";" + payload;
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(
                    secret.getBytes(java.nio.charset.StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] hash = mac.doFinal(manifest.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            String hex = java.util.HexFormat.of().formatHex(hash);
            return "ts=" + ts + ",v1=" + hex;
        }
    }

    @Nested
    @DisplayName("handleWebhook — B04 dedup + routing")
    class HandleWebhookB04 {

        private static final String VALID_SECRET = "test-webhook-secret";

        @BeforeEach
        void webhookSetup() {
            ReflectionTestUtils.setField(service, "vindaWebhookSecret", VALID_SECRET);
            // V3-14: flag must be ON so these tests exercise the full webhook routing path.
            // Tests in HandleWebhookV3Fixes cover the flag-OFF early-return separately.
            when(featureFlagConfig.isAutoChargeEnabled()).thenReturn(true);
        }

        @Test
        @DisplayName("dedup — same event id on second delivery is a no-op")
        void handleWebhook_sameEventId_dedups() throws Exception {
            // We bypass signature verification by stubbing the ObjectMapper path later; this
            // test is focused on the dedup short-circuit, which runs AFTER signature check.
            // To exercise dedup without full HMAC wiring, we craft a signature manually.
            String payload = "{\"id\":\"evt-1\",\"action\":\"authorized\",\"data\":{\"id\":\"mp-preapproval-xyz\"}}";
            String signatureHeader = buildValidSignature(payload, VALID_SECRET);

            // First delivery: not seen before.
            when(processedWebhookEventRepository.existsByEventIdAndSource("evt-1", "mp_preapproval"))
                    .thenReturn(true); // already processed — dedup path

            when(objectMapper.readTree(payload)).thenReturn(new ObjectMapper().readTree(payload));

            service.handleWebhook(payload, signatureHeader);

            // Dedup short-circuit: must NOT look up company, must NOT save anything.
            verify(companyRepository, never()).findByMpPreapprovalId(anyString());
            verify(companyRepository, never()).findByIdForUpdate(anyLong());
            verify(emailNotificationService, never()).sendSubscriptionActivated(any());
        }

        @Test
        @DisplayName("authorized action: PENDING_PAYMENT -> ACTIVE + sendSubscriptionActivated")
        void handleWebhook_authorizedAction_transitionsToActive() throws Exception {
            String payload = "{\"id\":\"evt-2\",\"action\":\"authorized\",\"data\":{\"id\":\"mp-pa-2\"}}";
            String signatureHeader = buildValidSignature(payload, VALID_SECRET);

            // V3-01: amount verification requires access token and a matching MP response.
            ReflectionTestUtils.setField(service, "vindaMpAccessToken", "test-token-b04");

            when(objectMapper.readTree(payload)).thenReturn(new ObjectMapper().readTree(payload));
            when(processedWebhookEventRepository.existsByEventIdAndSource("evt-2", "mp_preapproval"))
                    .thenReturn(false);
            Company company = buildCompany(7L, SubscriptionStatus.PENDING_PAYMENT);
            company.setPendingReactivationAt(LocalDateTime.now().minusMinutes(5));
            when(companyRepository.findByMpPreapprovalId("mp-pa-2")).thenReturn(Optional.of(company));
            when(companyRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(company));
            // V3-01: MP confirms correct amount for ASISTENTE plan (29900 ARS).
            when(mpPreapprovalClient.fetchTransactionAmount("mp-pa-2", "test-token-b04"))
                    .thenReturn(Optional.of(new java.math.BigDecimal("29900")));

            service.handleWebhook(payload, signatureHeader);

            // State flip happens after row lock; email fires fire-and-forget.
            assertThat(company.getSubscriptionStatus()).isEqualTo(SubscriptionStatus.ACTIVE);
            assertThat(company.getPendingReactivationAt()).isNull();
            verify(companyRepository, times(1)).save(company);
            verify(emailNotificationService, times(1)).sendSubscriptionActivated(company);
            // Dedup row recorded so MP retries are short-circuited.
            verify(processedWebhookEventRepository, times(1)).save(any(ProcessedWebhookEvent.class));
        }

        @Test
        @DisplayName("cancelled action: PENDING_PAYMENT -> CANCELLED (no activation email)")
        void handleWebhook_cancelledAction_revertsToCancelled() throws Exception {
            String payload = "{\"id\":\"evt-3\",\"action\":\"cancelled\",\"data\":{\"id\":\"mp-pa-3\"}}";
            String signatureHeader = buildValidSignature(payload, VALID_SECRET);

            when(objectMapper.readTree(payload)).thenReturn(new ObjectMapper().readTree(payload));
            when(processedWebhookEventRepository.existsByEventIdAndSource("evt-3", "mp_preapproval"))
                    .thenReturn(false);
            Company company = buildCompany(8L, SubscriptionStatus.PENDING_PAYMENT);
            when(companyRepository.findByMpPreapprovalId("mp-pa-3")).thenReturn(Optional.of(company));
            when(companyRepository.findByIdForUpdate(8L)).thenReturn(Optional.of(company));

            service.handleWebhook(payload, signatureHeader);

            assertThat(company.getSubscriptionStatus()).isEqualTo(SubscriptionStatus.CANCELLED);
            assertThat(company.getPendingReactivationAt()).isNull();
            verify(emailNotificationService, never()).sendSubscriptionActivated(any());
        }

        // ---- helper: produce a signature header that passes the 5-min replay window ----
        private String buildValidSignature(String payload, String secret) throws Exception {
            long ts = System.currentTimeMillis() / 1000L;
            String manifest = "ts:" + ts + ";" + payload;
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(
                    secret.getBytes(java.nio.charset.StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] hash = mac.doFinal(manifest.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            String hex = java.util.HexFormat.of().formatHex(hash);
            return "ts=" + ts + ",v1=" + hex;
        }
    }
}
