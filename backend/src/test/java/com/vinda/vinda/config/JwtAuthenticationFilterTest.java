package com.vinda.vinda.config;

import com.vinda.vinda.service.JwtService;
import com.vinda.vinda.service.TokenBlacklistService;
import com.vinda.vinda.service.UserAccountService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.context.SecurityContextHolder;


import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Tests para JwtAuthenticationFilter.
 *
 * Verifica el manejo correcto de:
 * - Tokens blacklisted (devuelve 401 inmediatamente)
 * - Usuarios inactivos (no establece auth)
 * - Tokens válidos (establece auth en SecurityContext)
 * - Requests sin Authorization header (continúa sin auth)
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("JwtAuthenticationFilter")
class JwtAuthenticationFilterTest {

    @Mock private JwtService jwtService;
    @Mock private UserAccountService userAccountService;
    @Mock private TokenBlacklistService tokenBlacklistService;
    @Mock private HttpServletRequest request;
    @Mock private HttpServletResponse response;
    @Mock private FilterChain filterChain;

    @InjectMocks
    private JwtAuthenticationFilter filter;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
    }

    @Nested
    @DisplayName("Sin Authorization header")
    class NoAuthHeader {

        @Test
        @DisplayName("Sin header → continúa sin auth")
        void noHeader_continuesWithoutAuth() throws Exception {
            when(request.getHeader("Authorization")).thenReturn(null);

            filter.doFilterInternal(request, response, filterChain);

            verify(filterChain).doFilter(request, response);
            assertNull(SecurityContextHolder.getContext().getAuthentication());
        }

        @Test
        @DisplayName("Header sin Bearer → continúa sin auth")
        void noBearerPrefix_continuesWithoutAuth() throws Exception {
            when(request.getHeader("Authorization")).thenReturn("Basic abc123");

            filter.doFilterInternal(request, response, filterChain);

            verify(filterChain).doFilter(request, response);
            assertNull(SecurityContextHolder.getContext().getAuthentication());
        }
    }

    @Nested
    @DisplayName("Token blacklisted")
    class BlacklistedToken {

        @Test
        @DisplayName("Token blacklisted → continúa chain SIN autenticación")
        void blacklisted_continuesWithoutAuth() throws Exception {
            when(request.getHeader("Authorization")).thenReturn("Bearer blacklisted-token");
            when(tokenBlacklistService.isTokenBlacklisted("blacklisted-token")).thenReturn(true);
            when(request.getRemoteAddr()).thenReturn("127.0.0.1");
            when(request.getRequestURI()).thenReturn("/api/test");

            filter.doFilterInternal(request, response, filterChain);

            verify(filterChain).doFilter(request, response);
            assertNull(SecurityContextHolder.getContext().getAuthentication());
        }
    }

    @Nested
    @DisplayName("Token válido")
    class ValidToken {

        @Test
        @DisplayName("Token válido + usuario activo → establece auth en SecurityContext")
        void validToken_setsAuthentication() throws Exception {
            when(request.getHeader("Authorization")).thenReturn("Bearer valid-token");
            when(tokenBlacklistService.isTokenBlacklisted("valid-token")).thenReturn(false);
            lenient().when(jwtService.extractEmail("valid-token")).thenReturn("user@test.com");
            // Refactor 2026-04-27: ahora el filtro usa extractAccountRole, no extractRole
            lenient().when(jwtService.extractAccountRole("valid-token")).thenReturn("USER");
            lenient().when(jwtService.extractCompanies("valid-token")).thenReturn(java.util.List.of());
            lenient().when(jwtService.extractUserId("valid-token")).thenReturn(1L);
            lenient().when(jwtService.extractProfileId("valid-token")).thenReturn(10L);
            lenient().when(jwtService.validateToken("valid-token", "user@test.com")).thenReturn(true);
            lenient().when(userAccountService.isUserActive(1L)).thenReturn(true);

            filter.doFilterInternal(request, response, filterChain);

            verify(filterChain).doFilter(request, response);
            assertNotNull(SecurityContextHolder.getContext().getAuthentication());
            assertEquals("user@test.com", SecurityContextHolder.getContext().getAuthentication().getName());
        }

        @Test
        @DisplayName("Token válido + usuario inactivo → NO establece auth, continúa chain")
        void validTokenInactiveUser_noAuth() throws Exception {
            when(request.getHeader("Authorization")).thenReturn("Bearer valid-token");
            when(tokenBlacklistService.isTokenBlacklisted("valid-token")).thenReturn(false);
            lenient().when(jwtService.extractEmail("valid-token")).thenReturn("user@test.com");
            // Refactor 2026-04-27: ahora el filtro usa extractAccountRole, no extractRole
            lenient().when(jwtService.extractAccountRole("valid-token")).thenReturn("USER");
            lenient().when(jwtService.extractCompanies("valid-token")).thenReturn(java.util.List.of());
            lenient().when(jwtService.extractUserId("valid-token")).thenReturn(1L);
            lenient().when(jwtService.extractProfileId("valid-token")).thenReturn(10L);
            lenient().when(jwtService.validateToken("valid-token", "user@test.com")).thenReturn(true);
            lenient().when(userAccountService.isUserActive(1L)).thenReturn(false);

            filter.doFilterInternal(request, response, filterChain);

            verify(filterChain).doFilter(request, response);
            assertNull(SecurityContextHolder.getContext().getAuthentication());
        }

        @Test
        @DisplayName("Token expirado/inválido → NO establece auth, continúa chain")
        void invalidToken_noAuth() throws Exception {
            when(request.getHeader("Authorization")).thenReturn("Bearer expired-token");
            when(tokenBlacklistService.isTokenBlacklisted("expired-token")).thenReturn(false);
            lenient().when(jwtService.extractEmail("expired-token")).thenReturn("user@test.com");
            // Refactor 2026-04-27: ahora el filtro usa extractAccountRole, no extractRole
            lenient().when(jwtService.extractAccountRole("expired-token")).thenReturn("USER");
            lenient().when(jwtService.extractCompanies("expired-token")).thenReturn(java.util.List.of());
            lenient().when(jwtService.extractUserId("expired-token")).thenReturn(1L);
            lenient().when(jwtService.extractProfileId("expired-token")).thenReturn(10L);
            lenient().when(jwtService.validateToken("expired-token", "user@test.com")).thenReturn(false);

            filter.doFilterInternal(request, response, filterChain);

            verify(filterChain).doFilter(request, response);
            assertNull(SecurityContextHolder.getContext().getAuthentication());
        }
    }
}
