package com.vinda.vinda.config;

import com.vinda.vinda.model.dto.security.CompanyRoleEntry;
import com.vinda.vinda.service.JwtService;
import com.vinda.vinda.service.TokenBlacklistService;
import com.vinda.vinda.service.UserAccountService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserAccountService userAccountService;
    private final TokenBlacklistService tokenBlacklistService;

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {

        final String authHeader = request.getHeader("Authorization");

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        try {
            final String jwt = authHeader.substring(7);

            // Blacklisted tokens: skip authentication but continue the filter chain.
            // Protected endpoints will get 401 via JwtAuthenticationEntryPoint;
            // public endpoints (like /api/auth/logout) remain accessible.
            if (tokenBlacklistService.isTokenBlacklisted(jwt)) {
                log.warn("Blacklisted token used from IP={} on {}", getClientIp(request), request.getRequestURI());
                filterChain.doFilter(request, response);
                return;
            }

            final String email = jwtService.extractEmail(jwt);
            // Refactor 2026-04-27 Fase 4: el JWT ahora lleva accountRole (USER/ADMIN) y
            // companies[] (roles intra-empresa). El claim viejo `role` desapareció — los
            // JWT pre-refactor terminan con accountRole=null, autenticación se cancela
            // (forced re-login).
            final String accountRole = jwtService.extractAccountRole(jwt);
            final List<CompanyRoleEntry> companies = jwtService.extractCompanies(jwt);
            final Long userId = jwtService.extractUserId(jwt);
            final Long profileId = jwtService.extractProfileId(jwt);

            if (email != null && userId != null && accountRole != null
                    && SecurityContextHolder.getContext().getAuthentication() == null) {
                // Validate token signature and expiration
                if (jwtService.validateToken(jwt, email)) {
                    try {
                        // Check if user is active (cached to avoid DB query on every request)
                        if (!userAccountService.isUserActive(userId)) {
                            log.warn("Inactive user {} attempted to authenticate", userId);
                            filterChain.doFilter(request, response);
                            return;
                        }

                        // Verify user exists (this is also cached)
                        userAccountService.findById(userId);

                        // Refactor 2026-04-27: la única authority Spring Security es ROLE_USER o
                        // ROLE_ADMIN (accountRole). Los roles intra-empresa NO son authorities Spring
                        // — viajan en JwtUserDetails.companies y los chequea AccountRoleChecker via
                        // SpEL en @PreAuthorize. Esto evita el problema histórico de Spring authorities
                        // flat (sin scope por company).
                        UsernamePasswordAuthenticationToken authToken = new UsernamePasswordAuthenticationToken(
                                email,
                                null,
                                Collections.singletonList(new SimpleGrantedAuthority("ROLE_" + accountRole))
                        );
                        authToken.setDetails(new JwtUserDetails(userId, profileId, accountRole, companies));
                        SecurityContextHolder.getContext().setAuthentication(authToken);
                    } catch (com.vinda.vinda.exception.EntityNotFoundException e) {
                        log.warn("User with id {} from token does not exist in database - invalidating token", userId);
                        // No establecer autenticación - el token es inválido
                    }
                }
            } else if (email != null && userId != null && accountRole == null) {
                // JWT con shape viejo (pre-refactor 2026-04-27): no tiene claim accountRole.
                // No autenticamos — el usuario va a recibir 401 en endpoints protegidos y debe
                // hacer re-login. Decisión 2 del refactor: forced re-login global.
                log.warn("JWT con shape pre-refactor recibido (sin accountRole) — userId={}, forzar re-login",
                        userId);
            }
        } catch (Exception e) {
            log.error("Cannot set user authentication: {}", e.getMessage(), e);
        }

        filterChain.doFilter(request, response);
    }

    /**
     * Extract the real client IP address, respecting trusted proxy headers.
     *
     * Priority order (most trustworthy first):
     * 1. CF-Connecting-IP — set by Cloudflare, cannot be spoofed when behind CF
     * 2. X-Real-IP        — set by Nginx upstream, trustworthy behind a known proxy
     * 3. RemoteAddr       — TCP-level source address
     *
     * SEC-06: X-Forwarded-For was removed — it is client-controlled and can be used
     * for log poisoning. CF-Connecting-IP and X-Real-IP are set by infrastructure
     * (Cloudflare / Nginx) and are not client-spoofable in our deployment.
     */
    private static String getClientIp(HttpServletRequest request) {
        String cfConnectingIp = request.getHeader("CF-Connecting-IP");
        if (cfConnectingIp != null && !cfConnectingIp.isBlank()) {
            return cfConnectingIp.trim();
        }
        String xRealIp = request.getHeader("X-Real-IP");
        if (xRealIp != null && !xRealIp.isBlank()) {
            return xRealIp.trim();
        }
        return request.getRemoteAddr();
    }
}
