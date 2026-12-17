package com.vinda.vinda.filter;

import jakarta.servlet.http.Cookie;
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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for SessionCookieGateFilter — VSESSID cookie gate for AI widget endpoints.
 *
 * Test cases:
 *   G-01: POST /api/ai/chat without VSESSID cookie → 401
 *   G-02: POST /api/ai/chat with valid VSESSID cookie → passes through (200 path)
 *   G-03: GET /api/session/init (non-protected path) → always passes through
 *   G-04: POST to a different path → passes through without cookie check
 *   G-05: GET /api/ai/chat (not POST) → passes through without cookie check
 *   G-06: POST /api/ai/chat with authenticated Bearer JWT → bypasses cookie gate
 *   G-07: POST /api/ai/chat with blank VSESSID cookie value → 401
 *   G-08: POST /api/ai/create-appointment without VSESSID → 401 (PENTEST-02)
 *   G-09: POST /api/ai/create-appointment with VSESSID → passes through (PENTEST-02)
 *   G-10: Fake Bearer (SecurityContext empty) → gate applies, rejects without cookie (PENTEST-01)
 *
 * @since 2026-04-18 (hybrid session-gate security hardening)
 * @updated 2026-04-18 (PENTEST-01, PENTEST-02)
 */
@DisplayName("SessionCookieGateFilter — VSESSID gate for AI widget endpoints")
class SessionCookieGateFilterTest {

    private SessionCookieGateFilter filter;

    private static final String CHAT_PATH = "/api/ai/chat";
    private static final String CREATE_APPT_PATH = "/api/ai/create-appointment";
    private static final String COOKIE_NAME = SessionCookieGateFilter.COOKIE_NAME;
    private static final String SAMPLE_VSESSID = "550e8400-e29b-41d4-a716-446655440000";

    @BeforeEach
    void setUp() {
        filter = new SessionCookieGateFilter();
        // Clear SecurityContext before each test to prevent state leaks
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    /** Populates SecurityContext to simulate a successfully-validated JWT. */
    private void populateSecurityContext(String email) {
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                email, null,
                Collections.singletonList(new SimpleGrantedAuthority("ROLE_OWNER")));
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    // ── G-01 ──────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("G-01: POST /api/ai/chat without cookie → 401")
    class NoCookieReturns401 {
        @Test
        void whenNoCookiePresent_thenUnauthorized() throws Exception {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", CHAT_PATH);
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(response.getStatus()).isEqualTo(401);
            assertThat(response.getContentAsString()).contains("Unauthorized");
            assertThat(chain.getRequest()).isNull();
        }
    }

    // ── G-02 ──────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("G-02: POST /api/ai/chat with valid VSESSID → passes through")
    class WithValidCookiePassesThrough {
        @Test
        void whenVsessidPresent_thenChainInvoked() throws Exception {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", CHAT_PATH);
            request.setCookies(new Cookie(COOKIE_NAME, SAMPLE_VSESSID));
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(chain.getRequest()).isNotNull();
        }
    }

    // ── G-03 ──────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("G-03: GET /api/session/init → always passes through")
    class SessionInitPassesThrough {
        @Test
        void getSessionInit_alwaysPasses() throws Exception {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/session/init");
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isNotNull();
        }
    }

    // ── G-04 ──────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("G-04: POST to different path → passes through")
    class DifferentPathPassesThrough {
        @Test
        void postToOtherPath_passesWithoutCookie() throws Exception {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isNotNull();
        }
    }

    // ── G-05 ──────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("G-05: GET /api/ai/chat (not POST) → passes through")
    class GetAiChatPassesThrough {
        @Test
        void getOnProtectedPath_passesWithoutCookie() throws Exception {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", CHAT_PATH);
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isNotNull();
        }
    }

    // ── G-06 ──────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("G-06: POST /api/ai/chat with authenticated Bearer JWT → bypass cookie gate")
    class AuthenticatedBearerJwtBypassesCookieGate {
        @Test
        void whenBearerTokenPresentAndAuthenticated_thenGateBypassed_evenWithoutCookie() throws Exception {
            // Simulate that JwtAuthenticationFilter already ran and validated the JWT
            populateSecurityContext("owner@empresa.com");

            MockHttpServletRequest request = new MockHttpServletRequest("POST", CHAT_PATH);
            request.addHeader("Authorization", "Bearer eyJhbGciOiJIUzI1NiJ9.test.token");
            // Note: no VSESSID cookie set intentionally
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isNotNull();
            assertThat(response.getStatus()).isEqualTo(200);
        }
    }

    // ── G-07 ──────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("G-07: POST /api/ai/chat with blank VSESSID value → 401")
    class BlankCookieValueReturns401 {
        @Test
        void whenVsessidCookiePresentButBlank_thenUnauthorized() throws Exception {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", CHAT_PATH);
            request.setCookies(new Cookie(COOKIE_NAME, "  ")); // blank value
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(response.getStatus()).isEqualTo(401);
            assertThat(chain.getRequest()).isNull();
        }
    }

    // ── G-08 / G-09: POST /api/ai/create-appointment (PENTEST-02) ─────────────

    @Nested
    @DisplayName("G-08/G-09: POST /api/ai/create-appointment cookie gate (PENTEST-02 fix)")
    class CreateAppointmentCookieGate {

        @Test
        @DisplayName("G-08: POST /api/ai/create-appointment without VSESSID → 401 (PENTEST-02 fix)")
        void createAppointment_noCookie_returns401() throws Exception {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", CREATE_APPT_PATH);
            // No cookie, no JWT — raw unauthenticated call
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            // PENTEST-02: create-appointment is now gated — must be rejected without VSESSID
            assertThat(response.getStatus()).isEqualTo(401);
            assertThat(chain.getRequest()).isNull();
        }

        @Test
        @DisplayName("G-09: POST /api/ai/create-appointment with valid VSESSID → passes through (PENTEST-02 fix)")
        void createAppointment_withCookie_chainProceeds() throws Exception {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", CREATE_APPT_PATH);
            request.setCookies(new Cookie(COOKIE_NAME, SAMPLE_VSESSID));
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isNotNull();
            assertThat(response.getStatus()).isEqualTo(200);
        }
    }

    // ── G-10: Fake Bearer (SecurityContext empty) → gate applies (PENTEST-01) ─

    @Nested
    @DisplayName("G-10: Fake Bearer (SecurityContext empty) → gate applies (PENTEST-01 fix)")
    class FakeBearerPentest01 {

        @Test
        @DisplayName("Fake JWT (3 segments, >20 chars) with empty SecurityContext → 401 without cookie")
        void fakeJwt_emptySecurityContext_gateApplies() throws Exception {
            // SecurityContext NOT populated (JwtAuthenticationFilter left it empty — invalid JWT)
            // SecurityContextHolder.clearContext() already done in @BeforeEach

            MockHttpServletRequest request = new MockHttpServletRequest("POST", CHAT_PATH);
            // Fake JWT: structurally valid (3 segments, >20 chars) but invalid signature
            request.addHeader("Authorization",
                    "Bearer eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJhdHRhY2tlciJ9.FAKESIG123456789012345678901234");
            // No VSESSID cookie either
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            // PENTEST-01: fake JWT must NOT bypass the gate — cookie required
            assertThat(response.getStatus()).isEqualTo(401);
            assertThat(chain.getRequest()).isNull();
        }
    }
}
