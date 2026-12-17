package com.vinda.vinda.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Set;

/**
 * Gate filter that requires a valid VSESSID cookie before allowing POST to AI widget endpoints.
 *
 * Protected endpoints: POST /api/ai/chat AND POST /api/ai/create-appointment
 *
 * Security model:
 *   - Only intercepts POST to PROTECTED_PATHS. All other paths pass through.
 *   - Authenticated users (Bearer JWT validated by JwtAuthenticationFilter) bypass the gate.
 *     JwtAuthenticationFilter MUST run before this filter for the SecurityContext check to work.
 *   - Unauthenticated widget callers MUST have a VSESSID cookie from GET /api/session/init.
 *   - Missing or blank VSESSID → 401 with a clear JSON message (widget can retry /init).
 *   - Does NOT validate the cookie value beyond presence and non-blank — the rate-limit layer
 *     (SessionAwareRateLimitFilter) enforces per-session limits.
 *
 * PENTEST-02 fix (2026-04-18): Added /api/ai/create-appointment to PROTECTED_PATHS.
 *   Previously only /api/ai/chat was gated — create-appointment was callable without a session,
 *   enabling unauthenticated spam booking of any company's calendar. R-PENTEST-02.
 *
 * PENTEST-01 fix (2026-04-18): hasAuthenticatedBearer() now requires SecurityContext to be
 *   populated instead of a structural-only JWT check. R-PENTEST-01.
 *
 * Ordering:
 *   - Runs AFTER JwtAuthenticationFilter (critical for PENTEST-01 fix).
 *   - Runs BEFORE RateLimitFilter.
 *   - WidgetHmacFilter removed (Cleanup zombie widget Nivel A, CEO directive 2026-05-06+2026-05-08).
 *     Remaining AI-path defences: this gate (VSESSID) + RateLimitFilter (10/min per VSESSID)
 *     + Anthropic spend cap ($10/mo, CEO confirmed 2026-05-08). R-46.
 *
 * @since 2026-04-18 (hybrid session-gate security hardening)
 * @updated 2026-04-18 (PENTEST-01, PENTEST-02)
 * @updated 2026-05-08 (Cleanup zombie widget Nivel A — updated ordering comment)
 */
@Slf4j
@Component
public class SessionCookieGateFilter extends OncePerRequestFilter {

    /** Must match SessionInitController.COOKIE_NAME */
    static final String COOKIE_NAME = "VSESSID";

    /**
     * PENTEST-02 fix: protect both AI widget endpoints, not just /api/ai/chat.
     * /api/ai/create-appointment was previously unprotected — any caller could spam-book.
     * R-PENTEST-02.
     */
    static final Set<String> PROTECTED_PATHS = Set.of(
            "/api/ai/chat",
            "/api/ai/create-appointment"
    );

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        // Only gate POST to a protected AI widget path — all other paths pass through immediately.
        // PENTEST-02: now covers /api/ai/create-appointment in addition to /api/ai/chat. R-PENTEST-02.
        if (!isProtectedRequest(request)) {
            filterChain.doFilter(request, response);
            return;
        }

        // PENTEST-01 fix: only bypass the cookie gate if the JWT was actually validated.
        // JwtAuthenticationFilter must run BEFORE this filter; it populates SecurityContext on
        // success. A structurally-valid but fake/expired JWT leaves SecurityContext null and
        // must NOT bypass the gate — it would reach the controller with no identity check. R-PENTEST-01.
        if (hasAuthenticatedBearer(request)) {
            log.debug("[SessionGate] Authenticated Bearer on {} — bypassing cookie gate",
                    request.getRequestURI());
            filterChain.doFilter(request, response);
            return;
        }

        // Unauthenticated widget request — VSESSID cookie required
        String vsessid = extractCookie(request);
        if (vsessid == null || vsessid.isBlank()) {
            log.warn("[SessionGate] {} without VSESSID cookie — ip={}",
                    request.getRequestURI(), request.getRemoteAddr());
            sendUnauthorized(response,
                    "Se requiere iniciar sesión de widget. Llamá a GET /api/session/init primero.");
            return;
        }

        // Cookie present — forward to downstream filters (HMAC, rate limit, controller)
        log.debug("[SessionGate] VSESSID present — allowing {}, sess={}...",
                request.getRequestURI(),
                vsessid.length() > 8 ? vsessid.substring(0, 8) : vsessid);
        filterChain.doFilter(request, response);
    }

    /**
     * Returns true only for POST requests to a protected AI widget path.
     * PENTEST-02: checks PROTECTED_PATHS set instead of a single constant. R-PENTEST-02.
     */
    private boolean isProtectedRequest(HttpServletRequest request) {
        return HttpMethod.POST.matches(request.getMethod())
                && PROTECTED_PATHS.contains(request.getRequestURI());
    }

    /**
     * PENTEST-01 fix: check that the Bearer token was actually validated by JwtAuthenticationFilter.
     *
     * Previous structural-only check (3 segments + length>20) allowed any fake JWT to bypass the
     * cookie gate. JwtAuthenticationFilter must run BEFORE this filter in SecurityConfig so that
     * a valid JWT populates SecurityContextHolder; a fake/expired JWT leaves it null. R-PENTEST-01.
     *
     * Contract: JwtAuthenticationFilter is registered before SessionCookieGateFilter in SecurityConfig.
     * If that ordering is ever changed, this check becomes ineffective.
     */
    private boolean hasAuthenticatedBearer(HttpServletRequest request) {
        String authHeader = request.getHeader("Authorization");
        if (authHeader == null || !authHeader.startsWith("Bearer ")) return false;
        // Only trust the Bearer header if the JWT was already validated upstream.
        // JwtAuthenticationFilter populates SecurityContext on success; fake JWTs leave it null.
        org.springframework.security.core.Authentication auth =
                org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.isAuthenticated();
    }

    /**
     * Extracts the VSESSID value from the request cookies. Returns null if absent.
     */
    private String extractCookie(HttpServletRequest request) {
        if (request.getCookies() == null) return null;
        for (Cookie c : request.getCookies()) {
            if (COOKIE_NAME.equals(c.getName())) {
                return c.getValue();
            }
        }
        return null;
    }

    private void sendUnauthorized(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(
                String.format("{\"error\": \"Unauthorized\", \"message\": \"%s\"}", message));
    }
}
