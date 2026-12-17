package com.vinda.vinda.filter;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bucket;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;

/**
 * Filter to apply rate limiting to HTTP requests.
 * Uses Bucket4j to enforce rate limits per IP address (and per VSESSID cookie for AI chat).
 *
 * Each key (IP or cookie) gets its own independent Bucket instance (created via Supplier beans).
 * The bucket cache has a max size guard to prevent memory exhaustion from spoofing attacks.
 *
 * DISABLED for test profile to allow fast test execution.
 *
 * FIX DEEP-REVIEW (2026-04-01): Previously stored the SAME Bucket singleton for all IPs
 * (computeIfAbsent returned the shared bean). Now uses Supplier<Bucket> to create
 * independent Bucket instances per IP. Also added max-size eviction to prevent OOM.
 *
 * FIX MEDIUM-REVIEW (2026-04-01): Replaced ConcurrentHashMap + nuclear .clear() with
 * Caffeine cache. Entries expire automatically after 1 hour (TTL), so inactive IPs are
 * evicted gradually instead of wiping all active buckets at once under attack.
 *
 * 2026-04-18: AI chat rate limit now keyed by VSESSID cookie value (not IP) so that
 * users behind NAT/CGNAT share 10 req/min per session instead of per shared IP.
 * Fallback to IP if cookie is absent (defence-in-depth: should not happen if
 * SessionCookieGateFilter is running, but we don't assume filter order is guaranteed).
 *
 * 2026-04-18 (PENTEST-04 + R-RATE-LIMIT audit): Added dedicated buckets for:
 *   - /api/session/init          → sessionInitBucketSupplier (5/min, CRÍTICO)
 *   - /api/ai/create-appointment → bookingSessionBucketSupplier (3/30min VSESSID) + bookingBucketSupplier (IP fallback)
 *   - /api/auth/resend-verification → shares loginBucket (SMTP cost protection)
 *   - /api/ai/onboarding-chat    → shares aiChatBucket (AI credit abuse protection)
 *   - /api/ai/** (public data)   → shares searchBucket (enumeration protection)
 *   - /api/payments/create-preference → shares loginBucket (MP quota protection)
 *
 * SEC-FORM-FLOOD (2026-05-06): Added dedicated formSubmitBucketSupplier keyed by
 * userId+companyId for POST /api/public/companies/{username}/booking-form/submit.
 */
@Slf4j
@Component
@Order(1) // Execute before authentication filter
@Profile("!test") // Disable in test profile
public class RateLimitFilter extends OncePerRequestFilter {

    private final Supplier<Bucket> loginBucketSupplier;
    private final Supplier<Bucket> registrationBucketSupplier;
    private final Supplier<Bucket> refreshBucketSupplier;
    private final Supplier<Bucket> searchBucketSupplier;
    private final Supplier<Bucket> generalBucketSupplier;
    private final Supplier<Bucket> aiChatBucketSupplier;
    // PENTEST-04: session init must have its own strict bucket (5/min) to block VSESSID rotation attacks.
    private final Supplier<Bucket> sessionInitBucketSupplier;
    // PENTEST-02: booking has two layers — IP-level (bookingBucketSupplier) + session-level (bookingSessionBucketSupplier).
    private final Supplier<Bucket> bookingBucketSupplier;
    private final Supplier<Bucket> bookingSessionBucketSupplier;
    // ADMIN-02: dedicated admin bucket (30/min prod) — prevents data harvesting with a compromised
    // ADMINISTRATOR token that previously fell through to the general bucket (2000/min).
    private final Supplier<Bucket> adminBucketSupplier;
    // PENTEST-B08: dedicated billing mutation bucket (5/hour prod) — prevents cancel+reactivate spam
    // and billing cycle manipulation that amplifies B04/B05/B07 exploits.
    private final Supplier<Bucket> billingMutationBucketSupplier;
    // V3-08: webhook endpoint rate-limit — 100/min per IP. permitAll path; without this a forged
    // MP callback flood bypasses JWT auth and hits HMAC + DB row-lock code at 2000/min (general bucket).
    private final Supplier<Bucket> webhookBucketSupplier;
    // WAB P1-2 (2026-04-23): dedicated WA webhook bucket — 100/min per IP.
    // Separate from webhookBucketSupplier (MP) so that an MP callback flood doesn't drain the WA budget.
    // See RateLimitConfig.waWebhookBucketSupplier for sizing rationale.
    private final Supplier<Bucket> waWebhookBucketSupplier;
    // FIX-F-HIGH-1 (R-phase 2026-04-24): dedicated data export bucket keyed by userId (not IP).
    // /export-my-data triggers 5 DB fan-out queries per call — at the general bucket (2000/min) it is
    // a DoS vector against the shared MySQL. 3/hour prod enforces Art. 14 Ley 25.326 intent.
    // Keying by userId prevents bypass via IP rotation. See RateLimitConfig.dataExportBucketSupplier.
    private final Supplier<Bucket> dataExportBucketSupplier;
    // SEC-FORM-FLOOD (2026-05-06): dedicated form-submit bucket keyed by userId+companyId.
    // POST /api/public/companies/{username}/booking-form/submit creates one DB row per call;
    // an authenticated attacker can flood the DB. 10/hour prod per userId+companyId caps blast radius.
    // Keyed by userId+companyId: prevents one user from flooding a single company.
    private final Supplier<Bucket> formSubmitBucketSupplier;

    /**
     * Caffeine cache for per-IP Bucket instances.
     * - maximumSize(10_000): caps memory usage; LRU eviction when full.
     * - expireAfterWrite(1h): inactive IPs are evicted gradually (no nuclear .clear()).
     */
    private final Cache<String, Bucket> bucketCache = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterWrite(1, TimeUnit.HOURS)
            .build();

    // W2-RT-01 (2026-05-08 audit): only trust X-Real-IP when remoteAddr is a known proxy.
    // Default = localhost only. In prod, set TRUSTED_PROXY_IPS env var to Caddy's container IP.
    @Value("${vinda.security.trusted-proxies:127.0.0.1,::1}")
    private String trustedProxiesRaw;

    private List<String> getTrustedProxies() {
        return Arrays.asList(trustedProxiesRaw.split(",")).stream()
                .map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    public RateLimitFilter(
            @Qualifier("loginBucketSupplier") Supplier<Bucket> loginBucketSupplier,
            @Qualifier("registrationBucketSupplier") Supplier<Bucket> registrationBucketSupplier,
            @Qualifier("refreshBucketSupplier") Supplier<Bucket> refreshBucketSupplier,
            @Qualifier("searchBucketSupplier") Supplier<Bucket> searchBucketSupplier,
            @Qualifier("generalBucketSupplier") Supplier<Bucket> generalBucketSupplier,
            @Qualifier("aiChatBucketSupplier") Supplier<Bucket> aiChatBucketSupplier,
            @Qualifier("sessionInitBucketSupplier") Supplier<Bucket> sessionInitBucketSupplier,
            @Qualifier("bookingBucketSupplier") Supplier<Bucket> bookingBucketSupplier,
            @Qualifier("bookingSessionBucketSupplier") Supplier<Bucket> bookingSessionBucketSupplier,
            @Qualifier("adminBucketSupplier") Supplier<Bucket> adminBucketSupplier,
            @Qualifier("billingMutationBucketSupplier") Supplier<Bucket> billingMutationBucketSupplier,
            @Qualifier("webhookBucketSupplier") Supplier<Bucket> webhookBucketSupplier,
            @Qualifier("waWebhookBucketSupplier") Supplier<Bucket> waWebhookBucketSupplier,
            @Qualifier("dataExportBucketSupplier") Supplier<Bucket> dataExportBucketSupplier,
            @Qualifier("formSubmitBucketSupplier") Supplier<Bucket> formSubmitBucketSupplier) {
        this.loginBucketSupplier = loginBucketSupplier;
        this.registrationBucketSupplier = registrationBucketSupplier;
        this.refreshBucketSupplier = refreshBucketSupplier;
        this.searchBucketSupplier = searchBucketSupplier;
        this.generalBucketSupplier = generalBucketSupplier;
        this.aiChatBucketSupplier = aiChatBucketSupplier;
        this.sessionInitBucketSupplier = sessionInitBucketSupplier;
        this.bookingBucketSupplier = bookingBucketSupplier;
        this.bookingSessionBucketSupplier = bookingSessionBucketSupplier;
        this.adminBucketSupplier = adminBucketSupplier;
        this.billingMutationBucketSupplier = billingMutationBucketSupplier;
        this.webhookBucketSupplier = webhookBucketSupplier;
        this.waWebhookBucketSupplier = waWebhookBucketSupplier;
        this.dataExportBucketSupplier = dataExportBucketSupplier;
        this.formSubmitBucketSupplier = formSubmitBucketSupplier;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {

        String clientIp = getClientIpAddress(request);
        String path = request.getRequestURI();

        // Determine which rate limit to apply based on endpoint
        Bucket bucket = getBucketForPath(path, clientIp, request);

        // Try to consume a token from the bucket
        if (!bucket.tryConsume(1)) {
            log.warn("Rate limit exceeded for IP: {} on path: {}", clientIp, path);
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setContentType("application/json");
            // Retry-After: 60 — standard MP webhook retry backoff (V3-08). Also useful for other
            // endpoints; 60s is a conservative value that works for all current bucket windows.
            response.setHeader("Retry-After", "60");
            response.getWriter().write(
                "{\"error\":\"Too Many Requests\",\"message\":\"Rate limit exceeded. Please try again later.\",\"code\":\"RATE_LIMIT_EXCEEDED\"}"
            );
            return;
        }

        filterChain.doFilter(request, response);
    }

    /**
     * Get the appropriate rate limit bucket for the given path, IP, and request.
     * Uses per-IP buckets for most endpoints. For AI chat and bookings, uses VSESSID cookie
     * (per-session) as the primary key, with IP as fallback.
     *
     * Caffeine.get(key, fn) is equivalent to ConcurrentHashMap.computeIfAbsent
     * but is thread-safe and backed by Caffeine's eviction policy.
     *
     * Note: auth paths use path.contains() (legacy) while new paths use path.equals()
     * to prevent bypass via path suffix (e.g. /api/session/init/extra).
     */
    private Bucket getBucketForPath(String path, String clientIp, HttpServletRequest request) {
        if (path.contains("/api/auth/forgot-password") || path.contains("/api/auth/reset-password")) {
            return bucketCache.get("login:" + clientIp, k -> loginBucketSupplier.get());
        } else if (path.contains("/api/auth/login")) {
            return bucketCache.get("login:" + clientIp, k -> loginBucketSupplier.get());
        } else if (path.contains("/api/auth/google")) {
            // REVIEW-4 fix: Google OAuth is an authentication endpoint and must be subject
            // to the same strict login rate limit (not the permissive general bucket).
            // Without this, an attacker can attempt token replay at 500 req/min.
            return bucketCache.get("login:" + clientIp, k -> loginBucketSupplier.get());
        } else if (path.equals("/api/auth/consumer-register")) {
            // BP-02 2026-04-20: Consumer register falls under login bucket (15/min per IP in prod).
            // OTP generation triggers bcrypt.encode (~100ms each); at general bucket (2000/min)
            // an attacker can queue 200 CPU-seconds/min per IP. Login bucket caps blast radius.
            return bucketCache.get("login:" + clientIp, k -> loginBucketSupplier.get());
        } else if (path.equals("/api/auth/consumer-verify-otp")) {
            // BP-02 2026-04-20: OTP verification is bcrypt-heavy (matches() ~100ms each).
            // Exact match (not contains) prevents bypass via /api/auth/consumer-verify-otp/anything.
            // Login bucket (15/min per IP in prod) limits brute-force window: at 6-digit OTP
            // (900K possibilities) 15 attempts/min yields negligible success probability.
            return bucketCache.get("login:" + clientIp, k -> loginBucketSupplier.get());
        } else if (path.contains("/api/auth/register") || path.contains("/api/auth/register-owner")) {
            return bucketCache.get("register:" + clientIp, k -> registrationBucketSupplier.get());
        } else if (path.equals("/api/owner/business-onboarding/wizard")) {
            // Refactor 2026-05-06 (flujo único de registro, Q1=A): el wizard se movió de
            // /api/public/business-onboarding/wizard → /api/owner/business-onboarding/wizard
            // (ahora requiere JWT). Mantenemos el rate limit en registrationBucket porque
            // el endpoint sigue creando recursos pesados (Company + UserRoleAssignment + DB writes)
            // y un atacante autenticado con muchos JWT válidos podría intentar mass-creation.
            // R-2 spirit aplicable post-refactor: registrationBucketSupplier = 30/h prod.
            // Exact match (path.equals): prevents bypass via /wizard/suffix.
            return bucketCache.get("register:" + clientIp, k -> registrationBucketSupplier.get());
        } else if (path.contains("/api/auth/refresh")) {
            return bucketCache.get("refresh:" + clientIp, k -> refreshBucketSupplier.get());
        } else if (path.equals("/api/auth/resend-verification")
                || path.equals("/api/auth/resend-verification-code")) {
            // R-RATE-LIMIT: Share the login bucket (15/15min per IP in prod).
            // Exact match prevents bypass. Service layer has per-account cooldown;
            // this adds IP-level protection against SMTP cost attacks from a single IP.
            // 2026-05-16: /resend-verification-code alias added for the new 6-digit flow.
            return bucketCache.get("login:" + clientIp, k -> loginBucketSupplier.get());
        } else if (path.equals("/api/auth/verify-email-code")) {
            // 2026-05-16: 6-digit code verification endpoint.
            // Login bucket (15/15min per IP) prevents brute-force code attacks from a single IP.
            // Combined with the service-layer MAX_ATTEMPTS=5 per token and 15-min TTL, total
            // brute-force surface is ~5×15 = 75 guesses per 15min per IP against 1M codes — negligible.
            // Exact match (path.equals) prevents bypass via path suffix.
            return bucketCache.get("login:" + clientIp, k -> loginBucketSupplier.get());
        } else if (path.equals("/api/auth/accept-legal")) {
            // MEDIUM-2 (R-phase 2026-04-24): Share login bucket (15/min per IP).
            // Previously fell to the general bucket (2000/min). An authenticated user calling
            // accept-legal > 15/min is anomalous behavior — this caps DB write amplification
            // from a valid JWT holder. Exact match prevents bypass via path suffix.
            return bucketCache.get("login:" + clientIp, k -> loginBucketSupplier.get());
        } else if (path.startsWith("/api/search")) {
            return bucketCache.get("search:" + clientIp, k -> searchBucketSupplier.get());
        } else if (path.equals("/api/ai/chat") || path.startsWith("/api/ai/chat/")) {
            // 2026-04-18: Rate-limit by VSESSID cookie so NAT users (shared IP) each get
            // their own 10/min budget. Fallback to IP if cookie absent (should not happen
            // in normal flow since SessionCookieGateFilter blocks cookieless requests first).
            String vsessid = extractVsessid(request);
            String rateLimitKey = (vsessid != null)
                    ? "ai-chat:sess:" + vsessid   // Primary: per session
                    : "ai-chat:ip:" + clientIp;   // Fallback: per IP (defence-in-depth)
            return bucketCache.get(rateLimitKey, k -> aiChatBucketSupplier.get());
        } else if (path.equals("/api/session/init")) {
            // PENTEST-04 / R-RATE-LIMIT: 5/min per IP.
            // Exact match (not contains) prevents bypass via /api/session/init/anything.
            // Without this, an attacker rotates 2000 VSESSIDs/min → each gets a fresh 10-token
            // ai-chat bucket → 20K effective AI tokens/min per IP (session-rotation amplification).
            return bucketCache.get("session-init:" + clientIp, k -> sessionInitBucketSupplier.get());
        } else if (path.equals("/api/ai/create-appointment")) {
            // PENTEST-02 / R-RATE-LIMIT: Dual-layer booking protection.
            // Layer 1 (session-scoped): 3 bookings per 30 min per VSESSID — primary defence.
            // Layer 2 (IP-scoped): fallback when VSESSID absent (should not happen: SessionCookieGateFilter
            // rejects cookieless requests, but we don't assume filter ordering is guaranteed).
            String vsessid = extractVsessid(request);
            if (vsessid != null) {
                return bucketCache.get("booking:sess:" + vsessid, k -> bookingSessionBucketSupplier.get());
            }
            // No VSESSID: fall back to IP-level booking bucket (defence-in-depth).
            return bucketCache.get("booking:ip:" + clientIp, k -> bookingBucketSupplier.get());
        } else if (path.equals("/api/ai/onboarding-chat")) {
            // R-RATE-LIMIT: Share ai-chat bucket (10/min per IP in prod).
            // Requires OWNER JWT (enforced by @PreAuthorize), but a stolen JWT enables
            // credit-burn attacks at 2000/min (general bucket). Per-IP limit caps blast radius.
            return bucketCache.get("ai-chat:ip:" + clientIp, k -> aiChatBucketSupplier.get());
        } else if (path.startsWith("/api/ai/") && !path.equals("/api/ai/chat")
                && !path.startsWith("/api/ai/chat/")
                && !path.equals("/api/ai/create-appointment")
                && !path.equals("/api/ai/onboarding-chat")) {
            // R-RATE-LIMIT: Public AI data endpoints (company-info, services, available-slots).
            // Share search bucket (100/min per IP in prod) — prevents bulk company enumeration
            // by iterating companyId. Data is public by design; 100/min is plenty for widget
            // (widget loads all 3 endpoints per page load = 3 tokens per visit).
            return bucketCache.get("search:" + clientIp, k -> searchBucketSupplier.get());
        } else if (path.equals("/api/payments/create-preference")) {
            // R-RATE-LIMIT: Share login bucket (15/15min per IP in prod).
            // Requires authenticated CLIENT JWT, but 2000/min (general) could hit MP API quotas
            // causing 503s for real users. Exact match prevents path-traversal bypass.
            return bucketCache.get("login:" + clientIp, k -> loginBucketSupplier.get());
        } else if (path.startsWith("/api/admin/")) {
            // ADMIN-02: Dedicated admin bucket (30/min prod, 1000/min dev).
            // Must be checked BEFORE the general bucket fallthrough.
            // Without this, a compromised ADMINISTRATOR token hits the general bucket (2000/min)
            // enabling full-platform PII exfiltration with no throttle signal.
            return bucketCache.get("admin:" + clientIp, k -> adminBucketSupplier.get());
        } else if (path.equals("/api/whatsapp/webhook")) {
            // WAB P1-2 (2026-04-23): WA webhook rate-limit — 100/min per IP.
            // permitAll endpoint (Meta server-to-server). Defense-in-depth: an attacker who
            // obtains the appSecret can flood HMAC + async executor + Anthropic API at 2000/min
            // (general bucket) without this limit. Separate cache key "wa-webhook:" keeps budget
            // independent of the MP payments webhook ("webhook:") so floods don't cross-drain.
            return bucketCache.get("wa-webhook:" + clientIp, k -> waWebhookBucketSupplier.get());
        } else if (path.equals("/api/saas/subscription/webhook")) {
            // V3-08: webhook path rate-limited to prevent DoS amplification via forged MP callbacks.
            // permitAll endpoint — no JWT auth — MP calls it server-to-server. Without this bucket,
            // flood of forged callbacks hits HMAC + DB row-lock code at 2000/min (general bucket rate).
            // 100/min: well above normal MP retry cadence (5-6 retries/24h) while blocking bulk DoS.
            // Retry-After header is NOT set here (filter layer); MP itself handles retry backoff.
            return bucketCache.get("webhook:" + clientIp, k -> webhookBucketSupplier.get());
        } else if (path.equals("/api/owner/billing/cancel")
                || path.equals("/api/owner/billing/reactivate")
                || path.equals("/api/owner/billing/change-plan")) {
            // PENTEST-B08: Billing mutation bucket (5/hour prod, 60/hour dev).
            // Exact match (not startsWith) prevents bypass via /api/owner/billing/cancel/anything.
            // Previously these fell through to the general bucket (2000/min prod), enabling
            // cancel+reactivate spam that amplifies B04/B05/B07 billing-cycle exploits.
            // 5/hour is sufficient for legitimate owner use while blocking rapid-fire loops.
            return bucketCache.get("billing:" + clientIp, k -> billingMutationBucketSupplier.get());
        } else if (path.equals("/api/account/export-my-data")) {
            // FIX-F-HIGH-1 (R-phase 2026-04-24): userId-keyed dedicated bucket (3/hour prod).
            // Each export = 5 DB fan-out queries — at the general bucket (2000/min) this is a DoS
            // vector against shared MySQL from a single authenticated user. Keying by userId (not IP)
            // prevents bypass via IP rotation. Fallback to IP if no Bearer token present (request
            // will be rejected by Spring Security downstream anyway for missing auth).
            // JWT subject is extracted without signature validation — keying only, not auth.
            String exportKey = extractJwtSubject(request);
            String cacheKey = (exportKey != null)
                    ? "data-export:user:" + exportKey
                    : "data-export:ip:" + clientIp; // fallback: auth filter will reject invalid JWT
            return bucketCache.get(cacheKey, k -> dataExportBucketSupplier.get());
        } else if (path.matches("/api/public/companies/[^/]+/booking-form/submit")) {
            // SEC-FORM-FLOOD (2026-05-06): Form submit rate-limited by userId+companyId.
            // POST creates one BookingFormSubmission row per call — an authenticated attacker
            // can flood DB with submissions. 10/hour prod per userId+companyUsername is generous
            // for real clients (1-2 submissions per visit) while blocking automated floods.
            // Key format: "form-submit:user:{userId}:company:{companyUsername}".
            // Keyed by userId (not IP): IP rotation does not bypass this limit.
            // Fallback to IP if no valid JWT (Spring Security rejects the request downstream anyway).
            String jwtSub = extractJwtSubject(request);
            // Extract companyUsername from path: /api/public/companies/{username}/booking-form/submit
            String[] pathSegments = path.split("/");
            // pathSegments: ["", "api", "public", "companies", "{username}", "booking-form", "submit"]
            String companyUsername = (pathSegments.length >= 5) ? pathSegments[4] : "unknown";
            String formSubmitKey = (jwtSub != null)
                    ? "form-submit:user:" + jwtSub + ":company:" + companyUsername
                    : "form-submit:ip:" + clientIp; // fallback: auth filter will reject missing JWT
            return bucketCache.get(formSubmitKey, k -> formSubmitBucketSupplier.get());
        } else if (path.equals("/api/integrations/paypal/connect")) {
            // M1 MEDIUM (R-phase 2026-05-11): PayPal connect falls to the login bucket (15/15min per IP).
            // This endpoint dispatches an external call to the PayPal Developer API that consumes OAuth
            // quota per invocation. At the general bucket (2000/min) an attacker can brute-force
            // OAuth credentials AND exhaust PayPal API quota causing legitimate users to get 503s.
            // Same rate as /api/auth/login — both are "credential operations with external cost".
            // Exact match (path.equals): prevents bypass via /api/integrations/paypal/connect/suffix.
            return bucketCache.get("login:" + clientIp, k -> loginBucketSupplier.get());
        } else if (path.equals("/api/integrations/mercadopago/pending-payments")) {
            // M1 MEDIUM (R-phase 2026-05-11): MP pending-payments falls to the search bucket (100/min).
            // GET without side effects — no external API call, no DB write. 100/min is generous
            // for legitimate owner polling while blocking enumeration of payment status at scale.
            // Search bucket: same policy as other public-read endpoints (/api/search, /api/ai/** data).
            // Exact match (path.equals): prevents bypass via path suffix.
            return bucketCache.get("search:" + clientIp, k -> searchBucketSupplier.get());
        } else if (path.equals("/api/auth/invitation-verify")) {
            // Frente 11 (token enumeration), 2026-05-16: UUID v4 has 122-bit entropy → full
            // brute-force is computationally infeasible, but a dedicated rate-limit caps the
            // window and surfaces alerting signals. Shares the "login" bucket (15/15min per IP
            // prod) — same policy as other pre-auth endpoints (login, forgot-password,
            // resend-verification). Exact match prevents bypass via path suffix.
            return bucketCache.get("login:" + clientIp, k -> loginBucketSupplier.get());
        } else if (path.equals("/api/owner/payment-readiness")) {
            // M1 MEDIUM (R-phase 2026-05-11): payment-readiness falls to the search bucket (100/min).
            // GET without side effects — returns a boolean flag indicating if the owner has completed
            // payment setup. At the general bucket (2000/min) an attacker could scrape this flag
            // for all owners to build a list of "payment-configured accounts" for targeted attacks.
            // Exact match (path.equals): prevents bypass via path suffix.
            return bucketCache.get("search:" + clientIp, k -> searchBucketSupplier.get());
        } else {
            // SEC-05: /ws/** WebSocket handshakes fall through to the general bucket.
            // Each WS upgrade is a single HTTP request — 500 req/min (prod) is sufficient
            // for legitimate users and still blocks connection-flood attacks.
            return bucketCache.get("general:" + clientIp, k -> generalBucketSupplier.get());
        }
    }

    /**
     * Extracts the VSESSID cookie value from the request.
     * Returns null if the cookie is absent or blank.
     *
     * Used to key the AI chat and booking rate-limit buckets per session instead of per IP,
     * so multiple users on the same NAT address each get independent limits.
     */
    private String extractVsessid(HttpServletRequest request) {
        if (request.getCookies() == null) return null;
        for (Cookie c : request.getCookies()) {
            if (SessionCookieGateFilter.COOKIE_NAME.equals(c.getName())) {
                String val = c.getValue();
                return (val != null && !val.isBlank()) ? val : null;
            }
        }
        return null;
    }

    /**
     * Extracts the JWT subject ('sub' claim) from the Authorization Bearer header.
     * Does NOT validate the token signature — used only for rate-limit cache keying.
     * Spring Security's JwtAuthenticationFilter validates the signature on every request
     * downstream; invalid tokens are rejected before reaching any controller.
     *
     * Returns null if: header absent, not a Bearer token, or JWT payload is malformed.
     *
     * FIX-F-HIGH-1: Used to key the data-export rate-limit bucket by userId rather than IP,
     * so attackers cannot bypass the limit via IP rotation (a real user has one userId).
     * SEC-FORM-FLOOD (2026-05-06): also used to key form-submit bucket by userId+companyId.
     */
    private String extractJwtSubject(HttpServletRequest request) {
        String authHeader = request.getHeader("Authorization");
        if (authHeader == null || !authHeader.startsWith("Bearer ")) return null;
        String token = authHeader.substring(7);
        String[] parts = token.split("\\.");
        if (parts.length != 3) return null;
        try {
            // JWT payload is the second part, Base64URL-encoded (no padding)
            byte[] payloadBytes = Base64.getUrlDecoder().decode(parts[1]);
            String payload = new String(payloadBytes, StandardCharsets.UTF_8);
            // Simple string search for "sub":"..." — avoids JSON library dependency in filter
            int subIdx = payload.indexOf("\"sub\":");
            if (subIdx < 0) return null;
            int start = payload.indexOf('"', subIdx + 6);
            if (start < 0) return null;
            int end = payload.indexOf('"', start + 1);
            if (end < 0) return null;
            String subject = payload.substring(start + 1, end);
            return subject.isBlank() ? null : subject;
        } catch (Exception e) {
            // Malformed Base64 or unexpected payload format — fallback to IP keying
            return null;
        }
    }

    /**
     * Extract the real client IP address.
     *
     * Priority order (most trustworthy first):
     * 1. CF-Connecting-IP — set by Cloudflare, cannot be spoofed when behind CF
     * 2. X-Real-IP       — only trusted when remoteAddr is in vinda.security.trusted-proxies
     *                      (W2-RT-01: without this check, any client can spoof the header)
     * 3. RemoteAddr      — TCP-level, safe when no proxy in front
     *
     * X-Forwarded-For is intentionally NOT used as primary source because it is
     * a client-controlled header that can be spoofed to bypass rate limiting.
     */
    private String getClientIpAddress(HttpServletRequest request) {
        // Cloudflare sets CF-Connecting-IP to the real client IP (cannot be forged)
        String cfConnectingIp = request.getHeader("CF-Connecting-IP");
        if (cfConnectingIp != null && !cfConnectingIp.isBlank()) {
            return cfConnectingIp.trim();
        }

        // W2-RT-01 (2026-05-08 audit): only accept X-Real-IP when the TCP connection
        // comes from a known trusted proxy. Otherwise any client can send X-Real-IP: 1.2.3.4
        // and bypass their own rate-limit bucket. Set TRUSTED_PROXY_IPS in prod to Caddy IP.
        String remoteAddr = request.getRemoteAddr();
        String xRealIp = request.getHeader("X-Real-IP");
        if (xRealIp != null && !xRealIp.isBlank() && getTrustedProxies().contains(remoteAddr)) {
            return xRealIp.trim();
        }

        // Direct connection or untrusted source — TCP remote address is authoritative
        return remoteAddr;
    }
}
