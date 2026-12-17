package com.vinda.vinda.service;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.InvalidTokenException;
import com.vinda.vinda.exception.TokenCreationException;
import com.vinda.vinda.model.entity.RefreshToken;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.RefreshTokenRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for RefreshTokenService.
 * Tests refresh token creation, validation, and revocation.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Refresh Token Service Tests")
class RefreshTokenServiceTest {

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @InjectMocks
    private RefreshTokenService refreshTokenService;

    private UserAccount userAccount;
    private RefreshToken existingToken;
    private RefreshToken savedToken;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(refreshTokenService, "refreshTokenExpirationDays", 7);

        userAccount = new UserAccount();
        userAccount.setId(1L);
        userAccount.setEmail("test@example.com");

        existingToken = RefreshToken.builder()
                .id(1L)
                .token("existing-token")
                .userAccount(userAccount)
                .expiresAt(LocalDateTime.now().plusDays(7))
                .build();

        savedToken = RefreshToken.builder()
                .id(2L)
                .token("new-token")
                .userAccount(userAccount)
                .expiresAt(LocalDateTime.now().plusDays(7))
                .build();
    }

    @Test
    @DisplayName("Should create refresh token successfully")
    void shouldCreateRefreshTokenSuccessfully() {
        // Given
        when(refreshTokenRepository.findAllByUserAccount(userAccount))
                .thenReturn(List.of());
        when(refreshTokenRepository.save(any(RefreshToken.class)))
                .thenReturn(savedToken);

        // When
        RefreshToken result = refreshTokenService.createRefreshToken(userAccount);

        // Then
        assertNotNull(result);
        assertEquals(savedToken.getId(), result.getId());
        verify(refreshTokenRepository).findAllByUserAccount(userAccount);
        verify(refreshTokenRepository).save(any(RefreshToken.class));
    }

    @Test
    @DisplayName("Should revoke existing token before creating new one")
    void shouldRevokeExistingTokenBeforeCreatingNewOne() {
        // Given
        when(refreshTokenRepository.findAllByUserAccount(userAccount))
                .thenReturn(List.of(existingToken));
        when(refreshTokenRepository.save(any(RefreshToken.class)))
                .thenReturn(existingToken) // First save for revocation
                .thenReturn(savedToken);   // Second save for new token

        // When
        refreshTokenService.createRefreshToken(userAccount);

        // Then
        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository, times(2)).save(captor.capture());
        
        RefreshToken revokedToken = captor.getAllValues().get(0);
        assertNotNull(revokedToken.getRevokedAt());
    }

    @Test
    @DisplayName("Should throw TokenCreationException on data integrity violation")
    void shouldThrowExceptionOnDataIntegrityViolation() {
        // Given
        when(refreshTokenRepository.findAllByUserAccount(userAccount))
                .thenReturn(List.of());
        when(refreshTokenRepository.save(any(RefreshToken.class)))
                .thenThrow(new DataIntegrityViolationException("Duplicate token"));

        // When/Then
        TokenCreationException exception = assertThrows(
                TokenCreationException.class,
                () -> refreshTokenService.createRefreshToken(userAccount)
        );

        assertTrue(exception.getMessage().contains("Error al crear token de sesión"));
    }

    @Test
    @DisplayName("Should find refresh token by token value")
    void shouldFindRefreshTokenByTokenValue() {
        // Given
        String tokenValue = "test-token";
        when(refreshTokenRepository.findByToken(tokenValue))
                .thenReturn(Optional.of(savedToken));

        // When
        Optional<RefreshToken> result = refreshTokenService.findByToken(tokenValue);

        // Then
        assertTrue(result.isPresent());
        assertEquals(savedToken.getId(), result.get().getId());
    }

    @Test
    @DisplayName("Should return empty when token not found")
    void shouldReturnEmptyWhenTokenNotFound() {
        // Given
        String tokenValue = "non-existent-token";
        when(refreshTokenRepository.findByToken(tokenValue))
                .thenReturn(Optional.empty());

        // When
        Optional<RefreshToken> result = refreshTokenService.findByToken(tokenValue);

        // Then
        assertFalse(result.isPresent());
    }

    @Test
    @DisplayName("Should verify valid refresh token")
    void shouldVerifyValidRefreshToken() {
        // Given
        String tokenValue = "valid-token";
        savedToken.setRevokedAt(null);
        savedToken.setExpiresAt(LocalDateTime.now().plusDays(1));
        when(refreshTokenRepository.findByToken(tokenValue))
                .thenReturn(Optional.of(savedToken));

        // When
        RefreshToken result = refreshTokenService.verifyRefreshToken(tokenValue);

        // Then
        assertNotNull(result);
        assertEquals(savedToken.getId(), result.getId());
    }

    @Test
    @DisplayName("Should throw EntityNotFoundException when token not found")
    void shouldThrowExceptionWhenTokenNotFound() {
        // Given
        String tokenValue = "non-existent-token";
        when(refreshTokenRepository.findByToken(tokenValue))
                .thenReturn(Optional.empty());

        // When/Then
        assertThrows(EntityNotFoundException.class, () -> {
            refreshTokenService.verifyRefreshToken(tokenValue);
        });
    }

    @Test
    @DisplayName("Should throw InvalidTokenException when token is revoked")
    void shouldThrowExceptionWhenTokenIsRevoked() {
        // Given
        String tokenValue = "revoked-token";
        savedToken.setRevokedAt(LocalDateTime.now().minusHours(1));
        when(refreshTokenRepository.findByToken(tokenValue))
                .thenReturn(Optional.of(savedToken));

        // When/Then
        InvalidTokenException exception = assertThrows(
                InvalidTokenException.class,
                () -> refreshTokenService.verifyRefreshToken(tokenValue)
        );

        assertTrue(exception.getMessage().contains("revoked"));
    }

    @Test
    @DisplayName("Should throw InvalidTokenException when token is expired")
    void shouldThrowExceptionWhenTokenIsExpired() {
        // Given
        String tokenValue = "expired-token";
        savedToken.setRevokedAt(null);
        savedToken.setExpiresAt(LocalDateTime.now().minusDays(1));
        when(refreshTokenRepository.findByToken(tokenValue))
                .thenReturn(Optional.of(savedToken));

        // When/Then
        InvalidTokenException exception = assertThrows(
                InvalidTokenException.class,
                () -> refreshTokenService.verifyRefreshToken(tokenValue)
        );

        assertTrue(exception.getMessage().contains("expired"));
    }

    @Test
    @DisplayName("Should revoke token successfully")
    void shouldRevokeTokenSuccessfully() {
        // Given
        String tokenValue = "token-to-revoke";
        when(refreshTokenRepository.findByToken(tokenValue))
                .thenReturn(Optional.of(savedToken));

        // When
        refreshTokenService.revokeToken(tokenValue);

        // Then
        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(captor.capture());
        assertNotNull(captor.getValue().getRevokedAt());
    }

    @Test
    @DisplayName("Should not throw exception when revoking non-existent token")
    void shouldNotThrowExceptionWhenRevokingNonExistentToken() {
        // Given
        String tokenValue = "non-existent-token";
        when(refreshTokenRepository.findByToken(tokenValue))
                .thenReturn(Optional.empty());

        // When/Then
        assertDoesNotThrow(() -> {
            refreshTokenService.revokeToken(tokenValue);
        });
    }

    @Test
    @DisplayName("Should revoke all user tokens")
    void shouldRevokeAllUserTokens() {
        // Given
        when(refreshTokenRepository.findAllByUserAccount(userAccount))
                .thenReturn(List.of(existingToken));

        // When
        refreshTokenService.revokeAllUserTokens(userAccount);

        // Then
        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(captor.capture());
        assertNotNull(captor.getValue().getRevokedAt());
    }

    @Test
    @DisplayName("Should delete expired tokens")
    void shouldDeleteExpiredTokens() {
        // When
        refreshTokenService.deleteExpiredTokens();

        // Then
        verify(refreshTokenRepository).deleteExpiredTokens(any(LocalDateTime.class));
    }
}

