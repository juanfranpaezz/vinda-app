package com.vinda.vinda.security;

import com.vinda.vinda.config.JwtUserDetails;
import com.vinda.vinda.model.enums.SubscriptionStatus;
import com.vinda.vinda.repository.UserRoleAssignmentRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Collections;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Integration tests for SuspensionGateFilter — verifies behaviour against the REAL Spring Security
 * filter chain loaded by SpringBootTest.
 *
 * Covers BV3-FULL-001 regression: unit tests (SuspensionGateFilterTest) miss filter-chain ordering
 * bugs because they populate SecurityContext manually BEFORE calling filter.doFilter(), which
 * exactly mirrors a correctly-ordered chain. Only the full SpringBootTest context can prove that
 * SuspensionGateFilter runs in the right position and reads the SecurityContext correctly.
 *
 * Fix applied (SecurityConfig.java): addFilterAfter(suspensionGateFilter, JwtAuthenticationFilter.class)
 * guarantees SuspensionGate runs AFTER JWT regardless of other filters. R-BV3-FULL-001.
 *
 * Note on SecurityContext injection: SecurityMockMvcRequestPostProcessors.authentication() sets the
 * SecurityContext before the filter chain processes the request (Spring Test infrastructure).
 * This simulates what JwtAuthenticationFilter would do after validating a real token, without
 * requiring a real JWT secret or DB user. The test validates that SuspensionGateFilter correctly
 * reads a populated SecurityContext — which is its postcondition dependency on JWT.
 *
 * Test matrix:
 *   SGI-01: request without JWT on gated path   → 401 (SuspensionGate must NOT return 403)
 *   SGI-02: valid auth + ACTIVE subscription    → NOT a suspension 403 (pass-through)
 *   SGI-03: valid auth + SUSPENDED subscription → 403 + body contains SUBSCRIPTION_SUSPENDED
 *   SGI-04: valid auth + SUSPENDED + billing/* → whitelist, passes through (NOT 403 from gate)
 *   SGI-05: valid auth + CANCELLED subscription → NOT a suspension 403 (SaaS contract: access until periodEnd)
 *
 * @since 2026-04-20 (BV3-FULL-001 fix V2; SGI-05 added: CEO Opción A cancelled-unblock)
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("SuspensionGateFilter — integration (real filter chain, BV3-FULL-001)")
class SuspensionGateFilterIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    // Mock the repository so we control SubscriptionStatus without a real DB company row.
    // The full application context starts (including SecurityConfig), but the suspension
    // check is delegated to this mock. @MockBean replaces the real bean across all tests.
    @MockBean
    private UserRoleAssignmentRepository userRoleAssignmentRepository;

    // ── Helper ────────────────────────────────────────────────────────────────

    /**
     * Builds a UsernamePasswordAuthenticationToken that mirrors what JwtAuthenticationFilter
     * stores in SecurityContext after successfully validating a JWT:
     *   - principal = email string
     *   - authorities = [ROLE_<role>]
     *   - details = JwtUserDetails(userId, profileId=null, role)
     *
     * Using this with SecurityMockMvcRequestPostProcessors.authentication() injects the context
     * BEFORE the filter chain, but tests that SuspensionGateFilter reads it via
     * SecurityContextHolder.getContext().getAuthentication() — which is exactly what it does.
     */
    private UsernamePasswordAuthenticationToken buildAuth(Long userId, String role) {
        // Refactor 2026-04-27 (Fase 4): JwtUserDetails ahora pide accountRole + companies[].
        JwtUserDetails details = new JwtUserDetails(userId, null, role, java.util.List.of());
        UsernamePasswordAuthenticationToken token = new UsernamePasswordAuthenticationToken(
                "user" + userId + "@test.com",
                null,
                Collections.singletonList(new SimpleGrantedAuthority("ROLE_" + role)));
        token.setDetails(details);
        return token;
    }

    // ── SGI-01 ────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("SGI-01: no JWT on gated path → 401, NOT 403 from SuspensionGate")
    class NoJwtOnGatedPath {

        @Test
        void noJwt_ownerDashboard_returns401NotForbidden() throws Exception {
            // SuspensionGateFilter must pass unauthenticated requests through (auth==null early-return).
            // JwtAuthenticationEntryPoint then issues 401.
            // If SuspensionGate mistakenly ran before JWT and blocked, it would return 403 with
            // SUBSCRIPTION_SUSPENDED body — this test catches that regression.
            mockMvc.perform(get("/api/owner/dashboard"))
                    .andExpect(status().isUnauthorized());
        }
    }

    // ── SGI-02 ────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("SGI-02: authenticated + ACTIVE subscription → not a suspension 403")
    class ActiveSubscriptionPassesThrough {

        @Test
        void activeOwner_ownerPath_notSuspendedByGate() throws Exception {
            Long userId = 101L;
            // SuspensionGate will query the mock repo; we return ACTIVE → gate passes through.
            when(userRoleAssignmentRepository.findSubscriptionStatusesByUserId(eq(userId)))
                    .thenReturn(List.of(SubscriptionStatus.ACTIVE));

            mockMvc.perform(get("/api/owner/dashboard")
                    .with(SecurityMockMvcRequestPostProcessors.authentication(buildAuth(userId, "OWNER"))))
                    // Controller may 404 (no real data), or 403 from @PreAuthorize — both are fine.
                    // Key: must NOT be a suspension 403 (body would contain SUBSCRIPTION_SUSPENDED).
                    .andExpect(result -> {
                        int status = result.getResponse().getStatus();
                        if (status == 403) {
                            String body = result.getResponse().getContentAsString();
                            if (body.contains("SUBSCRIPTION_SUSPENDED")) {
                                throw new AssertionError(
                                        "ACTIVE subscription owner was incorrectly blocked by SuspensionGate. " +
                                        "Body: " + body + ". This is BV3-FULL-001 regression.");
                            }
                        }
                    });
        }
    }

    // ── SGI-03 ────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("SGI-03: authenticated + SUSPENDED subscription → 403 SUBSCRIPTION_SUSPENDED")
    class SuspendedSubscriptionBlocked {

        @Test
        void suspendedOwner_ownerPath_returns403WithSuspensionCode() throws Exception {
            // Core BV3-FULL-001 regression test.
            // Before fix: SuspensionGate ran BEFORE JWT → SecurityContext empty → auth==null
            //   → early-return → gate SKIPPED → SUSPENDED owner got 200/404 (not 403).
            // After fix: addFilterAfter(JWT) → gate reads populated context → repo queried →
            //   SUSPENDED status → 403 with SUBSCRIPTION_SUSPENDED body returned.
            Long userId = 202L;
            when(userRoleAssignmentRepository.findSubscriptionStatusesByUserId(eq(userId)))
                    .thenReturn(List.of(SubscriptionStatus.SUSPENDED));

            mockMvc.perform(get("/api/owner/dashboard")
                    .with(SecurityMockMvcRequestPostProcessors.authentication(buildAuth(userId, "OWNER"))))
                    .andExpect(status().isForbidden())
                    // Error code is the API contract with SuspendedAccountModal.jsx — must remain stable
                    .andExpect(content().string(
                            org.hamcrest.Matchers.containsString("SUBSCRIPTION_SUSPENDED")));
        }
    }

    // ── SGI-04 ────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("SGI-04: authenticated + SUSPENDED + /api/owner/billing/* → whitelist, NOT blocked")
    class BillingPathWhitelisted {

        @Test
        void suspendedOwner_billingPath_notBlockedByGate() throws Exception {
            // /api/owner/billing/** is whitelisted even for SUSPENDED accounts.
            // Without the whitelist: suspended owner cannot access billing to pay → deadlock.
            // We stub the repo to return SUSPENDED; if the gate ran and wasn't whitelisting,
            // it would return 403 with SUBSCRIPTION_SUSPENDED.
            Long userId = 303L;
            when(userRoleAssignmentRepository.findSubscriptionStatusesByUserId(any()))
                    .thenReturn(List.of(SubscriptionStatus.SUSPENDED)); // Would block if whitelist broken

            mockMvc.perform(get("/api/owner/billing/status")
                    .with(SecurityMockMvcRequestPostProcessors.authentication(buildAuth(userId, "OWNER"))))
                    // Must NOT be a suspension 403
                    .andExpect(result -> {
                        int status = result.getResponse().getStatus();
                        if (status == 403) {
                            String body = result.getResponse().getContentAsString();
                            if (body.contains("SUBSCRIPTION_SUSPENDED")) {
                                throw new AssertionError(
                                        "Billing path /api/owner/billing/status was blocked by SuspensionGate — " +
                                        "whitelist broken. Deadlock: suspended owner cannot pay to reactivate. " +
                                        "Body: " + body);
                            }
                        }
                    });

            // Whitelist short-circuit: repository must NOT be called for /api/owner/billing/*
            verify(userRoleAssignmentRepository, never()).findSubscriptionStatusesByUserId(eq(userId));
        }
    }

    // ── SGI-05 ────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("SGI-05: authenticated + CANCELLED subscription → NOT a suspension 403 (SaaS contract: access until periodEnd)")
    class CancelledSubscriptionPassesThrough {

        @Test
        void cancelledOwner_ownerPath_notBlockedBySuspensionGate() throws Exception {
            // CEO Opción A 2026-04-20: CANCELLED users retain access until periodEnd date.
            // The gate must NOT emit 403 SUBSCRIPTION_SUSPENDED for CANCELLED owners.
            // Transition CANCELLED → EXPIRED is enforced by a scheduled job, not this filter.
            Long userId = 404L;
            when(userRoleAssignmentRepository.findSubscriptionStatusesByUserId(eq(userId)))
                    .thenReturn(List.of(SubscriptionStatus.CANCELLED));

            mockMvc.perform(get("/api/owner/dashboard")
                    .with(SecurityMockMvcRequestPostProcessors.authentication(buildAuth(userId, "OWNER"))))
                    // Controller may return 404 or 403 from @PreAuthorize — both are acceptable.
                    // Key invariant: must NOT be a suspension 403 (body would contain SUBSCRIPTION_SUSPENDED).
                    .andExpect(result -> {
                        int status = result.getResponse().getStatus();
                        if (status == 403) {
                            String body = result.getResponse().getContentAsString();
                            if (body.contains("SUBSCRIPTION_SUSPENDED")) {
                                throw new AssertionError(
                                        "CANCELLED owner was incorrectly blocked by SuspensionGate. " +
                                        "SaaS contract requires access until periodEnd (CEO Opción A 2026-04-20). " +
                                        "Body: " + body);
                            }
                        }
                    });
        }
    }
}
