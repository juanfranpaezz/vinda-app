package com.vinda.vinda.security;

import com.vinda.vinda.model.entity.CompanyConsumerLink;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.CompanyConsumerLinkRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * D-SEC-1 IDOR regression tests for ConsumerSecurity.isOwnLink.
 *
 * Why: JWT validity alone does not prove ownership of a CompanyConsumerLink.
 * isOwnLink MUST enforce (authenticatedUserAccountId == link.userAccount.id).
 * These tests reproduce the IDOR-D1/D2 attack (consumer A authenticated,
 * targets consumer B's resource) and assert the cross-check returns false,
 * which Spring @PreAuthorize translates to HTTP 403.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ConsumerSecurity — D-SEC-1 IDOR cross-check")
class ConsumerSecurityTest {

    @Mock
    private CompanyConsumerLinkRepository linkRepository;

    @InjectMocks
    private ConsumerSecurity consumerSecurity;

    private UserAccount consumerA;
    private UserAccount consumerB;

    @BeforeEach
    void setUp() {
        consumerA = new UserAccount();
        consumerA.setId(100L);

        consumerB = new UserAccount();
        consumerB.setId(200L);
    }

    /**
     * Build Authentication with auth.getName() == userAccountId (JWT subject pattern
     * used by the existing SecurityUtils.getCurrentUserAccount → auth.getName()).
     */
    private Authentication authFor(Long userAccountId) {
        return new UsernamePasswordAuthenticationToken(String.valueOf(userAccountId), "n/a");
    }

    @Test
    @DisplayName("IDOR-D1: consumer A authenticated hits consumer B's link → false (→403)")
    void idorCrossConsumerAccessIsRejected() {
        // Link owned by consumer B, attacker is consumer A holding a valid JWT
        CompanyConsumerLink linkOfB = CompanyConsumerLink.builder()
                .userAccount(consumerB)
                .build();
        when(linkRepository.findById(500L)).thenReturn(Optional.of(linkOfB));

        boolean result = consumerSecurity.isOwnLink(500L, authFor(consumerA.getId()));

        assertThat(result)
                .as("IDOR must be blocked: JWT of consumer A must not authorize access to consumer B's link")
                .isFalse();
    }

    @Test
    @DisplayName("Owner path: consumer accesses their own link → true")
    void ownerAccessIsAllowed() {
        CompanyConsumerLink linkOfA = CompanyConsumerLink.builder()
                .userAccount(consumerA)
                .build();
        when(linkRepository.findById(500L)).thenReturn(Optional.of(linkOfA));

        boolean result = consumerSecurity.isOwnLink(500L, authFor(consumerA.getId()));

        assertThat(result).isTrue();
    }

    @Test
    @DisplayName("Ghost link (no userAccount) → false (cannot be claimed via JWT alone)")
    void ghostLinkIsRejected() {
        // Ghost link: pending phone without registered userAccount
        CompanyConsumerLink ghost = CompanyConsumerLink.builder()
                .userAccount(null)
                .build();
        when(linkRepository.findById(700L)).thenReturn(Optional.of(ghost));

        boolean result = consumerSecurity.isOwnLink(700L, authFor(consumerA.getId()));

        assertThat(result).isFalse();
    }

    @Test
    @DisplayName("Nonexistent linkId → false (prevents ID enumeration oracle)")
    void nonexistentLinkIsRejected() {
        when(linkRepository.findById(9999L)).thenReturn(Optional.empty());

        boolean result = consumerSecurity.isOwnLink(9999L, authFor(consumerA.getId()));

        assertThat(result).isFalse();
    }

    @Test
    @DisplayName("Null linkId or null auth → false (defensive)")
    void nullInputsAreRejected() {
        assertThat(consumerSecurity.isOwnLink(null, authFor(consumerA.getId()))).isFalse();
        assertThat(consumerSecurity.isOwnLink(500L, null)).isFalse();
    }

    @Test
    @DisplayName("Malformed JWT subject (not a Long) → false (no exception leak)")
    void malformedJwtSubjectIsRejected() {
        Authentication badAuth = new UsernamePasswordAuthenticationToken("not-a-number", "n/a");

        boolean result = consumerSecurity.isOwnLink(500L, badAuth);

        assertThat(result).isFalse();
    }
}
