package com.vinda.vinda.controller.ai;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

/**
 * Issues a short-lived anonymous session cookie (VSESSID) for the AI chat widget.
 *
 * Security design:
 *   - VSESSID is HttpOnly (JS cannot read it) — prevents XSS cookie theft.
 *   - Secure=true in prod (HTTPS only) — prevents MITM extraction.
 *   - SameSite=Lax, NOT Strict — widget may be embedded in a different origin
 *     (the landing page vinda.app/company/X may be a separate page or iframe);
 *     Strict would block the cookie from being sent on those navigations.
 *   - TTL 30 minutes — limits window an attacker has after session init.
 *   - Namespace "vsess:" is separate from JWT namespace — no cross-contamination.
 *   - Idempotent: if a valid VSESSID cookie already exists in the request,
 *     we reuse it and reset its TTL instead of creating a new one.
 *
 * This endpoint is the prerequisite for POST /api/ai/chat (guarded by SessionCookieGateFilter).
 * The frontend widget must call this on mount before sending any chat request.
 *
 * @since 2026-04-18 (hybrid session-gate security hardening)
 */
@Slf4j
@RestController
@RequestMapping("/api/session")
public class SessionInitController {

    /** Cookie name must match SessionCookieGateFilter.COOKIE_NAME */
    static final String COOKIE_NAME = "VSESSID";

    /** 30 minutes in seconds */
    static final int COOKIE_MAX_AGE_SECONDS = 30 * 60;

    /**
     * True when running with the "prod" Spring profile.
     * Used to set Secure flag on the cookie — only meaningful over HTTPS.
     * In dev/test we omit Secure so localhost (HTTP) can receive the cookie.
     */
    @Value("${spring.profiles.active:}")
    private String activeProfiles;

    /**
     * GET /api/session/init
     *
     * Returns an opaque session ID cookie (VSESSID) scoped to the widget domain.
     * Called by the frontend widget on mount, before the first /api/ai/chat call.
     *
     * Response body: { "sessionReady": true } — minimal, widget doesn't need more.
     */
    @GetMapping("/init")
    public ResponseEntity<Map<String, Object>> initSession(
            HttpServletRequest request,
            HttpServletResponse response) {

        // Idempotent: reuse existing cookie if already present, just reset TTL.
        String existingValue = extractExistingCookie(request);
        String sessionId = (existingValue != null && !existingValue.isBlank())
                ? existingValue
                : UUID.randomUUID().toString();

        Cookie cookie = new Cookie(COOKIE_NAME, sessionId);
        cookie.setHttpOnly(true);   // XSS protection: JS cannot access VSESSID
        cookie.setMaxAge(COOKIE_MAX_AGE_SECONDS);
        cookie.setPath("/");        // Must be "/" so /api/ai/chat receives it

        // Secure flag: only set in prod (HTTPS). In dev/test, localhost is HTTP.
        // SameSite=Lax set separately below (Jakarta Cookie API doesn't expose SameSite).
        if (isProduction()) {
            cookie.setSecure(true);
        }

        // F-03 fix (SEC-AICHAT 2026-04-18): do NOT call response.addCookie(cookie).
        // response.addCookie() adds a Set-Cookie header WITHOUT SameSite; then setHeader() would
        // replace ALL Set-Cookie headers (including those set by upstream filters/interceptors).
        // Instead: emit only the manually-built header with SameSite via addHeader(), which
        // appends rather than replaces and preserves any other Set-Cookie headers in the response.
        String cookieHeader = buildSameSiteHeader(cookie);
        response.addHeader("Set-Cookie", cookieHeader);

        log.debug("[SessionInit] Issued VSESSID cookie (idempotent={}) ip={}",
                existingValue != null, request.getRemoteAddr());

        return ResponseEntity.ok(Map.of("sessionReady", true));
    }

    /**
     * Extracts the existing VSESSID value from the incoming request cookies.
     * Returns null if absent.
     */
    private String extractExistingCookie(HttpServletRequest request) {
        if (request.getCookies() == null) return null;
        for (Cookie c : request.getCookies()) {
            if (COOKIE_NAME.equals(c.getName())) {
                return c.getValue();
            }
        }
        return null;
    }

    /**
     * Returns true if the "prod" Spring profile is active.
     * Drives Secure flag on the VSESSID cookie.
     */
    private boolean isProduction() {
        return activeProfiles != null && activeProfiles.contains("prod");
    }

    /**
     * Builds a Set-Cookie header string with SameSite=Lax appended.
     *
     * The Servlet API's response.addCookie() generates a header that does not
     * include SameSite. We rebuild the full header manually to include it.
     * This is safe because we control all fields.
     */
    private String buildSameSiteHeader(Cookie cookie) {
        StringBuilder sb = new StringBuilder();
        sb.append(COOKIE_NAME).append("=").append(cookie.getValue());
        sb.append("; Path=").append(cookie.getPath());
        sb.append("; Max-Age=").append(cookie.getMaxAge());
        sb.append("; SameSite=Lax");
        if (cookie.isHttpOnly()) {
            sb.append("; HttpOnly");
        }
        if (cookie.getSecure()) {
            sb.append("; Secure");
        }
        return sb.toString();
    }
}
