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
 * D-SEC-1 / D-SEC-3 IDOR regression tests for ConsentSecurity.isOwnLink.
 *
 * Why: the ConsumerConsentsController guards POST/GET /api/consumer/links/{linkId}/consents
 * with @consentSecurity.isOwnLink. Only the consumer owning the link may read/write consent
 * records (Ley 25.326 Art. 14: businesses MUST NOT be able to create or read consent on behalf
 * of a consumer). These tests reproduce IDOR-D2 (consumer A tries to read/create consent for
 * consumer B's link) and assert the cross-check returns false → 403.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ConsentSecurity — D-SEC-1/D-SEC-3 IDOR cross-check")
class ConsentSecurityTest {

    @Mock
    private CompanyConsumerLinkRepository linkRepository;

    @InjectMocks
    private ConsentSecurity consentSecurity;

    private UserAccount consumerA;
    private UserAccount consumerB;

    @BeforeEach
    void setUp() {
        consumerA = new UserAccount();
        consumerA.setId(100L);

        consumerB = new UserAccount();
        consumerB.setId(200L);
    }

    private Authentication authFor(Long userAccountId) {
        return new UsernamePasswordAuthenticationToken(String.valueOf(userAccountId), "n/a");
    }

    @Test
    @DisplayName("IDOR-D2 write: consumer A cannot POST consent on consumer B's link → false (→403)")
    void idorConsentWriteAcrossConsumersRejected() {
        CompanyConsumerLink linkOfB = CompanyConsumerLink.builder()
                .userAccount(consumerB)
                .build();
        when(linkRepository.findById(500L)).thenReturn(Optional.of(linkOfB));

        boolean result = consentSecurity.isOwnLink(500L, authFor(consumerA.getId()));

        assertThat(result)
                .as("Ley 25.326: consumer A must NOT create consent on consumer B's link")
                .isFalse();
    }

    @Test
    @DisplayName("IDOR-D2 read: consumer A cannot GET consent history of consumer B's link → false")
    void idorConsentReadAcrossConsumersRejected() {
        // Same method guards both reads and writes; reproducing both paths makes the
        // regression scope explicit for Art. 14 (right of access, own-data only).
        CompanyConsumerLink linkOfB = CompanyConsumerLink.builder()
                .userAccount(consumerB)
                .build();
        when(linkRepository.findById(501L)).thenReturn(Optional.of(linkOfB));

        boolean result = consentSecurity.isOwnLink(501L, authFor(consumerA.getId()));

        assertThat(result).isFalse();
    }

    @Test
    @DisplayName("Owner path: consumer manages consent on their own link → true")
    void ownerConsentAccessIsAllowed() {
        CompanyConsumerLink linkOfA = CompanyConsumerLink.builder()
                .userAccount(consumerA)
                .build();
        when(linkRepository.findById(500L)).thenReturn(Optional.of(linkOfA));

        boolean result = consentSecurity.isOwnLink(500L, authFor(consumerA.getId()));

        assertThat(result).isTrue();
    }

    @Test
    @DisplayName("Ghost link → false: no one can create consent without JWT↔link ownership match")
    void ghostLinkRejectedForConsent() {
        CompanyConsumerLink ghost = CompanyConsumerLink.builder()
                .userAccount(null)
                .build();
        when(linkRepository.findById(700L)).thenReturn(Optional.of(ghost));

        boolean result = consentSecurity.isOwnLink(700L, authFor(consumerA.getId()));

        assertThat(result).isFalse();
    }

    @Test
    @DisplayName("Nonexistent linkId → false (no enumeration oracle on consent endpoint)")
    void nonexistentLinkRejected() {
        when(linkRepository.findById(9999L)).thenReturn(Optional.empty());

        boolean result = consentSecurity.isOwnLink(9999L, authFor(consumerA.getId()));

        assertThat(result).isFalse();
    }

    @Test
    @DisplayName("Null linkId or null auth → false")
    void nullInputsRejected() {
        assertThat(consentSecurity.isOwnLink(null, authFor(consumerA.getId()))).isFalse();
        assertThat(consentSecurity.isOwnLink(500L, null)).isFalse();
    }

    @Test
    @DisplayName("Malformed JWT subject → false (robust against auth parsing errors)")
    void malformedJwtRejected() {
        Authentication badAuth = new UsernamePasswordAuthenticationToken("abc-xyz", "n/a");

        boolean result = consentSecurity.isOwnLink(500L, badAuth);

        assertThat(result).isFalse();
    }
}
