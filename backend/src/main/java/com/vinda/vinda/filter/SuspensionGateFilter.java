package com.vinda.vinda.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.config.JwtUserDetails;
import com.vinda.vinda.model.enums.SubscriptionStatus;
import com.vinda.vinda.repository.UserRoleAssignmentRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Server-side enforcement of subscription suspension for owner and professional routes.
 *
 * Security model:
 *   - Runs AFTER JwtAuthenticationFilter (SecurityContext already populated with JwtUserDetails).
 *   - Applies to /api/owner/** and /api/professional/** — both are tied to a company's subscription.
 *   - DOES NOT apply to /api/owner/billing/** (owner must reach billing to reactivate —
 *     blocking that path would cause a deadlock where the owner can't pay to escape suspension).
 *   - DOES NOT apply to /api/auth/** (login/logout must remain accessible).
 *   - Unauthenticated requests (no SecurityContext) pass through — JwtAuthFilter returns 401.
 *   - ADMINISTRATOR role bypasses the gate (internal ops must not be blocked by tenant billing).
 *
 * Blocked statuses:
 *   - SUSPENDED: company explicitly cut off by billing scheduler or admin action.
 *   - Does NOT block CANCELLED: cancelled subscriptions retain access until {@code periodEnd} date,
 *     mirroring the Netflix/Spotify SaaS contract ("you paid for the month, you keep access").
 *     The transition CANCELLED → EXPIRED (and eventual suspension) is enforced separately by a
 *     scheduled job when {@code periodEnd} is reached. See BV3_CANCELLED_UNBLOCK_OUTPUT_2026-04-20.
 *
 * Why 403 instead of 402:
 *   The brief spec requires 403. 402 (Payment Required) would be semantically correct but is
 *   unconventional in practice. 403 with error code SUBSCRIPTION_SUSPENDED is unambiguous for
 *   the frontend SuspendedAccountModal consumer. Error code is kept stable for frontend contract.
 *
 * Ordering in SecurityConfig:
 *   JWT → SuspensionGate → SessionCookieGate → WidgetHmac → RateLimit → controllers
 *   SuspensionGate must run AFTER JWT (needs populated SecurityContext) and before business
 *   controllers (must short-circuit before any tenant data is accessed by a suspended company).
 *
 * BV3-FULL-001 fix (2026-04-20): closes the HIGH finding where a SUSPENDED owner with a
 * valid JWT could bypass the frontend SuspendedAccountModal and call any /api/owner/** endpoint
 * directly (curl, Postman, devtools) because no server-side check existed.
 *
 * @since 2026-04-20
 * @see com.vinda.vinda.config.SecurityConfig — filter registration
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SuspensionGateFilter extends OncePerRequestFilter {

    private final UserRoleAssignmentRepository userRoleAssignmentRepository;

    /**
     * Paths that are enforced by this filter (prefix match).
     * Both owner and professional routes are gated because professional access is
     * contingent on the owning company's subscription being active.
     */
    static final Set<String> GATED_PREFIXES = Set.of(
            "/api/owner/",
            "/api/professional/"
    );

    /**
     * Paths that are whitelisted even when the company is SUSPENDED.
     *
     * /api/owner/billing/** — owner must access billing to reactivate their subscription.
     *   Blocking this causes a deadlock: suspended owner cannot pay → cannot unsuspend → loop.
     *
     * /api/auth/** — login, logout, refresh must always be accessible so the owner
     *   can authenticate and be redirected to the billing page.
     *
     * /api/saas/subscription/** — card-capture and card-callback endpoints are needed
     *   during the reactivation payment flow. They are behind JWT but not behind this gate.
     */
    static final Set<String> WHITELIST_PREFIXES = Set.of(
            "/api/owner/billing/",
            "/api/auth/",
            "/api/saas/subscription/"
    );

    /**
     * Statuses that trigger the suspension gate and short-circuit requests with 403.
     *
     * CANCELLED is intentionally excluded: SaaS contract grants access until periodEnd date.
     * The transition CANCELLED → EXPIRED is handled by a scheduled job, not this filter.
     * See BV3_CANCELLED_UNBLOCK_OUTPUT_2026-04-20 and CEO Opción A decision 2026-04-20.
     *
     * PENDING_PAYMENT (B04, 2026-04-21): blocked. The owner has initiated reactivation but the
     * MP webhook has not yet confirmed authorization — product access must stay gated until
     * the preapproval flips to ACTIVE. The /api/owner/billing/ whitelist above still lets the
     * owner hit the billing page to see status and retry if the webhook never arrives.
     */
    // CANCELLED intentionally excluded: SaaS contract grants access until period end. See BV3_CANCELLED_UNBLOCK_OUTPUT_2026-04-20.
    static final Set<SubscriptionStatus> BLOCKED_STATUSES = Set.of(
            SubscriptionStatus.SUSPENDED,
            SubscriptionStatus.PENDING_PAYMENT
    );

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        String path = request.getRequestURI();

        // Fast path: only gate the target prefixes; all other paths pass through immediately.
        if (!isGatedPath(path)) {
            filterChain.doFilter(request, response);
            return;
        }

        // Whitelist check: billing, auth, and saas/subscription must always be accessible.
        // Checked before authentication because these paths must remain open even for suspended accounts.
        if (isWhitelisted(path)) {
            filterChain.doFilter(request, response);
            return;
        }

        // No JWT validated → unauthenticated request. Pass through; JwtAuthFilter returns 401.
        // We must NOT block here: that would return 403 instead of 401 for unauthenticated callers,
        // confusing API consumers about whether the issue is auth or billing.
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            filterChain.doFilter(request, response);
            return;
        }

        // ADMIN bypasses the gate — internal platform operations (vindaappteam@gmail.com
        // and similar staff accounts) must not be blocked by any single tenant's billing
        // state. NOTE: this is NOT a violation of Decisión CEO H#3 (ADMIN sin bypass) —
        // H#3 prohíbe bypass de checks de OWNERSHIP intra-empresa (donde un ADMIN sin
        // UserRoleAssignment se hacía pasar por OWNER); este filter solo verifica si la
        // SUSCRIPCIÓN de la empresa del caller está suspendida, y un ADMIN no tiene
        // suscripción propia, así que el chequeo no aplica conceptualmente.
        // D2-cont-2 Bloque 3 (2026-04-28): migrado a ROLE_ADMIN (post-refactor el
        // authority es ROLE_ADMIN, no ROLE_ADMINISTRATOR — el chequeo viejo era stale
        // y devolvía siempre false, dejando ADMINs sujetos al gate sin necesidad).
        if (isAdmin(auth)) {
            filterChain.doFilter(request, response);
            return;
        }

        // Resolve userId from JWT details to query the company's subscription status.
        // JwtAuthenticationFilter stores JwtUserDetails in auth.getDetails() on every
        // successful token validation — safe to cast here (contract with JwtAuthFilter).
        Long userId = extractUserId(auth);
        if (userId == null) {
            // JWT authenticated but details missing — structural anomaly; let the request through.
            // Controllers will fail with their own 401/403 if the session is incomplete.
            log.warn("[SuspensionGate] Could not extract userId from SecurityContext for path={}", path);
            filterChain.doFilter(request, response);
            return;
        }

        // Lightweight JPQL projection: fetches only subscriptionStatus without loading entities.
        // Takes the first assignment's status (users typically belong to one company per role context).
        List<SubscriptionStatus> statuses =
                userRoleAssignmentRepository.findSubscriptionStatusesByUserId(userId);

        if (!statuses.isEmpty() && BLOCKED_STATUSES.contains(statuses.get(0))) {
            log.warn("[SuspensionGate] BLOCKED — userId={} status={} path={}",
                    userId, statuses.get(0), path);
            sendSuspendedResponse(response);
            return;
        }

        filterChain.doFilter(request, response);
    }

    /**
     * Returns true if the path starts with any of the gated prefixes.
     * Also matches the prefix exactly (e.g. "/api/owner/" covers "/api/owner/dashboard").
     */
    private boolean isGatedPath(String path) {
        for (String prefix : GATED_PREFIXES) {
            if (path.startsWith(prefix) || path.equals(prefix.stripTrailing())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns true if the path starts with any whitelisted prefix.
     * Whitelist is evaluated AFTER gated-path check to keep the fast path as cheap as possible.
     */
    private boolean isWhitelisted(String path) {
        for (String prefix : WHITELIST_PREFIXES) {
            if (path.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns true if the authenticated principal has the ADMIN role.
     * Admins are platform-level; they have no company subscription to check.
     *
     * D2-cont-2 Bloque 3 (2026-04-28): migrado de ROLE_ADMINISTRATOR a ROLE_ADMIN
     * (refactor 2026-04-27 cambió el authority emitido por JwtAuthenticationFilter).
     */
    private boolean isAdmin(Authentication auth) {
        return auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    /**
     * Extracts userId from the JWT details attached to the Authentication object.
     * JwtAuthenticationFilter stores JwtUserDetails in authToken.setDetails(); safe to cast
     * for any request that passed through that filter with a valid token.
     */
    private Long extractUserId(Authentication auth) {
        Object details = auth.getDetails();
        if (details instanceof JwtUserDetails jwtDetails) {
            return jwtDetails.getUserId();
        }
        return null;
    }

    /**
     * Writes a 403 JSON response indicating the account is suspended.
     *
     * Error code SUBSCRIPTION_SUSPENDED is stable — SuspendedAccountModal.jsx reads this
     * field to differentiate suspension errors from generic 403s. Do NOT change without
     * updating the frontend consumer.
     *
     * Why 403 (not 402): 402 is semantically correct but unconventional; the brief spec
     * explicitly requires 403 and the frontend already handles it via the error code.
     */
    private void sendSuspendedResponse(HttpServletResponse response) throws IOException {
        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE + ";charset=UTF-8");
        // Error code is part of the API contract with SuspendedAccountModal — keep stable.
        response.getWriter().write(
                "{\"error\": \"SUBSCRIPTION_SUSPENDED\", " +
                "\"message\": \"Suscripción suspendida. Reactivá en /owner/billing.\"}");
    }
}
