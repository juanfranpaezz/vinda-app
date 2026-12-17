package com.vinda.vinda.controller.owner;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.config.FeatureFlagConfig;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.owner.CancelBillingRequestDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import com.vinda.vinda.model.enums.SubscriptionStatus;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.service.MpPreapprovalService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.service.mp.MpPreapprovalResponse;
import com.vinda.vinda.utils.SecurityUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for Fase E self-service billing endpoints in OwnerBillingController.
 *
 * Test 1 (change-plan happy path) relies on the 501 MVP contract — expected to fail
 * when V1.1 implements real plan changes. Update this test at that time.
 *
 * Q-O3=C (2026-05-22): SUPERVISOR tiene los mismos accesos que OWNER para consulta
 * de billing. Tests incluyen acceso SUPERVISOR a endpoints de billing críticos.
 *
 * Tests use standaloneSetup to avoid loading full Spring context — consistent with
 * AppointmentControllerTest and other controller unit tests in this project.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("OwnerBillingController — Fase E self-service endpoints")
class OwnerBillingControllerTest {

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock private UserAccountService userAccountService;
    @Mock private UserCompanyContextService userCompanyContextService;
    @Mock private CompanyRepository companyRepository;
    @Mock private SecurityUtils securityUtils;
    @Mock private FeatureFlagConfig featureFlagConfig;
    // B04 (2026-04-21): MP preapproval service for payment-first reactivation.
    @Mock private MpPreapprovalService mpPreapprovalService;

    @InjectMocks private OwnerBillingController controller;

    private UserAccount ownerAccount;
    private Company company;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        ownerAccount = new UserAccount();
        ownerAccount.setId(1L);
        ownerAccount.setRole(com.vinda.vinda.model.enums.AccountRole.USER); // refactor 2026-04-27: USER global; OWNER intra-empresa via assignment

        company = Company.builder()
                .id(10L)
                .owner(ownerAccount)
                .subscriptionPlan(SubscriptionPlan.ESENCIAL)
                .subscriptionStatus(SubscriptionStatus.TRIAL)
                .trialEndsAt(LocalDateTime.now().plusDays(20))
                .subscriptionStartedAt(LocalDateTime.now().minusDays(10))
                .build();
    }

    // ---- HELPERS: wire the resolve-company chain ----

    private void givenAuthenticatedOwnerWithCompany(Company c) {
        when(securityUtils.getCurrentUserId()).thenReturn(ownerAccount.getId());
        when(userAccountService.findById(ownerAccount.getId())).thenReturn(ownerAccount);
        when(userCompanyContextService.getCompaniesByRole(ownerAccount, UserRole.OWNER))
                .thenReturn(List.of(c));
    }

    /**
     * Q-O3=C: SUPERVISOR path — getCompaniesByRole(OWNER) returns empty,
     * fallback hits getCompaniesByRole(SUPERVISOR) which returns the company.
     * This mirrors the exact logic in OwnerBillingController.resolveOwnerCompany().
     */
    private UserAccount supervisorAccount;

    private void givenAuthenticatedSupervisorWithCompany(Company c) {
        supervisorAccount = new UserAccount();
        supervisorAccount.setId(99L);
        supervisorAccount.setRole(com.vinda.vinda.model.enums.AccountRole.USER);

        when(securityUtils.getCurrentUserId()).thenReturn(supervisorAccount.getId());
        when(userAccountService.findById(supervisorAccount.getId())).thenReturn(supervisorAccount);
        // OWNER list empty → triggers SUPERVISOR fallback in resolveOwnerCompany()
        when(userCompanyContextService.getCompaniesByRole(supervisorAccount, UserRole.OWNER))
                .thenReturn(Collections.emptyList());
        when(userCompanyContextService.getCompaniesByRole(supervisorAccount, UserRole.SUPERVISOR))
                .thenReturn(List.of(c));
    }

    // ==================== change-plan ====================

    @Test
    @DisplayName("POST /change-plan — MVP V1 always returns 501 with descriptive message")
    void changePlan_mvpV1_returns501() throws Exception {
        givenAuthenticatedOwnerWithCompany(company);

        mockMvc.perform(post("/api/owner/billing/change-plan")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetPlan\":\"ASISTENTE\"}"))
                .andExpect(status().isNotImplemented());
    }

    // ==================== cancel ====================

    @Test
    @DisplayName("POST /cancel — TRIAL company → status set to CANCELLED, returns 200 with updated DTO")
    void cancel_trialCompany_setsStatusCancelled() throws Exception {
        givenAuthenticatedOwnerWithCompany(company);
        when(companyRepository.save(any(Company.class))).thenAnswer(inv -> inv.getArgument(0));

        CancelBillingRequestDTO body = new CancelBillingRequestDTO("Ya no lo necesito");

        mockMvc.perform(post("/api/owner/billing/cancel")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.plan").value("ESENCIAL"));

        verify(companyRepository, times(1)).save(company);
    }

    @Test
    @DisplayName("POST /cancel — already CANCELLED company → idempotent no-op, returns 200")
    void cancel_alreadyCancelled_idempotentReturns200() throws Exception {
        // Cancelling an already-cancelled subscription must not blow up —
        // double-click or retry after network error should not cause a 409.
        // PENTEST-B09 (2026-04-21): idempotent path returns early WITHOUT calling save(),
        // so no repository stub is needed here — stubbing would be flagged as unnecessary.
        company.setSubscriptionStatus(SubscriptionStatus.CANCELLED);
        givenAuthenticatedOwnerWithCompany(company);

        mockMvc.perform(post("/api/owner/billing/cancel")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    // ==================== reactivate ====================

    /**
     * B04 (2026-04-21): reactivate uses {@code findByIdForUpdate} to pessimistic-lock the
     * company row inside the controller transaction. Tests must stub this lookup so the
     * controller does not throw EntityNotFound. Separate method keeps the stub concise.
     */
    private void givenLockedCompany(Company c) {
        when(companyRepository.findByIdForUpdate(c.getId())).thenReturn(Optional.of(c));
    }

    @Test
    @DisplayName("POST /reactivate — B04 happy path: SUSPENDED + flag ON + card → PENDING_PAYMENT + preapproval")
    void reactivate_suspendedFlagOnCardPresent_returnsPendingPayment() throws Exception {
        // B04 replaces the previous "flag ON + hasCard -> ACTIVE immediately" behaviour with
        // a payment-first flow: PENDING_PAYMENT + real MP preapproval + wait for webhook.
        // See PENTEST-B04 HIGH finding that motivated this change.
        company.setSubscriptionStatus(SubscriptionStatus.SUSPENDED);
        company.setPaymentMethodToken("mp-token-abc123");
        company.setTrialEndsAt(LocalDateTime.now().minusDays(1)); // past trial

        givenAuthenticatedOwnerWithCompany(company);
        givenLockedCompany(company);
        when(featureFlagConfig.isAutoChargeEnabled()).thenReturn(true);
        when(companyRepository.save(any(Company.class))).thenAnswer(inv -> inv.getArgument(0));
        when(mpPreapprovalService.createPreapproval(eq(company.getId()), eq("mp-token-abc123"), anyString()))
                .thenReturn(new MpPreapprovalResponse("mp-preapproval-xyz", "pending", null));

        mockMvc.perform(post("/api/owner/billing/reactivate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.action").value("payment_initiated"))
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.redirectPath").doesNotExist());

        // Must call MP preapproval exactly once — no retries on happy path.
        verify(mpPreapprovalService, times(1))
                .createPreapproval(eq(company.getId()), eq("mp-token-abc123"), anyString());
    }

    @Test
    @DisplayName("POST /reactivate — B04 double-click: already PENDING_PAYMENT returns same response, no new preapproval")
    void reactivate_alreadyPendingPayment_idempotent() throws Exception {
        // Second click while MP POST /preapproval is in flight. Without the idempotency guard,
        // we would create a second preapproval (MP server-side dedup catches it via
        // X-Idempotency-Key, but we short-circuit here to avoid the round-trip).
        company.setSubscriptionStatus(SubscriptionStatus.PENDING_PAYMENT);
        company.setPendingReactivationAt(LocalDateTime.now().minusMinutes(1));
        company.setPaymentMethodToken("mp-token-abc123");

        givenAuthenticatedOwnerWithCompany(company);
        givenLockedCompany(company);

        mockMvc.perform(post("/api/owner/billing/reactivate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.action").value("payment_initiated"))
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"));

        // CRITICAL: idempotent branch must NOT create a second MP preapproval, even if all
        // other conditions (flag ON, card present) are true. This is the core double-click guard.
        verify(mpPreapprovalService, never()).createPreapproval(anyLong(), anyString(), anyString());
        verify(companyRepository, never()).save(any());
    }

    @Test
    @DisplayName("POST /reactivate — B04 flag-OFF preserved: SUSPENDED + flag OFF → card_capture_required, status unchanged")
    void reactivate_suspendedFlagOff_returnsCardCaptureRequired() throws Exception {
        // B04 preserves the flag=OFF path unchanged: still returns card_capture_required,
        // no state mutation, no MP call. This is the dormant (pre-monotributo) path.
        company.setSubscriptionStatus(SubscriptionStatus.SUSPENDED);

        givenAuthenticatedOwnerWithCompany(company);
        givenLockedCompany(company);
        when(featureFlagConfig.isAutoChargeEnabled()).thenReturn(false);

        mockMvc.perform(post("/api/owner/billing/reactivate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.action").value("card_capture_required"))
                .andExpect(jsonPath("$.redirectPath").value("/owner/billing/card"))
                .andExpect(jsonPath("$.status").value("SUSPENDED"));

        // No mutation when card capture is required — company state must not change.
        verify(companyRepository, never()).save(any());
        verify(mpPreapprovalService, never()).createPreapproval(anyLong(), anyString(), anyString());
    }

    @Test
    @DisplayName("POST /reactivate — TRIAL company (not suspended) → 409 CONFLICT")
    void reactivate_fromTrialStatus_returns409() throws Exception {
        // TRIAL is not in REACTIVATABLE_STATUSES — owner is trying to "reactivate"
        // an account that's already running. Return 409 so the frontend can show a
        // meaningful error instead of silently resetting the subscription clock.
        company.setSubscriptionStatus(SubscriptionStatus.TRIAL);

        givenAuthenticatedOwnerWithCompany(company);
        givenLockedCompany(company);

        mockMvc.perform(post("/api/owner/billing/reactivate"))
                .andExpect(status().isConflict());

        verify(companyRepository, never()).save(any());
    }

    // =========================================================================
    // Q-O3=C (2026-05-22): SUPERVISOR access tests — billing endpoints
    // =========================================================================

    @Test
    @DisplayName("Q-O3=C: POST /cancel — SUPERVISOR válido → 200 (mismos permisos que OWNER)")
    void cancel_supervisorRole_returns200() throws Exception {
        // SUPERVISOR cancels subscription — should get same 200 as OWNER.
        // resolveOwnerCompany() fallback: OWNER empty → SUPERVISOR present → OK.
        givenAuthenticatedSupervisorWithCompany(company);
        when(companyRepository.save(any(Company.class))).thenAnswer(inv -> inv.getArgument(0));

        CancelBillingRequestDTO body = new CancelBillingRequestDTO("Supervisor cancelando");

        mockMvc.perform(post("/api/owner/billing/cancel")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    @DisplayName("Q-O3=C: POST /change-plan — SUPERVISOR válido → 501 MVP (misma respuesta que OWNER)")
    void changePlan_supervisorRole_returns501() throws Exception {
        givenAuthenticatedSupervisorWithCompany(company);

        mockMvc.perform(post("/api/owner/billing/change-plan")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetPlan\":\"ASISTENTE\"}"))
                .andExpect(status().isNotImplemented());
    }
}
