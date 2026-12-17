package com.vinda.vinda.filter;

import com.vinda.vinda.config.JwtUserDetails;
import com.vinda.vinda.model.enums.SubscriptionStatus;
import com.vinda.vinda.repository.UserRoleAssignmentRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/**
 * Unit tests for SuspensionGateFilter — server-side enforcement of subscription suspension.
 *
 * Test cases (following BV3-FULL-001 fix specification):
 *   SG-01: SUSPENDED owner on /api/owner/dashboard → 403
 *   SG-02: SUSPENDED owner on /api/owner/billing/status (whitelist) → passes through (200)
 *   SG-03: ACTIVE owner on /api/owner/dashboard → passes through (200)
 *   SG-04: TRIAL owner on /api/owner/dashboard → passes through (200)
 *   SG-05: No JWT (unauthenticated) on /api/owner/dashboard → passes through (401 handled by JwtAuthFilter)
 *   SG-06: Professional from SUSPENDED company on /api/professional/agenda → 403
 *   SG-07: Non-gated path /api/public/search → always passes through regardless of status
 *   SG-08: ADMINISTRATOR role → bypasses gate (not subject to tenant billing)
 *   SG-09: CANCELLED owner on /api/owner/dashboard → passes through (SaaS contract: access until periodEnd)
 *   SG-10: SUSPENDED owner on /api/auth/logout (whitelist) → passes through
 *
 * Ordering contract: JwtAuthenticationFilter runs BEFORE this filter and populates
 * SecurityContext with JwtUserDetails in auth.getDetails(). Tests simulate this by
 * setting SecurityContext directly (same approach as SessionCookieGateFilterTest).
 *
 * @since 2026-04-20 (BV3-FULL-001 fix)
 */
@DisplayName("SuspensionGateFilter — server-side subscription suspension enforcement")
class SuspensionGateFilterTest {

    private UserRoleAssignmentRepository userRoleAssignmentRepository;
    private SuspensionGateFilter filter;

    private static final Long SUSPENDED_USER_ID = 42L;
    private static final Long ACTIVE_USER_ID    = 99L;
    private static final Long TRIAL_USER_ID     = 77L;
    private static final Long CANCELLED_USER_ID = 55L;

    @BeforeEach
    void setUp() {
        userRoleAssignmentRepository = mock(UserRoleAssignmentRepository.class);
        filter = new SuspensionGateFilter(userRoleAssignmentRepository);
        SecurityContextHolder.clearContext();

        // Default stubs — override per test as needed
        when(userRoleAssignmentRepository.findSubscriptionStatusesByUserId(SUSPENDED_USER_ID))
                .thenReturn(List.of(SubscriptionStatus.SUSPENDED));
        when(userRoleAssignmentRepository.findSubscriptionStatusesByUserId(ACTIVE_USER_ID))
                .thenReturn(List.of(SubscriptionStatus.ACTIVE));
        when(userRoleAssignmentRepository.findSubscriptionStatusesByUserId(TRIAL_USER_ID))
                .thenReturn(List.of(SubscriptionStatus.TRIAL));
        when(userRoleAssignmentRepository.findSubscriptionStatusesByUserId(CANCELLED_USER_ID))
                .thenReturn(List.of(SubscriptionStatus.CANCELLED));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    // ── Helper ────────────────────────────────────────────────────────────────

    /**
     * Populates SecurityContext to simulate a successfully-validated JWT.
     * Mirrors what JwtAuthenticationFilter does: sets JwtUserDetails as the auth details.
     *
     * Contract with filter: SuspensionGateFilter reads auth.getDetails() as JwtUserDetails.
     * JwtAuthenticationFilter MUST run before this filter in the SecurityConfig chain.
     */
    private void populateSecurityContext(Long userId, String role) {
        JwtUserDetails details = new JwtUserDetails(userId, null, role, java.util.List.of());
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                "user@test.com", null,
                Collections.singletonList(new SimpleGrantedAuthority("ROLE_" + role)));
        auth.setDetails(details);
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    // ── SG-01 ─────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("SG-01: SUSPENDED owner on /api/owner/dashboard → 403")
    class SuspendedOwnerDashboardBlocked {
        @Test
        void suspendedOwner_dashboardRequest_returns403() throws Exception {
            populateSecurityContext(SUSPENDED_USER_ID, "OWNER");

            MockHttpServletRequest  request  = new MockHttpServletRequest("GET", "/api/owner/dashboard");
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain         chain    = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(response.getContentAsString()).contains("SUBSCRIPTION_SUSPENDED");
            // Chain must NOT have been invoked — request was short-circuited
            assertThat(chain.getRequest()).isNull();
        }
    }

    // ── SG-02 ─────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("SG-02: SUSPENDED owner on /api/owner/billing/status (whitelist) → 200 pass-through")
    class SuspendedOwnerBillingWhitelisted {
        @Test
        void suspendedOwner_billingStatusRequest_passesThrough() throws Exception {
            // Billing paths are whitelisted to allow reactivation — deadlock prevention
            populateSecurityContext(SUSPENDED_USER_ID, "OWNER");

            MockHttpServletRequest  request  = new MockHttpServletRequest("GET", "/api/owner/billing/status");
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain         chain    = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(chain.getRequest()).isNotNull();
            // Repository must NOT be queried for whitelisted paths
            verify(userRoleAssignmentRepository, never()).findSubscriptionStatusesByUserId(any());
        }
    }

    // ── SG-03 ─────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("SG-03: ACTIVE owner on /api/owner/dashboard → 200 pass-through")
    class ActiveOwnerDashboardAllowed {
        @Test
        void activeOwner_dashboardRequest_passesThrough() throws Exception {
            populateSecurityContext(ACTIVE_USER_ID, "OWNER");

            MockHttpServletRequest  request  = new MockHttpServletRequest("GET", "/api/owner/dashboard");
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain         chain    = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(chain.getRequest()).isNotNull();
        }
    }

    // ── SG-04 ─────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("SG-04: TRIAL owner on /api/owner/dashboard → 200 pass-through")
    class TrialOwnerDashboardAllowed {
        @Test
        void trialOwner_dashboardRequest_passesThrough() throws Exception {
            // TRIAL is the default new-company state — full access during the trial period
            populateSecurityContext(TRIAL_USER_ID, "OWNER");

            MockHttpServletRequest  request  = new MockHttpServletRequest("GET", "/api/owner/dashboard");
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain         chain    = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(chain.getRequest()).isNotNull();
        }
    }

    // ── SG-05 ─────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("SG-05: No JWT (unauthenticated) → passes through (401 handled by JwtAuthFilter)")
    class UnauthenticatedRequestPassesThrough {
        @Test
        void noJwt_gatedPath_passesThrough() throws Exception {
            // SecurityContext is empty (JwtAuthFilter found no valid token)
            // SuspensionGate must NOT return 403 here — that would mask the real 401
            // that JwtAuthenticationEntryPoint would issue downstream.

            MockHttpServletRequest  request  = new MockHttpServletRequest("GET", "/api/owner/dashboard");
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain         chain    = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isNotNull();
            // Repository must NOT be queried when there is no authenticated user
            verify(userRoleAssignmentRepository, never()).findSubscriptionStatusesByUserId(any());
        }
    }

    // ── SG-06 ─────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("SG-06: Professional from SUSPENDED company on /api/professional/agenda → 403")
    class SuspendedProfessionalAgendaBlocked {
        @Test
        void professionalFromSuspendedCompany_agendaRequest_returns403() throws Exception {
            // Professional routes are gated because the professional's calendar is
            // hosted by the company — if the company's subscription is SUSPENDED,
            // the professional should also be blocked from operating on its behalf.
            populateSecurityContext(SUSPENDED_USER_ID, "PROFESSIONAL");

            MockHttpServletRequest  request  = new MockHttpServletRequest("GET", "/api/professional/agenda");
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain         chain    = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(response.getContentAsString()).contains("SUBSCRIPTION_SUSPENDED");
            assertThat(chain.getRequest()).isNull();
        }
    }

    // ── SG-07 ─────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("SG-07: Non-gated path /api/public/search → always passes through")
    class NonGatedPathAlwaysPassesThrough {
        @Test
        void publicPath_anyStatus_passesThrough() throws Exception {
            // Public paths are not in the gated prefixes — no suspension check needed
            populateSecurityContext(SUSPENDED_USER_ID, "OWNER");

            MockHttpServletRequest  request  = new MockHttpServletRequest("GET", "/api/public/search");
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain         chain    = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isNotNull();
            // Fast path: repository is not queried for non-gated paths
            verify(userRoleAssignmentRepository, never()).findSubscriptionStatusesByUserId(any());
        }
    }

    // ── SG-08 ─────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("SG-08: ADMIN role → bypasses gate regardless of company status")
    class AdministratorBypassesGate {
        @Test
        void administrator_onGatedPath_passesThrough() throws Exception {
            // ADMINs are platform-level; they have no company subscription.
            // Blocking them on /api/owner/** would break admin support tools.
            // D2-cont-2 Bloque 3 (2026-04-28): authority migrado de ROLE_ADMINISTRATOR a ROLE_ADMIN
            // post-refactor 2026-04-27 (JwtAuthenticationFilter cambió el authority emitido).
            Long adminId = 1L;
            JwtUserDetails details = new JwtUserDetails(adminId, null, "ADMIN", java.util.List.of());
            UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                    "admin@vinda.com", null,
                    Collections.singletonList(new SimpleGrantedAuthority("ROLE_ADMIN")));
            auth.setDetails(details);
            SecurityContextHolder.getContext().setAuthentication(auth);

            MockHttpServletRequest  request  = new MockHttpServletRequest("GET", "/api/owner/dashboard");
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain         chain    = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isNotNull();
            verify(userRoleAssignmentRepository, never()).findSubscriptionStatusesByUserId(any());
        }
    }

    // ── SG-09 ─────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("SG-09: CANCELLED owner on /api/owner/dashboard → passes through (SaaS contract: access until periodEnd)")
    class CancelledOwnerDashboardAllowed {
        @Test
        void cancelledOwner_dashboardRequest_passesThrough() throws Exception {
            // CANCELLED is NOT in BLOCKED_STATUSES: SaaS contract (CEO Opción A 2026-04-20)
            // grants access until periodEnd, mirroring Netflix/Spotify behavior.
            // Blocking immediately on cancellation would break the contract.
            // Transition CANCELLED → EXPIRED is handled by scheduled job, not this filter.
            populateSecurityContext(CANCELLED_USER_ID, "OWNER");

            MockHttpServletRequest  request  = new MockHttpServletRequest("GET", "/api/owner/dashboard");
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain         chain    = new MockFilterChain();

            filter.doFilter(request, response, chain);

            // Chain must have been invoked — CANCELLED owner is NOT blocked by suspension gate
            assertThat(chain.getRequest()).isNotNull();
            // Must NOT have written a suspension 403
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentAsString()).doesNotContain("SUBSCRIPTION_SUSPENDED");
        }
    }

    // ── SG-10 ─────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("SG-10: SUSPENDED owner on /api/auth/logout (whitelist) → passes through")
    class SuspendedOwnerAuthWhitelisted {
        @Test
        void suspendedOwner_authLogout_passesThrough() throws Exception {
            // /api/auth/** is whitelisted: login/logout/refresh must remain accessible
            // so the owner can authenticate and be redirected to the billing page.
            populateSecurityContext(SUSPENDED_USER_ID, "OWNER");

            MockHttpServletRequest  request  = new MockHttpServletRequest("POST", "/api/auth/logout");
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain         chain    = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isNotNull();
            verify(userRoleAssignmentRepository, never()).findSubscriptionStatusesByUserId(any());
        }
    }
}
