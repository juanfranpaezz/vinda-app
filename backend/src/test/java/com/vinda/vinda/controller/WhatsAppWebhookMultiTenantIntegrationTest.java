package com.vinda.vinda.controller;

import com.vinda.vinda.model.dto.ai.AIChatResponseDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.AuthProvider;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import com.vinda.vinda.model.enums.SubscriptionStatus;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.service.VindaAIService;
import com.vinda.vinda.service.WhatsAppMessageService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * P0 Multi-tenant isolation test for the WhatsApp webhook endpoint.
 *
 * Proves that two Company tenants with distinct wabaPhoneNumberIds are
 * correctly isolated: concurrent POSTs targeting each WABA number MUST
 * invoke VindaAIService.chat() with the correct companyId for that tenant
 * — no swap, no cross-tenant leak.
 *
 * Architecture under test (real, not mocked):
 *   WhatsAppWebhookController → WhatsAppRoutingService
 *     → CompanyRepository.findByWabaPhoneNumberIdAndIsActiveTrue()
 *     → returns RoutingResult(companyId, sessionKey)
 *   → VindaAIService.chat(companyId, sessionKey, text) [MockBean — captures args]
 *
 * Why NOT @MockBean WhatsAppRoutingService?
 *   We need to exercise the REAL routing path through the DB to prove that
 *   tenant isolation is enforced by the persistence layer, not just by mocks.
 *   WhatsAppRoutingService is intentionally left out of @MockBean so that the
 *   real bean resolves company IDs from the seeded H2 rows.
 *
 * Why @TestInstance(PER_CLASS) + @BeforeAll (non-static)?
 *   @BeforeAll must access @Autowired CompanyRepository — not possible with
 *   static methods (default PER_METHOD lifecycle). PER_CLASS allows @Autowired
 *   in @BeforeAll. Seed runs ONCE before any test; H2 CREATE-DROP is per-context,
 *   so the rows are visible to all tests in this class.
 *
 * Why NOT @Transactional on seed?
 *   If @BeforeAll were @Transactional, the transaction would commit only AFTER
 *   the method returns — Spring's test transaction management for @BeforeAll
 *   with PER_CLASS wraps the same TX across tests, which is NOT what we want
 *   (we need committed rows before the controller's async thread reads them
 *   in a separate transaction). Calling save() without @Transactional here
 *   triggers Spring Data's default per-save auto-commit.
 *
 * @since 2026-04-23 (P0 multi-tenant audit W22)
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "whatsapp.app.secret=multitenant-test-secret-2023",
        "whatsapp.verify.token=multitenant-test-verify-token",
        // demoMode=false: routing MUST hit the DB; no fallback to demo company.
        // This is the production-equivalent setting — unknown WABA → null → discard.
        "whatsapp.demo.mode=false",
        "whatsapp.demo.company.id=0"
})
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@DisplayName("WhatsApp Webhook — P0 Multi-Tenant Isolation Tests")
class WhatsAppWebhookMultiTenantIntegrationTest {

    private static final String WEBHOOK_URL = "/api/whatsapp/webhook";
    private static final String APP_SECRET = "multitenant-test-secret-2023";

    // Tenant A — Gym company
    private static final String WABA_ID_TENANT_A = "waba-tenant-gym-001";
    private static final String SENDER_PHONE_A = "5491111111111";
    private static final String MESSAGE_TEXT_A = "Hola, quiero reservar una clase de spinning";

    // Tenant B — Nutritionist company
    private static final String WABA_ID_TENANT_B = "waba-tenant-nutri-002";
    private static final String SENDER_PHONE_B = "5492222222222";
    private static final String MESSAGE_TEXT_B = "Necesito turno con la nutricionista";

    // These will be populated after seeding — IDs assigned by H2 auto-increment
    private Long companyIdA;
    private Long companyIdB;

    /**
     * Max seconds to wait for both CompletableFuture.runAsync() workers to finish.
     * Services are mocked so they complete near-instantly; 5s provides headroom
     * for concurrency scheduling overhead in CI environments.
     */
    private static final long ASYNC_AWAIT_SECONDS = 5L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CompanyRepository companyRepository;

    @Autowired
    private UserAccountRepository userAccountRepository;

    @MockBean
    private VindaAIService vindaAIService;

    @MockBean
    private WhatsAppMessageService whatsAppMessageService;

    /**
     * Seeds two real Company rows with distinct wabaPhoneNumberIds.
     *
     * Run ONCE before all tests (PER_CLASS lifecycle).
     * No @Transactional — save() auto-commits each row so the async webhook
     * processing thread can read them in its own transaction.
     *
     * Company.owner is @JoinColumn(nullable=false, unique=true), so each company
     * requires a DISTINCT UserAccount as owner. We create two minimal owner accounts.
     * These owners are NOT the subject under test — they satisfy the DB constraint.
     * The isolation test focuses exclusively on WABA ID → companyId routing.
     */
    @BeforeAll
    void seedTwoTenants() {
        // Create distinct owner UserAccounts per company.
        // Company.owner_id is unique — two companies CANNOT share the same owner.
        // emails must be unique in user_accounts; use test-specific values to avoid
        // collisions if H2 context is shared across test classes in the same JVM run.
        UserAccount ownerA = UserAccount.builder()
                .email("mt-owner-a-gym@vinda-test.internal")
                .authProvider(AuthProvider.EMAIL)
                .role(com.vinda.vinda.model.enums.AccountRole.USER)
                .build();

        UserAccount ownerB = UserAccount.builder()
                .email("mt-owner-b-nutri@vinda-test.internal")
                .authProvider(AuthProvider.EMAIL)
                .role(com.vinda.vinda.model.enums.AccountRole.USER)
                .build();

        UserAccount savedOwnerA = userAccountRepository.save(ownerA);
        UserAccount savedOwnerB = userAccountRepository.save(ownerB);

        Company tenantA = Company.builder()
                .name("MT-Test-Gym-Tenant-A")
                .owner(savedOwnerA)
                .isActive(true)
                .wabaPhoneNumberId(WABA_ID_TENANT_A)
                .subscriptionPlan(SubscriptionPlan.ESENCIAL)
                .subscriptionStatus(SubscriptionStatus.TRIAL)
                .build();

        Company tenantB = Company.builder()
                .name("MT-Test-Nutri-Tenant-B")
                .owner(savedOwnerB)
                .isActive(true)
                .wabaPhoneNumberId(WABA_ID_TENANT_B)
                .subscriptionPlan(SubscriptionPlan.ESENCIAL)
                .subscriptionStatus(SubscriptionStatus.TRIAL)
                .build();

        // save() uses Spring Data's SimpleJpaRepository which wraps each call
        // in a new transaction and commits immediately — rows are visible to the
        // webhook controller's async thread before any test assertion runs.
        Company savedA = companyRepository.save(tenantA);
        Company savedB = companyRepository.save(tenantB);

        companyIdA = savedA.getId();
        companyIdB = savedB.getId();
    }

    /**
     * Reset mock interaction history between tests.
     *
     * @MockBean instances in @SpringBootTest are shared across all tests in the class
     * (same Spring context). Without reset(), calls recorded in MT-1 (which DOES call
     * vindaAIService for companyIdA and companyIdB) would still be visible in MT-2,
     * causing MT-2's `never()` assertions to fail spuriously.
     *
     * reset() clears: recorded invocations + configured stubs.
     * Stubs are re-configured per-test in the test method body.
     */
    @BeforeEach
    void resetMocks() {
        reset(vindaAIService, whatsAppMessageService);
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // MT-1: Concurrent POSTs → each companyId routed correctly (no swap, no leak)
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("MT-1: Concurrent POST for 2 WABA IDs → AI called with correct companyId per tenant")
    void concurrentPosts_twoTenants_aiCalledWithCorrectCompanyIdPerTenant() throws Exception {
        // Build payloads targeting each tenant's distinct WABA phone number ID
        String msgIdA = "mt-msg-tenant-a-" + System.nanoTime();
        String msgIdB = "mt-msg-tenant-b-" + System.nanoTime();

        String payloadA = buildTextPayload(msgIdA, SENDER_PHONE_A, WABA_ID_TENANT_A, MESSAGE_TEXT_A);
        String payloadB = buildTextPayload(msgIdB, SENDER_PHONE_B, WABA_ID_TENANT_B, MESSAGE_TEXT_B);

        String sigA = "sha256=" + computeHmacSha256(APP_SECRET, payloadA);
        String sigB = "sha256=" + computeHmacSha256(APP_SECRET, payloadB);

        // Stub AI responses per tenant — distinct content to verify no cross-tenant response mix
        AIChatResponseDTO responseA = AIChatResponseDTO.builder()
                .response("Respuesta para el gym")
                .sessionId("wa:" + SENDER_PHONE_A)
                .toolsUsed(List.of())
                .build();
        AIChatResponseDTO responseB = AIChatResponseDTO.builder()
                .response("Respuesta para la nutricionista")
                .sessionId("wa:" + SENDER_PHONE_B)
                .toolsUsed(List.of())
                .build();

        when(vindaAIService.chat(eq(companyIdA), anyString(), anyString())).thenReturn(responseA);
        when(vindaAIService.chat(eq(companyIdB), anyString(), anyString())).thenReturn(responseB);

        // Launch both HTTP POSTs concurrently — CompletableFuture.allOf() ensures
        // they are submitted to threads simultaneously, simulating real concurrent traffic
        CompletableFuture<Void> postA = CompletableFuture.runAsync(() -> {
            try {
                mockMvc.perform(post(WEBHOOK_URL)
                                .header("X-Hub-Signature-256", sigA)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(payloadA))
                        .andExpect(status().isOk())
                        .andExpect(content().string("EVENT_RECEIVED"));
            } catch (Exception e) {
                throw new RuntimeException("POST for tenant A failed", e);
            }
        });

        CompletableFuture<Void> postB = CompletableFuture.runAsync(() -> {
            try {
                mockMvc.perform(post(WEBHOOK_URL)
                                .header("X-Hub-Signature-256", sigB)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(payloadB))
                        .andExpect(status().isOk())
                        .andExpect(content().string("EVENT_RECEIVED"));
            } catch (Exception e) {
                throw new RuntimeException("POST for tenant B failed", e);
            }
        });

        // Wait for both HTTP requests to complete (controller returns 200 synchronously,
        // then spawns async processing). HTTP done ≠ async processing done.
        CompletableFuture.allOf(postA, postB).get(10, TimeUnit.SECONDS);

        // Now wait for the async CompletableFuture.runAsync() workers inside the controller
        // to finish processing both messages before asserting on mock interactions
        await().atMost(ASYNC_AWAIT_SECONDS, TimeUnit.SECONDS).untilAsserted(() -> {
            // Both AI calls must have completed
            verify(vindaAIService, times(2)).chat(anyLong(), anyString(), anyString());
        });

        // Capture ALL companyId arguments passed to VindaAIService.chat()
        ArgumentCaptor<Long> companyIdCaptor = ArgumentCaptor.forClass(Long.class);
        ArgumentCaptor<String> sessionKeyCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> messageCaptor = ArgumentCaptor.forClass(String.class);
        verify(vindaAIService, times(2)).chat(
                companyIdCaptor.capture(),
                sessionKeyCaptor.capture(),
                messageCaptor.capture()
        );

        List<Long> capturedCompanyIds = companyIdCaptor.getAllValues();
        List<String> capturedMessages = messageCaptor.getAllValues();

        // CORE ASSERTION: prove no cross-tenant routing swap.
        // Each message text must be paired with its correct companyId.
        // We find which invocation carried MESSAGE_TEXT_A and assert its companyId = companyIdA.
        int indexA = capturedMessages.indexOf(MESSAGE_TEXT_A);
        int indexB = capturedMessages.indexOf(MESSAGE_TEXT_B);

        assertThat(indexA)
                .as("MESSAGE_TEXT_A must have been passed to VindaAIService")
                .isGreaterThanOrEqualTo(0);
        assertThat(indexB)
                .as("MESSAGE_TEXT_B must have been passed to VindaAIService")
                .isGreaterThanOrEqualTo(0);

        // The companyId paired with tenant A's message must be companyIdA (not B's)
        assertThat(capturedCompanyIds.get(indexA))
                .as("Tenant A message must route to companyId=%d, not companyId=%d (cross-tenant swap!)",
                        companyIdA, companyIdB)
                .isEqualTo(companyIdA);

        // The companyId paired with tenant B's message must be companyIdB (not A's)
        assertThat(capturedCompanyIds.get(indexB))
                .as("Tenant B message must route to companyId=%d, not companyId=%d (cross-tenant swap!)",
                        companyIdB, companyIdA)
                .isEqualTo(companyIdB);
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // MT-2: Message to unknown WABA ID → discarded (no AI call, 200 to Meta)
    //       Sanity guard: ensures a third phantom tenant gets no routing at all
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("MT-2: Message to unknown WABA ID (no DB row) → 200 to Meta + 0 AI calls (discard, not swap)")
    void unknownWabaId_demoModeFalse_noAiCall_200ToMeta() throws Exception {
        // A WABA ID not mapped to any Company in the H2 test DB
        String unknownWabaId = "waba-unknown-phantom-999";
        String unknownMsgId = "mt-msg-unknown-" + System.nanoTime();
        String payload = buildTextPayload(unknownMsgId, "5493333333333", unknownWabaId, "Hola soy fantasma");
        String sig = "sha256=" + computeHmacSha256(APP_SECRET, payload);

        mockMvc.perform(post(WEBHOOK_URL)
                        .header("X-Hub-Signature-256", sig)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                // 200 to Meta: prevents retries even for unmapped tenants
                .andExpect(content().string("EVENT_RECEIVED"));

        // Wait for the async CompletableFuture.runAsync() window to close.
        // We cannot use Awaitility `during()` here because `verifyNoInteractions()` is a
        // point-in-time assertion — `during()` would re-evaluate it tick by tick and fail
        // if any OTHER test's async work was still completing. Instead, use a fixed poll delay
        // to give the controller's async thread time to finish, then assert once.
        await().pollDelay(2, TimeUnit.SECONDS)
                .atMost(3, TimeUnit.SECONDS)
                .untilAsserted(() -> {
                    // After the poll delay, confirm the mock had zero interactions.
                    // verifyNoInteractions() covers ALL companyIds — not just A, B, and 0.
                    // This is stronger than never().chat(specificId) and survives mock resets.
                    verifyNoInteractions(vindaAIService);
                    verifyNoInteractions(whatsAppMessageService);
                });
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // Helpers
    // ─────────────────────────────────────────────────────────────────────────────

    /**
     * Builds a Meta-format text message webhook payload.
     * phone_number_id in metadata is the key for multi-tenant routing.
     */
    private String buildTextPayload(String messageId, String from, String phoneNumberId, String text) {
        return """
                {
                  "object": "whatsapp_business_account",
                  "entry": [{
                    "id": "MT-TEST-WABA-ACCOUNT-ID",
                    "changes": [{
                      "value": {
                        "messaging_product": "whatsapp",
                        "metadata": {
                          "display_phone_number": "15550099999",
                          "phone_number_id": "%s"
                        },
                        "contacts": [{
                          "profile": { "name": "MT Test User" },
                          "wa_id": "%s"
                        }],
                        "messages": [{
                          "id": "%s",
                          "from": "%s",
                          "timestamp": "1713820800",
                          "type": "text",
                          "text": { "body": "%s" }
                        }]
                      },
                      "field": "messages"
                    }]
                  }]
                }
                """.formatted(phoneNumberId, from, messageId, from, text);
    }

    /**
     * Computes HMAC-SHA256 using the identical algorithm to WhatsAppWebhookController.isSignatureValid().
     * Both use HmacSHA256 over UTF-8 bytes with HexFormat.of() hex encoding.
     */
    private String computeHmacSha256(String secret, String payload) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        SecretKeySpec secretKey = new SecretKeySpec(
                secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        mac.init(secretKey);
        byte[] digest = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(digest);
    }
}
