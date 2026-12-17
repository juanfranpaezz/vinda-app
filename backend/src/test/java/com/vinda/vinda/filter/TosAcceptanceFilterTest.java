package com.vinda.vinda.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.config.JwtUserDetails;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.UserAccountRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.IOException;
import java.util.Collections;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/**
 * Unit tests for TosAcceptanceFilter — OR-07 Ley 25.326 Art 5.2.
 *
 * Covers:
 *   1. Legacy user (null acceptedTosVersion) is blocked with 412
 *   2. User with current versions passes through
 *   3. User with outdated version (< CURRENT) is blocked
 *   4. Exempt paths (/api/auth/**) pass through without DB lookup
 *   5. Unauthenticated requests pass through
 *   6. Interceptor is retried after accept-legal resolves (accept-legal endpoint is exempt)
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("TosAcceptanceFilter — OR-07 Ley 25.326 Art 5.2")
class TosAcceptanceFilterTest {

    @Mock
    private UserAccountRepository userAccountRepository;

    private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private TosAcceptanceFilter filter;

    // Inject objectMapper after construction since @InjectMocks ignores non-annotated fields
    @BeforeEach
    void setUp() throws Exception {
        java.lang.reflect.Field omField = TosAcceptanceFilter.class.getDeclaredField("objectMapper");
        omField.setAccessible(true);
        omField.set(filter, objectMapper);
        SecurityContextHolder.clearContext();
    }

    // ── Helper ────────────────────────────────────────────────────────────────

    private void setAuthenticated(Long userId) {
        // JwtUserDetails(Long userId, Long profileId, String role)
        JwtUserDetails details = new JwtUserDetails(userId, 1L, "USER", java.util.List.of());
        Authentication auth = new UsernamePasswordAuthenticationToken(details, null, Collections.emptyList());
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    private UserAccount userWithConsent(Integer tosVersion, Integer privacyVersion) {
        UserAccount ua = new UserAccount();
        ua.setId(1L);
        ua.setAcceptedTosVersion(tosVersion);
        ua.setAcceptedPrivacyVersion(privacyVersion);
        return ua;
    }

    // ── Tests ──────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("Legacy user (null versions) is blocked with 412 LEGAL_REACCEPT_REQUIRED")
    void legacyUser_nullVersions_returns412() throws Exception {
        // Arrange
        setAuthenticated(1L);
        when(userAccountRepository.findById(1L))
                .thenReturn(Optional.of(userWithConsent(null, null)));

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/owner/appointments");
        MockHttpServletResponse res = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        // Act
        filter.doFilter(req, res, chain);

        // Assert: 412 returned, chain not continued
        assertThat(res.getStatus()).isEqualTo(HttpStatus.PRECONDITION_FAILED.value()); // 412
        assertThat(res.getContentAsString()).contains("LEGAL_REACCEPT_REQUIRED");
        // FilterChain was NOT continued (chain.getRequest() would be null if doFilter was not called)
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    @DisplayName("User with current legal versions passes through (filter is transparent)")
    void userWithCurrentVersions_passesThrough() throws Exception {
        // Arrange
        setAuthenticated(1L);
        when(userAccountRepository.findById(1L))
                .thenReturn(Optional.of(userWithConsent(
                        TosAcceptanceFilter.CURRENT_TOS_VERSION,
                        TosAcceptanceFilter.CURRENT_PRIVACY_VERSION)));

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/owner/appointments");
        MockHttpServletResponse res = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        // Act
        filter.doFilter(req, res, chain);

        // Assert: 200 (default), chain was continued
        assertThat(res.getStatus()).isEqualTo(HttpStatus.OK.value());
        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    @DisplayName("User with outdated ToS version (< CURRENT) is blocked with 412")
    void outdatedTosVersion_returns412() throws Exception {
        // Arrange
        setAuthenticated(1L);
        int outdated = TosAcceptanceFilter.CURRENT_TOS_VERSION - 1;
        when(userAccountRepository.findById(1L))
                .thenReturn(Optional.of(userWithConsent(
                        outdated < 1 ? null : outdated,
                        TosAcceptanceFilter.CURRENT_PRIVACY_VERSION)));

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/consumer/links");
        MockHttpServletResponse res = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        // Act
        filter.doFilter(req, res, chain);

        // Assert: blocked
        assertThat(res.getStatus()).isEqualTo(HttpStatus.PRECONDITION_FAILED.value());
        assertThat(res.getContentAsString()).contains("LEGAL_REACCEPT_REQUIRED");
    }

    @Test
    @DisplayName("/api/auth/** is exempt — no DB lookup, chain continues")
    void authPath_isExempt_noDbLookup() throws Exception {
        // Arrange — even if authenticated
        setAuthenticated(1L);

        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/auth/login");
        MockHttpServletResponse res = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        // Act
        filter.doFilter(req, res, chain);

        // Assert: chain continued, no DB query
        assertThat(res.getStatus()).isEqualTo(HttpStatus.OK.value());
        assertThat(chain.getRequest()).isNotNull();
        verifyNoInteractions(userAccountRepository);
    }

    @Test
    @DisplayName("/api/auth/accept-legal is exempt — avoids deadlock (user POSTs to resolve 412)")
    void acceptLegalPath_isExempt() throws Exception {
        // Arrange
        setAuthenticated(1L);

        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/auth/accept-legal");
        MockHttpServletResponse res = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        // Act
        filter.doFilter(req, res, chain);

        // Assert: chain continues without DB check (covered by /api/auth/** exemption)
        assertThat(res.getStatus()).isEqualTo(HttpStatus.OK.value());
        assertThat(chain.getRequest()).isNotNull();
        verifyNoInteractions(userAccountRepository);
    }

    @Test
    @DisplayName("Unauthenticated request passes through (JwtAuthFilter handles 401)")
    void unauthenticatedRequest_passesThrough() throws Exception {
        // Arrange — no SecurityContext set

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/owner/dashboard");
        MockHttpServletResponse res = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        // Act
        filter.doFilter(req, res, chain);

        // Assert: passes through; JwtAuthFilter will return 401 downstream
        assertThat(res.getStatus()).isEqualTo(HttpStatus.OK.value());
        assertThat(chain.getRequest()).isNotNull();
        verifyNoInteractions(userAccountRepository);
    }

    @Test
    @DisplayName("Response contains requiredTosVersion and requiredPrivacyVersion in 412 body")
    void blockedResponse_containsVersionNumbers() throws Exception {
        // Arrange
        setAuthenticated(1L);
        when(userAccountRepository.findById(1L))
                .thenReturn(Optional.of(userWithConsent(null, null)));

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/professional/schedule");
        MockHttpServletResponse res = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        // Act
        filter.doFilter(req, res, chain);

        // Assert: body contains version numbers for frontend LegalReacceptModal to display
        String body = res.getContentAsString();
        assertThat(body).contains("requiredTosVersion");
        assertThat(body).contains("requiredPrivacyVersion");
        assertThat(body).contains(String.valueOf(TosAcceptanceFilter.CURRENT_TOS_VERSION));
        assertThat(body).contains(String.valueOf(TosAcceptanceFilter.CURRENT_PRIVACY_VERSION));
    }
}
