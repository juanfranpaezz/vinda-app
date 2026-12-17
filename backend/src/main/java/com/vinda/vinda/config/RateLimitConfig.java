package com.vinda.vinda.config;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.Refill;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;

import java.time.Duration;
import java.util.function.Supplier;

/**
 * Configuration for rate limiting using Bucket4j.
 * Provides Supplier<Bucket> beans so each IP gets its own independent Bucket instance.
 *
 * Bean naming convention:
 *   - Dev beans (no profile): registered with the qualifier name used by RateLimitFilter.
 *   - Prod beans (@Profile("prod")): SAME qualifier name + @Primary so they override dev beans
 *     when the "prod" Spring profile is active.
 *
 * FIX C-1 (2026-03-31): Production beans were previously named "loginRateLimitProduction" etc.,
 * which did NOT match the @Qualifier names in RateLimitFilter. Spring always injected dev beans
 * even in prod. Renamed prod beans to the exact qualifier names and added @Primary.
 *
 * FIX DEEP-REVIEW (2026-04-01): Changed from Bucket beans to Supplier<Bucket> beans.
 * Previously, computeIfAbsent stored the SAME Bucket singleton for all IPs, making all IPs
 * share one token count. Now each IP gets a fresh Bucket from the supplier.
 *
 * 2026-04-18 (PENTEST-04 + R-RATE-LIMIT audit): Added sessionInitBucketSupplier,
 * bookingBucketSupplier, and bookingSessionBucketSupplier to close 6 rate-limit gaps
 * identified in RATE_LIMIT_AUDIT_2026-04-18.md.
 */
@Configuration
public class RateLimitConfig {

    // ── Login ──────────────────────────────────────────────────────────────────

    /**
     * DEVELOPMENT/DEFAULT: 100 attempts per minute — permissive for local testing.
     */
    @Bean(name = "loginBucketSupplier")
    @Profile("!prod")
    public Supplier<Bucket> loginBucketSupplierDev() {
        return () -> Bucket.builder()
                .addLimit(Bandwidth.classic(100, Refill.intervally(100, Duration.ofMinutes(1))))
                .build();
    }

    /**
     * PRODUCTION: 15 attempts per 15 minutes per IP — standard brute-force protection for launch.
     * Reduced from 50 (hackathon testing value) on 2026-04-17 ahead of production launch.
     */
    @Bean(name = "loginBucketSupplier")
    @Primary
    @Profile("prod")
    public Supplier<Bucket> loginBucketSupplierProd() {
        return () -> Bucket.builder()
                .addLimit(Bandwidth.classic(15, Refill.intervally(15, Duration.ofMinutes(15))))
                .build();
    }

    // ── Registration ───────────────────────────────────────────────────────────

    /**
     * DEVELOPMENT/DEFAULT: 50 attempts per 10 minutes — permissive for testing.
     */
    @Bean(name = "registrationBucketSupplier")
    @Profile("!prod")
    public Supplier<Bucket> registrationBucketSupplierDev() {
        return () -> Bucket.builder()
                .addLimit(Bandwidth.classic(50, Refill.intervally(50, Duration.ofMinutes(10))))
                .build();
    }

    /**
     * PRODUCTION: 30 attempts per hour per IP — raised from 3 for hackathon testing (2026-04-13).
     */
    @Bean(name = "registrationBucketSupplier")
    @Primary
    @Profile("prod")
    public Supplier<Bucket> registrationBucketSupplierProd() {
        return () -> Bucket.builder()
                .addLimit(Bandwidth.classic(30, Refill.intervally(30, Duration.ofHours(1))))
                .build();
    }

    // ── Refresh token ──────────────────────────────────────────────────────────

    /**
     * Rate limit for refresh token endpoint: 10 requests per minute per IP.
     * Same limit in dev and prod — refresh is low-volume by design.
     */
    @Bean(name = "refreshBucketSupplier")
    public Supplier<Bucket> refreshBucketSupplier() {
        return () -> Bucket.builder()
                .addLimit(Bandwidth.classic(10, Refill.intervally(10, Duration.ofMinutes(1))))
                .build();
    }

    // ── Search ─────────────────────────────────────────────────────────────────

    /**
     * DEVELOPMENT/DEFAULT: 30 requests per minute per IP.
     */
    @Bean(name = "searchBucketSupplier")
    @Profile("!prod")
    public Supplier<Bucket> searchBucketSupplierDev() {
        return () -> Bucket.builder()
                .addLimit(Bandwidth.classic(30, Refill.intervally(30, Duration.ofMinutes(1))))
                .build();
    }

    /**
     * PRODUCTION: 100 requests per minute per IP — raised from 10 for hackathon testing (2026-04-13).
     */
    @Bean(name = "searchBucketSupplier")
    @Primary
    @Profile("prod")
    public Supplier<Bucket> searchBucketSupplierProd() {
        return () -> Bucket.builder()
                .addLimit(Bandwidth.classic(100, Refill.intervally(100, Duration.ofMinutes(1))))
                .build();
    }

    // ── AI Chat ────────────────────────────────────────────────────────────────

    /**
     * DEVELOPMENT/DEFAULT: 60 requests per minute per IP — permissive for local testing.
     */
    @Bean(name = "aiChatBucketSupplier")
    @Profile("!prod")
    public Supplier<Bucket> aiChatBucketSupplierDev() {
        return () -> Bucket.builder()
                .addLimit(Bandwidth.classic(60, Refill.intervally(60, Duration.ofMinutes(1))))
                .build();
    }

    /**
     * PRODUCTION: 10 requests per minute per VSESSID session (or per IP as fallback).
     *
     * 2026-04-18 change: lowered from 20 → 10 per session after adding the session-cookie gate.
     * Previously 20/min per IP, but NAT users shared one IP bucket.
     * Now each session (30-min TTL cookie) gets its own 10-token bucket, which:
     *   - Is enough for a real booking conversation (greeting + 3-4 exchanges + confirmation).
     *   - Makes credit-burning attacks rotate a new cookie every 30 min (economic friction).
     *   - Protects better than IP-based limits behind Cloudflare NAT proxies.
     */
    @Bean(name = "aiChatBucketSupplier")
    @Primary
    @Profile("prod")
    public Supplier<Bucket> aiChatBucketSupplierProd() {
        return () -> Bucket.builder()
                .addLimit(Bandwidth.classic(10, Refill.intervally(10, Duration.ofMinutes(1))))
                .build();
    }

    // ── Session Init ───────────────────────────────────────────────────────────

    /**
     * Session init bucket: 5 requests per minute per IP.
     *
     * PENTEST-04 / R-RATE-LIMIT: Without this limit, an attacker rotates 2000 VSESSIDs/min,
     * each getting a fresh 10-token ai-chat bucket → 20K effective AI tokens/min per IP.
     * Intentionally the same limit in dev/prod — GET /api/session/init is called once per widget
     * page load, so 5/min is plenty for any real test scenario.
     * Refill.intervally: no partial refill — attacker gets 0 tokens until the window resets.
     */
    @Bean(name = "sessionInitBucketSupplier")
    public Supplier<Bucket> sessionInitBucketSupplier() {
        return () -> Bucket.builder()
                .addLimit(Bandwidth.classic(5, Refill.intervally(5, Duration.ofMinutes(1))))
                .build();
    }

    // ── Booking (IP-level) ─────────────────────────────────────────────────────

    /**
     * DEVELOPMENT/DEFAULT: Booking bucket IP-level — 50 requests per 10 minutes.
     * Permissive for local/E2E testing that chains multiple booking flows.
     */
    @Bean(name = "bookingBucketSupplier")
    @Profile("!prod")
    public Supplier<Bucket> bookingBucketSupplierDev() {
        return () -> Bucket.builder()
                .addLimit(Bandwidth.classic(50, Refill.intervally(50, Duration.ofMinutes(10))))
                .build();
    }

    /**
     * PRODUCTION: Booking bucket IP-level — 10 requests per 10 minutes per IP.
     *
     * PENTEST-02 / R-RATE-LIMIT: Defence-in-depth against calendar DoS even when attacker
     * rotates VSESSID cookies (each valid VSESSID still counts against the shared IP bucket).
     * SessionCookieGateFilter already requires a valid VSESSID; this adds the IP-layer cap.
     */
    @Bean(name = "bookingBucketSupplier")
    @Primary
    @Profile("prod")
    public Supplier<Bucket> bookingBucketSupplierProd() {
        return () -> Bucket.builder()
                .addLimit(Bandwidth.classic(10, Refill.intervally(10, Duration.ofMinutes(10))))
                .build();
    }

    // ── Booking (session-scoped, per VSESSID) ──────────────────────────────────

    /**
     * DEVELOPMENT/DEFAULT: Session-scoped booking bucket — permissive for testing.
     */
    @Bean(name = "bookingSessionBucketSupplier")
    @Profile("!prod")
    public Supplier<Bucket> bookingSessionBucketSupplierDev() {
        return () -> Bucket.builder()
                .addLimit(Bandwidth.classic(30, Refill.intervally(30, Duration.ofMinutes(30))))
                .build();
    }

    /**
     * PRODUCTION: Session-scoped booking bucket — 3 bookings per 30 minutes per VSESSID.
     *
     * PENTEST-02 / R-RATE-LIMIT: Prevents calendar flood from a single session cookie.
     * Works synergistically with bookingBucketSupplier (IP-level): forces attacker to
     * rotate both IPs AND sessions AND wait 30 min between booking attempts.
     * Real users (1-3 bookings per session) are not affected.
     * Refill.intervally: no partial refill during the 30-min window — 3 bookings, then wait.
     */
    @Bean(name = "bookingSessionBucketSupplier")
    @Primary
    @Profile("prod")
    public Supplier<Bucket> bookingSessionBucketSupplierProd() {
        return () -> Bucket.builder()
                .addLimit(Bandwidth.classic(3, Refill.intervally(3, Duration.ofMinutes(30))))
                .build();
    }

    // ── Admin ──────────────────────────────────────────────────────────────────

    /**
     * DEVELOPMENT/DEFAULT: Admin bucket — 1000 req/min per IP.
     * Permissive for local testing and dashboard development; no test suite should
     * need to hammer /api/admin/** at the production rate of 30/min.
     */
    @Bean(name = "adminBucketSupplier")
    @Profile("!prod")
    public Supplier<Bucket> adminBucketSupplierDev() {
        return () -> Bucket.builder()
                .addLimit(Bandwidth.classic(1000, Refill.intervally(1000, Duration.ofMinutes(1))))
                .build();
    }

    /**
     * PRODUCTION: Admin bucket — 30 req/min per IP.
     *
     * ADMIN-02 / R-RATE-LIMIT: A valid ADMINISTRATOR token was previously subject only to the
     * general bucket (2000/min), enabling full-platform PII exfiltration at 2000 req/min with
     * no throttling signal. 30/min is sufficient for legitimate dashboard use (pagination,
     * user lookups, company detail) and is far below any meaningful harvesting threshold.
     * Refill.intervally: no partial refill — burst then hard stop.
     */
    @Bean(name = "adminBucketSupplier")
    @Primary
    @Profile("prod")
    public Supplier<Bucket> adminBucketSupplierProd() {
        return () -> Bucket.builder()
                .addLimit(Bandwidth.classic(30, Refill.intervally(30, Duration.ofMinutes(1))))
                .build();
    }

    // ── Billing Mutations ──────────────────────────────────────────────────

    /**
     * DEVELOPMENT/DEFAULT: Billing mutation bucket — 60 req/hour per IP.
     * Permissive for local testing (20 cancel/reactivate/change-plan cycles per hour).
     */
    @Bean(name = "billingMutationBucketSupplier")
    @Profile("!prod")
    public Supplier<Bucket> billingMutationBucketSupplierDev() {
        return () -> Bucket.builder()
                .addLimit(Bandwidth.classic(60, Refill.intervally(60, Duration.ofHours(1))))
                .build();
    }

    /**
     * PRODUCTION: Billing mutation bucket — 5 req/hour per IP.
     *
     * PENTEST-B08: Billing mutation endpoints (cancel, reactivate, change-plan) previously
     * fell through to the general bucket (2000/min prod), enabling cancel+reactivate spam
     * and potential billing cycle manipulation when combined with B04/B05/B07 exploits.
     * 5/hour is sufficient for legitimate owner use (one plan change + reactivation test)
     * while blocking rapid-fire cancel/reactivate loops that amplify B04 free-access attack.
     * Refill.intervally: no partial refill — 5 actions, then hard stop for full hour.
     */
    @Bean(name = "billingMutationBucketSupplier")
    @Primary
    @Profile("prod")
    public Supplier<Bucket> billingMutationBucketSupplierProd() {
        return () -> Bucket.builder()
                .addLimit(Bandwidth.classic(5, Refill.intervally(5, Duration.ofHours(1))))
                .build();
    }

    // ── SaaS Billing Webhook ───────────────────────────────────────────────────

    /**
     * V3-08: Webhook endpoint rate limit — 100 req/min per source IP.
     *
     * /api/saas/subscription/webhook is {@code permitAll} (no JWT) — MP calls it server-to-server.
     * Without this bucket, a forged MP callback flood hits the HMAC verification path at the general
     * bucket rate (2000/min prod), wasting CPU and potentially triggering DB row locks at scale.
     * 100/min is well above the normal MP retry cadence (5-6 retries over 24h) but blocks bulk DoS.
     * Same limit in dev/prod — the webhook is not exercised by the E2E suite, so dev headroom unused.
     */
    @Bean(name = "webhookBucketSupplier")
    public Supplier<Bucket> webhookBucketSupplier() {
        return () -> Bucket.builder()
                .addLimit(Bandwidth.classic(100, Refill.intervally(100, Duration.ofMinutes(1))))
                .build();
    }

    // ── WhatsApp Webhook ──────────────────────────────────────────────────────

    /**
     * WAB P1-2 (2026-04-23): WhatsApp webhook rate limit — 100 req/min per source IP.
     *
     * /api/whatsapp/webhook is permitAll (Meta server-to-server). Defense-in-depth:
     * an attacker with the appSecret can flood HMAC + bounded executor + Anthropic API at
     * 2000/min (general bucket) without this limit. 100/min is above Meta's delivery cadence
     * while stopping bulk flooding. Same limit dev/prod — WA not exercised by E2E.
     *
     * Separate bean from webhookBucketSupplier (MP) so WA and MP webhook budgets are
     * independent: an MP callback flood doesn't drain the WA bucket and vice versa.
     */
    @Bean(name = "waWebhookBucketSupplier")
    public Supplier<Bucket> waWebhookBucketSupplier() {
        return () -> Bucket.builder()
                .addLimit(Bandwidth.classic(100, Refill.intervally(100, Duration.ofMinutes(1))))
                .build();
    }

    // ── Data Export ───────────────────────────────────────────────────────────

    /**
     * DEVELOPMENT/DEFAULT: Data export bucket — 100 requests/hour per userId.
     * Permissive for local testing (unit tests hit the endpoint multiple times per run).
     *
     * Keyed by userId (not IP) in RateLimitFilter — IP rotation must not bypass this limit.
     * Each export triggers 5 DB queries (UserAccount + ClientProfile + AppointmentClient +
     * CompanyConsumerLink + ConsentRecord) — at 2000/min (general bucket) this is a DoS
     * vector against the shared MySQL instance. 3/hour in prod is the Art. 14 Ley 25.326
     * "free every 6 months" spirit: 3 retries/hour is generous but not abusable.
     */
    @Bean(name = "dataExportBucketSupplier")
    @Profile("!prod")
    public Supplier<Bucket> dataExportBucketSupplierDev() {
        return () -> Bucket.builder()
                .addLimit(Bandwidth.classic(100, Refill.intervally(100, Duration.ofHours(1))))
                .build();
    }

    /**
     * PRODUCTION: Data export bucket — 3 requests/hour per userId.
     *
     * FIX-F-HIGH-1 (R-phase 2026-04-24): /api/account/export-my-data previously fell through
     * to the general bucket (2000/min). Each export triggers multi-join DB fan-out (5 queries).
     * At 2000/min = 33 DB fan-out queries/second from a single authenticated user — DoS vector
     * against shared MySQL in a multi-tenant setup. 3/hour aligns with Art. 14 Ley 25.326
     * intent (gratuito = reasonable use, not automated hammering).
     * Keyed by userId (not IP): IP rotation does not bypass this limit.
     */
    @Bean(name = "dataExportBucketSupplier")
    @Primary
    @Profile("prod")
    public Supplier<Bucket> dataExportBucketSupplierProd() {
        return () -> Bucket.builder()
                .addLimit(Bandwidth.classic(3, Refill.intervally(3, Duration.ofHours(1))))
                .build();
    }

    // ── Booking Form Submit (per authenticated user + company) ─────────────────

    /**
     * DEVELOPMENT/DEFAULT: Form submit bucket — 100 submissions/hour per userId+companyId.
     * Permissive for local testing (E2E chains multiple form submissions per run).
     *
     * Keyed by userId+companyId (not IP) in RateLimitFilter — IP rotation must not bypass.
     * SEC-FORM-FLOOD (2026-05-06): endpoint creates a BookingFormSubmission row per call;
     * without a per-user limit an authenticated attacker can flood DB. Requires valid JWT.
     */
    @Bean(name = "formSubmitBucketSupplier")
    @Profile("!prod")
    public Supplier<Bucket> formSubmitBucketSupplierDev() {
        return () -> Bucket.builder()
                .addLimit(Bandwidth.classic(100, Refill.intervally(100, Duration.ofHours(1))))
                .build();
    }

    /**
     * PRODUCTION: Form submit bucket — 10 submissions/hour per userId+companyId.
     *
     * SEC-FORM-FLOOD (2026-05-06): POST /api/public/companies/{username}/booking-form/submit
     * creates one BookingFormSubmission row per call. An authenticated attacker can loop
     * submissions to bloat the DB and slow existsByCompanyAndClientWithConfirmedAppointment queries.
     * 10/hour is generous for a real client (1-2 form submissions per visit) while blocking floods.
     * Keyed by userId+companyId: one user cannot flood one company but can submit to multiple.
     * Fallback to IP if no valid JWT (request will be rejected by Spring Security anyway).
     */
    @Bean(name = "formSubmitBucketSupplier")
    @Primary
    @Profile("prod")
    public Supplier<Bucket> formSubmitBucketSupplierProd() {
        return () -> Bucket.builder()
                .addLimit(Bandwidth.classic(10, Refill.intervally(10, Duration.ofHours(1))))
                .build();
    }

    // ── General ────────────────────────────────────────────────────────────────

    /**
     * DEVELOPMENT/DEFAULT: 5000/min per IP — plenty of headroom for E2E test suites.
     * E2E runs 340+ tests from the same localhost IP; 500/min was exhausted causing
     * BOOK-010 and EVT-001 to fail with HTTP 429.
     */
    @Bean(name = "generalBucketSupplier")
    @Profile("!prod")
    public Supplier<Bucket> generalBucketSupplierDev() {
        return () -> Bucket.builder()
                .addLimit(Bandwidth.classic(5000, Refill.intervally(5000, Duration.ofMinutes(1))))
                .build();
    }

    /**
     * PRODUCTION: 2000/min per IP — raised from 500 for hackathon testing (2026-04-13).
     * Covers all general API requests (dashboards, appointments, etc.).
     */
    @Bean(name = "generalBucketSupplier")
    @Primary
    @Profile("prod")
    public Supplier<Bucket> generalBucketSupplierProd() {
        return () -> Bucket.builder()
                .addLimit(Bandwidth.classic(2000, Refill.intervally(2000, Duration.ofMinutes(1))))
                .build();
    }
}
