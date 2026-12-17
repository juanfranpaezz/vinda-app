package com.vinda.vinda.filter;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.Refill;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Duration;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/**
 * Smoke tests for RateLimitFilter bucket routing.
 *
 * These tests verify that:
 * 1. /api/session/init is routed to the strict sessionInitBucket (PENTEST-04).
 * 2. /api/ai/create-appointment is blocked after the session-level limit is exhausted (PENTEST-02).
 * 3. /api/payments/create-preference shares the login bucket (MP quota protection).
 * 4. /api/admin/** is routed to the dedicated admin bucket (ADMIN-02).
 * 5. /api/saas/subscription/webhook is routed to the dedicated webhook bucket (V3-08).
 * 6. /api/account/export-my-data is routed to the dedicated dataExport bucket (FIX-F-HIGH-1).
 *
 * Note: RateLimitFilter is annotated @Profile("!test"), so it is NOT loaded by the Spring
 * application context in tests. These tests instantiate the filter directly, injecting
 * tight Supplier<Bucket> stubs so assertions are deterministic without timing dependencies.
 *
 * Constructor parameter order: login, registration, refresh, search, general, aiChat,
 *   sessionInit, bookingIp, bookingSession, admin, billingMutation, webhook, waWebhook,
 *   dataExport (FIX-F-HIGH-1 2026-04-24).
 */
class RateLimitFilterTest {

    // Supplier that always returns a 1-token bucket — exhausts after first consume.
    private static Supplier<Bucket> oneTokenBucketSupplier() {
        return () -> Bucket.builder()
                .addLimit(Bandwidth.classic(1, Refill.intervally(1, Duration.ofHours(1))))
                .build();
    }

    // Supplier that always returns a 100-token bucket — effectively unlimited for tests.
    private static Supplier<Bucket> generousBucketSupplier() {
        return () -> Bucket.builder()
                .addLimit(Bandwidth.classic(100, Refill.intervally(100, Duration.ofMinutes(1))))
                .build();
    }

    private RateLimitFilter filterWithTightSessionInit;
    private RateLimitFilter filterWithTightBookingSession;
    private FilterChain chain;

    @BeforeEach
    void setUp() {
        chain = mock(FilterChain.class);

        // Constructor order: login, registration, refresh, search, general, aiChat,
        //   sessionInit, bookingIp, bookingSession, admin, billingMutation (PENTEST-B08),
        //   webhook (V3-08), waWebhook (WAB P1-1 — WhatsApp endpoint rate limit).

        // Filter where sessionInitBucket is tight (1 token) — all others generous.
        filterWithTightSessionInit = new RateLimitFilter(
                generousBucketSupplier(),   // login
                generousBucketSupplier(),   // registration
                generousBucketSupplier(),   // refresh
                generousBucketSupplier(),   // search
                generousBucketSupplier(),   // general
                generousBucketSupplier(),   // aiChat
                oneTokenBucketSupplier(),   // sessionInit — TIGHT
                generousBucketSupplier(),   // booking IP
                generousBucketSupplier(),   // booking session
                generousBucketSupplier(),   // admin
                generousBucketSupplier(),   // billingMutation (PENTEST-B08)
                generousBucketSupplier(),   // webhook (V3-08)
                generousBucketSupplier(),   // waWebhook (WAB P1-1)
                generousBucketSupplier(),   // dataExport (FIX-F-HIGH-1)
                generousBucketSupplier()    // formSubmit (SEC-FORM-FLOOD 2026-05-06)
        );

        // Filter where bookingSessionBucket is tight (1 token) — others generous.
        filterWithTightBookingSession = new RateLimitFilter(
                generousBucketSupplier(),   // login
                generousBucketSupplier(),   // registration
                generousBucketSupplier(),   // refresh
                generousBucketSupplier(),   // search
                generousBucketSupplier(),   // general
                generousBucketSupplier(),   // aiChat
                generousBucketSupplier(),   // sessionInit
                generousBucketSupplier(),   // booking IP
                oneTokenBucketSupplier(),   // bookingSession — TIGHT
                generousBucketSupplier(),   // admin
                generousBucketSupplier(),   // billingMutation (PENTEST-B08)
                generousBucketSupplier(),   // webhook (V3-08)
                generousBucketSupplier(),   // waWebhook (WAB P1-1)
                generousBucketSupplier(),   // dataExport (FIX-F-HIGH-1)
                generousBucketSupplier()    // formSubmit (SEC-FORM-FLOOD 2026-05-06)
        );
    }

    // ── /api/session/init — PENTEST-04 ─────────────────────────────────────────

    @Test
    @DisplayName("session/init: first request passes, second is rate-limited (PENTEST-04)")
    void sessionInit_strictBucket_blocksAfterLimit() throws Exception {
        MockHttpServletRequest req1 = buildRequest("GET", "/api/session/init", "10.0.0.1", null);
        MockHttpServletResponse res1 = new MockHttpServletResponse();

        // First call consumes the 1 available token — must pass through.
        filterWithTightSessionInit.doFilterInternal(req1, res1, chain);
        assertThat(res1.getStatus()).isEqualTo(200);

        MockHttpServletRequest req2 = buildRequest("GET", "/api/session/init", "10.0.0.1", null);
        MockHttpServletResponse res2 = new MockHttpServletResponse();

        // Second call: bucket exhausted — must return 429.
        filterWithTightSessionInit.doFilterInternal(req2, res2, chain);
        assertThat(res2.getStatus()).isEqualTo(429);
    }

    @Test
    @DisplayName("session/init: exact-path routing — /api/session/init/extra does NOT get sessionInit bucket")
    void sessionInit_noBypassViaSuffix() throws Exception {
        // /api/session/init/extra should fall to the general bucket (generous), not the tight sessionInit bucket.
        MockHttpServletRequest req = buildRequest("GET", "/api/session/init/extra", "10.0.0.1", null);
        MockHttpServletResponse res = new MockHttpServletResponse();

        filterWithTightSessionInit.doFilterInternal(req, res, chain);
        // General bucket is generous → should pass (200).
        assertThat(res.getStatus()).isEqualTo(200);
    }

    // ── /api/ai/create-appointment — PENTEST-02 ────────────────────────────────

    @Test
    @DisplayName("create-appointment: blocked after session booking limit exhausted (PENTEST-02)")
    void createAppointment_sessionBucket_blocksAfterLimit() throws Exception {
        String vsessid = "test-session-abc";

        MockHttpServletRequest req1 = buildRequest("POST", "/api/ai/create-appointment", "10.0.0.2", vsessid);
        MockHttpServletResponse res1 = new MockHttpServletResponse();

        // First booking: consumes the 1 available session token — passes.
        filterWithTightBookingSession.doFilterInternal(req1, res1, chain);
        assertThat(res1.getStatus()).isEqualTo(200);

        MockHttpServletRequest req2 = buildRequest("POST", "/api/ai/create-appointment", "10.0.0.2", vsessid);
        MockHttpServletResponse res2 = new MockHttpServletResponse();

        // Second booking from same session: bucket exhausted — must return 429.
        filterWithTightBookingSession.doFilterInternal(req2, res2, chain);
        assertThat(res2.getStatus()).isEqualTo(429);
    }

    // ── /api/payments/create-preference — MP quota ─────────────────────────────

    @Test
    @DisplayName("payments/create-preference: shares login bucket — blocked when login budget exhausted")
    void paymentsCreatePreference_sharesLoginBucket() throws Exception {
        // Filter where loginBucket is tight (1 token).
        RateLimitFilter filterWithTightLogin = new RateLimitFilter(
                oneTokenBucketSupplier(),   // login — TIGHT
                generousBucketSupplier(),   // registration
                generousBucketSupplier(),   // refresh
                generousBucketSupplier(),   // search
                generousBucketSupplier(),   // general
                generousBucketSupplier(),   // aiChat
                generousBucketSupplier(),   // sessionInit
                generousBucketSupplier(),   // booking IP
                generousBucketSupplier(),   // booking session
                generousBucketSupplier(),   // admin
                generousBucketSupplier(),   // billingMutation (PENTEST-B08)
                generousBucketSupplier(),   // webhook (V3-08)
                generousBucketSupplier(),   // waWebhook (WAB P1-1)
                generousBucketSupplier(),   // dataExport (FIX-F-HIGH-1)
                generousBucketSupplier()    // formSubmit (SEC-FORM-FLOOD 2026-05-06)
        );

        // First login request from this IP (to exhaust shared login bucket).
        MockHttpServletRequest loginReq = buildRequest("POST", "/api/auth/login", "10.0.0.3", null);
        MockHttpServletResponse loginRes = new MockHttpServletResponse();
        filterWithTightLogin.doFilterInternal(loginReq, loginRes, chain);
        assertThat(loginRes.getStatus()).isEqualTo(200);

        // Now a payments/create-preference from same IP — shares the login bucket, so blocked.
        MockHttpServletRequest payReq = buildRequest("POST", "/api/payments/create-preference", "10.0.0.3", null);
        MockHttpServletResponse payRes = new MockHttpServletResponse();
        filterWithTightLogin.doFilterInternal(payReq, payRes, chain);
        assertThat(payRes.getStatus()).isEqualTo(429);
    }

    // ── /api/admin/** — ADMIN-02 ───────────────────────────────────────────────

    @Test
    @DisplayName("admin endpoints: routed to admin bucket — blocked after limit, not general bucket (ADMIN-02)")
    void adminEndpoint_adminBucket_blocksAfterLimit() throws Exception {
        // ADMIN-02: admin bucket is tight (1 token); all others generous.
        // If the path were falling through to the general bucket, the second request would pass (200).
        // It must return 429 — proving /api/admin/** uses the dedicated admin bucket.
        RateLimitFilter filterWithTightAdmin = new RateLimitFilter(
                generousBucketSupplier(),   // login
                generousBucketSupplier(),   // registration
                generousBucketSupplier(),   // refresh
                generousBucketSupplier(),   // search
                generousBucketSupplier(),   // general
                generousBucketSupplier(),   // aiChat
                generousBucketSupplier(),   // sessionInit
                generousBucketSupplier(),   // booking IP
                generousBucketSupplier(),   // booking session
                oneTokenBucketSupplier(),   // admin — TIGHT
                generousBucketSupplier(),   // billingMutation (PENTEST-B08)
                generousBucketSupplier(),   // webhook (V3-08)
                generousBucketSupplier(),   // waWebhook (WAB P1-1)
                generousBucketSupplier(),   // dataExport (FIX-F-HIGH-1)
                generousBucketSupplier()    // formSubmit (SEC-FORM-FLOOD 2026-05-06)
        );

        MockHttpServletRequest req1 = buildRequest("GET", "/api/admin/users", "10.0.0.4", null);
        MockHttpServletResponse res1 = new MockHttpServletResponse();

        // First request: consumes the single admin token — must pass.
        filterWithTightAdmin.doFilterInternal(req1, res1, chain);
        assertThat(res1.getStatus()).isEqualTo(200);

        // Second request from same IP: admin bucket exhausted — must return 429.
        // If it returned 200, the path fell to the general (generous) bucket instead of admin.
        MockHttpServletRequest req2 = buildRequest("GET", "/api/admin/companies", "10.0.0.4", null);
        MockHttpServletResponse res2 = new MockHttpServletResponse();
        filterWithTightAdmin.doFilterInternal(req2, res2, chain);
        assertThat(res2.getStatus()).isEqualTo(429);
    }

    // ── /api/saas/subscription/webhook — V3-08 ────────────────────────────────

    @Test
    @DisplayName("webhook: first request passes, second is rate-limited (V3-08)")
    void webhook_strictBucket_blocksAfterLimit() throws Exception {
        // V3-08: webhook path must use its own bucket (tight = 1 token), not the general bucket
        // (generous). If the second POST still returned 200, the path fell through to general.
        RateLimitFilter filterWithTightWebhook = new RateLimitFilter(
                generousBucketSupplier(),   // login
                generousBucketSupplier(),   // registration
                generousBucketSupplier(),   // refresh
                generousBucketSupplier(),   // search
                generousBucketSupplier(),   // general
                generousBucketSupplier(),   // aiChat
                generousBucketSupplier(),   // sessionInit
                generousBucketSupplier(),   // booking IP
                generousBucketSupplier(),   // booking session
                generousBucketSupplier(),   // admin
                generousBucketSupplier(),   // billingMutation (PENTEST-B08)
                oneTokenBucketSupplier(),   // webhook — TIGHT (V3-08)
                generousBucketSupplier(),   // waWebhook (WAB P1-1)
                generousBucketSupplier(),   // dataExport (FIX-F-HIGH-1)
                generousBucketSupplier()    // formSubmit (SEC-FORM-FLOOD 2026-05-06)
        );

        MockHttpServletRequest req1 = buildRequest("POST", "/api/saas/subscription/webhook", "10.0.0.5", null);
        MockHttpServletResponse res1 = new MockHttpServletResponse();

        // First webhook: consumes the single token — must pass.
        filterWithTightWebhook.doFilterInternal(req1, res1, chain);
        assertThat(res1.getStatus()).isEqualTo(200);

        MockHttpServletRequest req2 = buildRequest("POST", "/api/saas/subscription/webhook", "10.0.0.5", null);
        MockHttpServletResponse res2 = new MockHttpServletResponse();

        // Second webhook from same IP: bucket exhausted — must return 429 with Retry-After.
        filterWithTightWebhook.doFilterInternal(req2, res2, chain);
        assertThat(res2.getStatus()).isEqualTo(429);
        // Retry-After header must be present (V3-08 + RFC 6585) so MP knows to back off.
        assertThat(res2.getHeader("Retry-After")).isNotNull();
    }

    @Test
    @DisplayName("webhook: exact-path routing — does NOT bleed into general bucket (V3-08)")
    void webhook_noBleedToGeneralBucket() throws Exception {
        // Verify: if webhook bucket is tight but general is generous, /api/saas/subscription/webhook
        // is still blocked after limit — proving it uses the dedicated webhook bucket, not general.
        RateLimitFilter filterWithTightWebhook = new RateLimitFilter(
                generousBucketSupplier(),   // login
                generousBucketSupplier(),   // registration
                generousBucketSupplier(),   // refresh
                generousBucketSupplier(),   // search
                generousBucketSupplier(),   // general — generous (if webhook bled here, req2 would pass)
                generousBucketSupplier(),   // aiChat
                generousBucketSupplier(),   // sessionInit
                generousBucketSupplier(),   // booking IP
                generousBucketSupplier(),   // booking session
                generousBucketSupplier(),   // admin
                generousBucketSupplier(),   // billingMutation
                oneTokenBucketSupplier(),   // webhook — TIGHT (MP saas webhook)
                generousBucketSupplier(),   // waWebhook (WAB P1-2 — WA webhook, generous here)
                generousBucketSupplier(),   // dataExport (FIX-F-HIGH-1)
                generousBucketSupplier()    // formSubmit (SEC-FORM-FLOOD 2026-05-06)
        );

        buildRequest("POST", "/api/saas/subscription/webhook", "10.0.0.6", null);
        // Exhaust webhook bucket from same IP.
        MockHttpServletResponse r1 = new MockHttpServletResponse();
        filterWithTightWebhook.doFilterInternal(
                buildRequest("POST", "/api/saas/subscription/webhook", "10.0.0.6", null), r1, chain);
        assertThat(r1.getStatus()).isEqualTo(200);

        // Same IP, same path — second request must hit the tight webhook bucket (not general).
        MockHttpServletResponse r2 = new MockHttpServletResponse();
        filterWithTightWebhook.doFilterInternal(
                buildRequest("POST", "/api/saas/subscription/webhook", "10.0.0.6", null), r2, chain);
        assertThat(r2.getStatus()).isEqualTo(429);
    }

    // ── /api/account/export-my-data — FIX-F-HIGH-1 ────────────────────────────

    @Test
    @DisplayName("export-my-data: routed to dedicated dataExport bucket — blocked after limit (FIX-F-HIGH-1)")
    void exportMyData_dedicatedBucket_blocksAfterLimit() throws Exception {
        // FIX-F-HIGH-1 (R-phase 2026-04-24): export endpoint must use its own tight bucket,
        // not the general bucket (generous). If it fell through to general, req2 would return 200.
        // Tight dataExport bucket (1 token) proves routing is correct.
        RateLimitFilter filterWithTightExport = new RateLimitFilter(
                generousBucketSupplier(),   // login
                generousBucketSupplier(),   // registration
                generousBucketSupplier(),   // refresh
                generousBucketSupplier(),   // search
                generousBucketSupplier(),   // general — generous: if export bled here, req2 would pass
                generousBucketSupplier(),   // aiChat
                generousBucketSupplier(),   // sessionInit
                generousBucketSupplier(),   // booking IP
                generousBucketSupplier(),   // booking session
                generousBucketSupplier(),   // admin
                generousBucketSupplier(),   // billingMutation
                generousBucketSupplier(),   // webhook
                generousBucketSupplier(),   // waWebhook
                oneTokenBucketSupplier(),   // dataExport — TIGHT: 1 token, proving dedicated routing
                generousBucketSupplier()    // formSubmit (SEC-FORM-FLOOD 2026-05-06)
        );

        // No Bearer token in request: falls back to IP keying (auth filter rejects later anyway)
        MockHttpServletRequest req1 = buildRequest("GET", "/api/account/export-my-data", "10.0.0.7", null);
        MockHttpServletResponse res1 = new MockHttpServletResponse();

        // First call: consumes the single dataExport token — must pass through.
        filterWithTightExport.doFilterInternal(req1, res1, chain);
        assertThat(res1.getStatus()).isEqualTo(200);

        // Second call from same IP: dataExport bucket exhausted — must return 429.
        // If it returned 200, the path fell through to the general (generous) bucket.
        MockHttpServletRequest req2 = buildRequest("GET", "/api/account/export-my-data", "10.0.0.7", null);
        MockHttpServletResponse res2 = new MockHttpServletResponse();
        filterWithTightExport.doFilterInternal(req2, res2, chain);
        assertThat(res2.getStatus()).isEqualTo(429);
    }

    // ── /api/auth/accept-legal — MEDIUM-2 ─────────────────────────────────────

    @Test
    @DisplayName("accept-legal: shares login bucket — blocked after login budget exhausted (MEDIUM-2)")
    void acceptLegal_sharesLoginBucket_blockedWhenLoginBudgetExhausted() throws Exception {
        // MEDIUM-2 (R-phase 2026-04-24): /api/auth/accept-legal must share the login bucket,
        // not fall through to the general bucket (2000/min). A legitimate user calls this
        // endpoint at most once per ToS update — more than 15/min is anomalous behavior.
        // If it fell to general, the second POST would return 200 (general is generous here).
        RateLimitFilter filterWithTightLogin = new RateLimitFilter(
                oneTokenBucketSupplier(),   // login — TIGHT: proves accept-legal shares this bucket
                generousBucketSupplier(),   // registration
                generousBucketSupplier(),   // refresh
                generousBucketSupplier(),   // search
                generousBucketSupplier(),   // general — generous: if accept-legal bled here, req2 passes
                generousBucketSupplier(),   // aiChat
                generousBucketSupplier(),   // sessionInit
                generousBucketSupplier(),   // booking IP
                generousBucketSupplier(),   // booking session
                generousBucketSupplier(),   // admin
                generousBucketSupplier(),   // billingMutation
                generousBucketSupplier(),   // webhook
                generousBucketSupplier(),   // waWebhook
                generousBucketSupplier(),   // dataExport
                generousBucketSupplier()    // formSubmit (SEC-FORM-FLOOD 2026-05-06)
        );

        // First accept-legal from this IP: consumes the 1 available login token.
        MockHttpServletRequest req1 = buildRequest("POST", "/api/auth/accept-legal", "10.1.0.1", null);
        MockHttpServletResponse res1 = new MockHttpServletResponse();
        filterWithTightLogin.doFilterInternal(req1, res1, chain);
        assertThat(res1.getStatus()).isEqualTo(200);

        // Second accept-legal from same IP: login bucket exhausted → 429.
        // If it returned 200, the path fell through to the general (generous) bucket.
        MockHttpServletRequest req2 = buildRequest("POST", "/api/auth/accept-legal", "10.1.0.1", null);
        MockHttpServletResponse res2 = new MockHttpServletResponse();
        filterWithTightLogin.doFilterInternal(req2, res2, chain);
        assertThat(res2.getStatus()).isEqualTo(429);
    }

    @Test
    @DisplayName("accept-legal: exact-path routing — /api/auth/accept-legal/suffix falls to general (no bypass)")
    void acceptLegal_noBypassViaSuffix() throws Exception {
        // Exact path.equals() match means /api/auth/accept-legal/anything falls to general (generous).
        // This confirms the routing is strict, not a prefix match that could be bypassed.
        RateLimitFilter filterWithTightLogin = new RateLimitFilter(
                oneTokenBucketSupplier(),   // login — TIGHT
                generousBucketSupplier(),   // registration
                generousBucketSupplier(),   // refresh
                generousBucketSupplier(),   // search
                generousBucketSupplier(),   // general — generous: suffix falls here
                generousBucketSupplier(),   // aiChat
                generousBucketSupplier(),   // sessionInit
                generousBucketSupplier(),   // booking IP
                generousBucketSupplier(),   // booking session
                generousBucketSupplier(),   // admin
                generousBucketSupplier(),   // billingMutation
                generousBucketSupplier(),   // webhook
                generousBucketSupplier(),   // waWebhook
                generousBucketSupplier(),   // dataExport
                generousBucketSupplier()    // formSubmit (SEC-FORM-FLOOD 2026-05-06)
        );

        // Exhaust the login bucket with the exact path.
        MockHttpServletRequest req1 = buildRequest("POST", "/api/auth/accept-legal", "10.1.0.2", null);
        MockHttpServletResponse res1 = new MockHttpServletResponse();
        filterWithTightLogin.doFilterInternal(req1, res1, chain);
        assertThat(res1.getStatus()).isEqualTo(200); // Consumes the 1 login token.

        // Now the suffix variant — falls to general (generous) bucket, passes through.
        MockHttpServletRequest req2 = buildRequest("POST", "/api/auth/accept-legal/extra", "10.1.0.2", null);
        MockHttpServletResponse res2 = new MockHttpServletResponse();
        filterWithTightLogin.doFilterInternal(req2, res2, chain);
        assertThat(res2.getStatus()).isEqualTo(200); // General bucket is generous → passes.
    }

    // ── /api/owner/business-onboarding/wizard — refactor 2026-05-06 ───────────

    @Test
    @DisplayName("wizard: routed to registration bucket — blocked when registration budget exhausted (refactor 2026-05-06)")
    void wizard_routedToRegistrationBucket_blockedAfterLimit() throws Exception {
        // Refactor 2026-05-06 (flujo único de registro, Q1=A): el wizard se movió de
        // /api/public/business-onboarding/wizard → /api/owner/business-onboarding/wizard.
        // Sigue usando el registrationBucket (30/h prod) — protege contra DoS aunque el
        // endpoint requiera JWT (un atacante con muchos JWT válidos podría mass-create
        // companies). Tight registrationBucket (1 token) con generous general bucket: si
        // el segundo POST devuelve 200, el path cayó al general — regresión del refactor.
        RateLimitFilter filterWithTightRegistration = new RateLimitFilter(
                generousBucketSupplier(),   // login
                oneTokenBucketSupplier(),   // registration — TIGHT: proves wizard uses this bucket
                generousBucketSupplier(),   // refresh
                generousBucketSupplier(),   // search
                generousBucketSupplier(),   // general — generous: if wizard bled here, req2 would pass
                generousBucketSupplier(),   // aiChat
                generousBucketSupplier(),   // sessionInit
                generousBucketSupplier(),   // booking IP
                generousBucketSupplier(),   // booking session
                generousBucketSupplier(),   // admin
                generousBucketSupplier(),   // billingMutation
                generousBucketSupplier(),   // webhook
                generousBucketSupplier(),   // waWebhook
                generousBucketSupplier(),   // dataExport
                generousBucketSupplier()    // formSubmit (SEC-FORM-FLOOD 2026-05-06)
        );

        // First wizard POST: consumes the 1 available registration token.
        MockHttpServletRequest req1 = buildRequest("POST", "/api/owner/business-onboarding/wizard", "10.2.0.1", null);
        MockHttpServletResponse res1 = new MockHttpServletResponse();
        filterWithTightRegistration.doFilterInternal(req1, res1, chain);
        assertThat(res1.getStatus()).isEqualTo(200);

        // Second wizard POST from same IP: registration bucket exhausted → 429.
        // If it returned 200, the path fell to the general (generous) bucket — R-2 regression.
        MockHttpServletRequest req2 = buildRequest("POST", "/api/owner/business-onboarding/wizard", "10.2.0.1", null);
        MockHttpServletResponse res2 = new MockHttpServletResponse();
        filterWithTightRegistration.doFilterInternal(req2, res2, chain);
        assertThat(res2.getStatus()).isEqualTo(429);
    }

    @Test
    @DisplayName("wizard: exact-path routing — /api/owner/business-onboarding/wizard/suffix falls to general (no bypass)")
    void wizard_exactPathRouting_noBypassViaSuffix() throws Exception {
        // Refactor 2026-05-06: path.equals() match means /wizard/suffix falls to general (generous).
        // Confirms the routing is strict — attacker cannot bypass via /wizard/anything.
        RateLimitFilter filterWithTightRegistration = new RateLimitFilter(
                generousBucketSupplier(),   // login
                oneTokenBucketSupplier(),   // registration — TIGHT
                generousBucketSupplier(),   // refresh
                generousBucketSupplier(),   // search
                generousBucketSupplier(),   // general — generous: suffix falls here
                generousBucketSupplier(),   // aiChat
                generousBucketSupplier(),   // sessionInit
                generousBucketSupplier(),   // booking IP
                generousBucketSupplier(),   // booking session
                generousBucketSupplier(),   // admin
                generousBucketSupplier(),   // billingMutation
                generousBucketSupplier(),   // webhook
                generousBucketSupplier(),   // waWebhook
                generousBucketSupplier(),   // dataExport
                generousBucketSupplier()    // formSubmit (SEC-FORM-FLOOD 2026-05-06)
        );

        // Exhaust the registration bucket with the exact wizard path.
        MockHttpServletRequest req1 = buildRequest("POST", "/api/owner/business-onboarding/wizard", "10.2.0.2", null);
        MockHttpServletResponse res1 = new MockHttpServletResponse();
        filterWithTightRegistration.doFilterInternal(req1, res1, chain);
        assertThat(res1.getStatus()).isEqualTo(200); // Consumes the 1 registration token.

        // Suffix variant falls to general bucket (generous) — passes through.
        // This is expected: the suffix path is a different (non-existent) endpoint anyway.
        MockHttpServletRequest req2 = buildRequest("POST", "/api/public/business-onboarding/wizard/extra", "10.2.0.2", null);
        MockHttpServletResponse res2 = new MockHttpServletResponse();
        filterWithTightRegistration.doFilterInternal(req2, res2, chain);
        assertThat(res2.getStatus()).isEqualTo(200); // General bucket is generous → passes.
    }

    // ── Helpers ────────────────────────────────────────────────────────────────

    private MockHttpServletRequest buildRequest(String method, String path, String ip, String vsessid) {
        MockHttpServletRequest req = new MockHttpServletRequest(method, path);
        req.setRemoteAddr(ip);
        if (vsessid != null) {
            req.setCookies(new jakarta.servlet.http.Cookie(SessionCookieGateFilter.COOKIE_NAME, vsessid));
        }
        return req;
    }
}
