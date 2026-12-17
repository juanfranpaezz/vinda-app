package com.vinda.vinda.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.config.JwtUserDetails;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.UserAccountRepository;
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
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Ensures authenticated users have accepted the current Terms of Service and
 * Privacy Policy before accessing any protected resource.
 *
 * Ley 25.326 Art 5.2: informed consent must be explicit and versioned.
 * This filter is the server-side gate that enforces this after the user is authenticated.
 *
 * Behavior:
 *   - Runs AFTER JwtAuthenticationFilter (SecurityContext populated with JwtUserDetails).
 *   - Checks if acceptedTosVersion / acceptedPrivacyVersion >= CURRENT constant.
 *   - Null = legacy user who signed up before this feature — treated as "not accepted".
 *   - Returns 412 PRECONDITION_FAILED with code LEGAL_REACCEPT_REQUIRED when consent
 *     is missing or outdated. Frontend LegalReacceptModal intercepts this and calls
 *     POST /api/auth/accept-legal before retrying the original request.
 *
 * Exempt paths (whitelist):
 *   - /api/auth/**           — login, logout, refresh, register must remain open
 *   - /api/auth/accept-legal — the acceptance endpoint itself (would cause deadlock)
 *   - /actuator/**           — health checks must not be blocked
 *   - All public endpoints   — unauthenticated requests pass through (no SecurityContext)
 *
 * Version constants (sync with frontend constants in legal pages):
 *   CURRENT_TOS_VERSION     = 1  (bump when ToS changes)
 *   CURRENT_PRIVACY_VERSION = 1  (bump when PP changes)
 *
 * Ordering in SecurityConfig:
 *   JWT → SuspensionGate → TosAcceptance → SessionCookieGate → WidgetHmac → RateLimit
 *   Must run AFTER JWT (needs populated SecurityContext) and AFTER SuspensionGate
 *   (suspended users are short-circuited before we hit the DB for legal consent check).
 *
 * @since 2026-04-24 — OR-07 Ley 25.326 Art 5.2 compliance
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TosAcceptanceFilter extends OncePerRequestFilter {

    /**
     * CURRENT_TOS_VERSION: increment this integer when the Terms of Service changes.
     * All users whose acceptedTosVersion < this value will be gated with 412 on next request.
     * Must be kept in sync with CURRENT_TOS_VERSION in frontend/src/pages/legal/TermsOfService.jsx.
     *
     * Public so AcceptLegalController pins stored version to this constant instead of trusting
     * the client-supplied value (MEDIUM-1 2026-04-24: prevents pre-accepting future versions).
     */
    public static final int CURRENT_TOS_VERSION = 1;

    /**
     * CURRENT_PRIVACY_VERSION: increment this integer when the Privacy Policy changes.
     * Must be kept in sync with CURRENT_PRIVACY_VERSION in frontend/src/pages/legal/PrivacyPolicy.jsx.
     *
     * Public so AcceptLegalController pins stored version to this constant (MEDIUM-1 2026-04-24).
     *
     * v2 (2026-04-25 — WAVE B9 legal compliance fixes): expanded §1 (RNBD-AAIP en trámite),
     * §2.4 (datos sensibles inferibles disclosure Art 7), §9 (Cláusulas Modelo Res 198/2023
     * + país no adecuado disclosure), §11 (notificación AAIP 72h Disp 47/2018).
     * Bumping forces 412 re-acceptance for all existing users to acknowledge expanded disclosures.
     */
    public static final int CURRENT_PRIVACY_VERSION = 2;

    /**
     * Paths that bypass the legal gate entirely.
     * /api/auth/accept-legal is explicitly included to prevent deadlock: the user needs
     * to POST to this endpoint to resolve the 412, so it must be accessible while in 412 state.
     */
    static final Set<String> EXEMPT_PREFIXES = Set.of(
            "/api/auth/",
            "/actuator/"
    );

    private final UserAccountRepository userAccountRepository;
    private final ObjectMapper objectMapper;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        String path = request.getRequestURI();

        // Exempt paths pass through immediately — no DB query needed
        if (isExempt(path)) {
            filterChain.doFilter(request, response);
            return;
        }

        // No authenticated user → pass through; JwtAuthFilter returns 401 for protected routes
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || !(auth.getPrincipal() instanceof JwtUserDetails)) {
            filterChain.doFilter(request, response);
            return;
        }

        JwtUserDetails userDetails = (JwtUserDetails) auth.getPrincipal();
        Long userId = userDetails.getUserId();

        // Load the user's consent record from DB
        Optional<UserAccount> accountOpt = userAccountRepository.findById(userId);
        if (accountOpt.isEmpty()) {
            // User exists in JWT but not in DB — JWT filter already handles this path
            filterChain.doFilter(request, response);
            return;
        }

        UserAccount account = accountOpt.get();

        // Check ToS version: null (legacy) or below current → gate
        boolean tosAccepted = account.getAcceptedTosVersion() != null
                && account.getAcceptedTosVersion() >= CURRENT_TOS_VERSION;

        // Check Privacy Policy version: same logic
        boolean privacyAccepted = account.getAcceptedPrivacyVersion() != null
                && account.getAcceptedPrivacyVersion() >= CURRENT_PRIVACY_VERSION;

        if (!tosAccepted || !privacyAccepted) {
            log.info("[TosAcceptanceFilter] userId={} blocked — ToS accepted_v={} (need v{}) PP accepted_v={} (need v{})",
                    userId,
                    account.getAcceptedTosVersion(), CURRENT_TOS_VERSION,
                    account.getAcceptedPrivacyVersion(), CURRENT_PRIVACY_VERSION);

            response.setStatus(HttpStatus.PRECONDITION_FAILED.value()); // 412
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write(objectMapper.writeValueAsString(Map.of(
                    "error", "Debes aceptar los documentos legales vigentes para continuar.",
                    "code", "LEGAL_REACCEPT_REQUIRED",
                    "requiredTosVersion", CURRENT_TOS_VERSION,
                    "requiredPrivacyVersion", CURRENT_PRIVACY_VERSION
            )));
            return;
        }

        filterChain.doFilter(request, response);
    }

    private boolean isExempt(String path) {
        return EXEMPT_PREFIXES.stream().anyMatch(path::startsWith);
    }
}
