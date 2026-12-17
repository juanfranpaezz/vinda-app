package com.vinda.vinda.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for TokenBlacklistService.
 * Tests token blacklisting functionality for logout and token revocation.
 */
@DisplayName("Token Blacklist Service Tests")
class TokenBlacklistServiceTest {

    private TokenBlacklistService tokenBlacklistService;

    @BeforeEach
    void setUp() {
        tokenBlacklistService = new TokenBlacklistService();
    }

    @Test
    @DisplayName("Should blacklist token successfully")
    void shouldBlacklistTokenSuccessfully() {
        // Given
        String token = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiJ0ZXN0QGV4YW1wbGUuY29tIn0.test";
        long expirationTime = System.currentTimeMillis() + 3600000; // 1 hour from now

        // When
        tokenBlacklistService.blacklistToken(token, expirationTime);

        // Then
        assertTrue(tokenBlacklistService.isTokenBlacklisted(token));
    }

    @Test
    @DisplayName("Should return false for non-blacklisted token")
    void shouldReturnFalseForNonBlacklistedToken() {
        // Given
        String token = "non-blacklisted-token";

        // When
        boolean isBlacklisted = tokenBlacklistService.isTokenBlacklisted(token);

        // Then
        assertFalse(isBlacklisted);
    }

    @Test
    @DisplayName("Should handle long tokens by using hash")
    void shouldHandleLongTokensByUsingHash() {
        // Given
        String longToken = "a".repeat(100); // Very long token
        long expirationTime = System.currentTimeMillis() + 3600000;

        // When
        tokenBlacklistService.blacklistToken(longToken, expirationTime);

        // Then
        assertTrue(tokenBlacklistService.isTokenBlacklisted(longToken));
    }

    @Test
    @DisplayName("Should handle short tokens")
    void shouldHandleShortTokens() {
        // Given
        String shortToken = "short";
        long expirationTime = System.currentTimeMillis() + 3600000;

        // When
        tokenBlacklistService.blacklistToken(shortToken, expirationTime);

        // Then
        assertTrue(tokenBlacklistService.isTokenBlacklisted(shortToken));
    }

    @Test
    @DisplayName("Should blacklist multiple tokens independently")
    void shouldBlacklistMultipleTokensIndependently() {
        // Given
        String token1 = "token1";
        String token2 = "token2";
        long expirationTime = System.currentTimeMillis() + 3600000;

        // When
        tokenBlacklistService.blacklistToken(token1, expirationTime);
        tokenBlacklistService.blacklistToken(token2, expirationTime);

        // Then
        assertTrue(tokenBlacklistService.isTokenBlacklisted(token1));
        assertTrue(tokenBlacklistService.isTokenBlacklisted(token2));
    }

    @Test
    @DisplayName("Should handle expired tokens")
    void shouldHandleExpiredTokens() {
        // Given
        String token = "expired-token";
        long pastExpiration = System.currentTimeMillis() - 1000; // 1 second ago

        // When
        tokenBlacklistService.blacklistToken(token, pastExpiration);

        // Then - When checking, expired tokens should be removed and return false
        boolean isBlacklisted = tokenBlacklistService.isTokenBlacklisted(token);
        assertFalse(isBlacklisted, "Expired token should be removed when checked");
    }

    @Test
    @DisplayName("Should cleanup expired tokens automatically")
    void shouldCleanupExpiredTokensAutomatically() {
        // Given: Add expired and active tokens
        String expiredToken1 = "expired-token-1";
        String expiredToken2 = "expired-token-2";
        String activeToken = "active-token";
        
        long pastExpiration = System.currentTimeMillis() - 1000;
        long futureExpiration = System.currentTimeMillis() + 3600000;
        
        tokenBlacklistService.blacklistToken(expiredToken1, pastExpiration);
        tokenBlacklistService.blacklistToken(expiredToken2, pastExpiration);
        tokenBlacklistService.blacklistToken(activeToken, futureExpiration);
        
        // When: Run cleanup
        tokenBlacklistService.cleanupExpiredTokens();
        
        // Then: Only active token remains
        assertFalse(tokenBlacklistService.isTokenBlacklisted(expiredToken1));
        assertFalse(tokenBlacklistService.isTokenBlacklisted(expiredToken2));
        assertTrue(tokenBlacklistService.isTokenBlacklisted(activeToken));
    }

    @Test
    @DisplayName("Should clear all blacklisted tokens")
    void shouldClearAllBlacklistedTokens() {
        // Given: Add multiple tokens
        tokenBlacklistService.blacklistToken("token1", System.currentTimeMillis() + 3600000);
        tokenBlacklistService.blacklistToken("token2", System.currentTimeMillis() + 3600000);
        tokenBlacklistService.blacklistToken("token3", System.currentTimeMillis() + 3600000);
        
        assertEquals(3, tokenBlacklistService.getBlacklistSize());
        
        // When
        tokenBlacklistService.clearBlacklist();
        
        // Then
        assertEquals(0, tokenBlacklistService.getBlacklistSize());
        assertFalse(tokenBlacklistService.isTokenBlacklisted("token1"));
        assertFalse(tokenBlacklistService.isTokenBlacklisted("token2"));
        assertFalse(tokenBlacklistService.isTokenBlacklisted("token3"));
    }

    @Test
    @DisplayName("Should report blacklist size correctly")
    void shouldReportBlacklistSizeCorrectly() {
        // Given
        assertEquals(0, tokenBlacklistService.getBlacklistSize());
        
        // When
        tokenBlacklistService.blacklistToken("token1", System.currentTimeMillis() + 3600000);
        tokenBlacklistService.blacklistToken("token2", System.currentTimeMillis() + 3600000);
        
        // Then
        assertEquals(2, tokenBlacklistService.getBlacklistSize());
    }

    @Test
    @DisplayName("Should handle concurrent blacklisting")
    void shouldHandleConcurrentBlacklisting() throws InterruptedException {
        // Given: Create multiple threads
        int threadCount = 10;
        int tokensPerThread = 10;
        Thread[] threads = new Thread[threadCount];
        
        // When: Blacklist tokens concurrently
        for (int i = 0; i < threadCount; i++) {
            final int threadId = i;
            threads[i] = new Thread(() -> {
                for (int j = 0; j < tokensPerThread; j++) {
                    String token = "thread-" + threadId + "-token-" + j;
                    tokenBlacklistService.blacklistToken(token, System.currentTimeMillis() + 3600000);
                }
            });
            threads[i].start();
        }
        
        // Wait for all threads to complete
        for (Thread thread : threads) {
            thread.join();
        }
        
        // Then: All tokens should be blacklisted
        assertEquals(threadCount * tokensPerThread, tokenBlacklistService.getBlacklistSize());
    }
}

