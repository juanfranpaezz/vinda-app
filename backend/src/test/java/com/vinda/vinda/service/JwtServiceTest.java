package com.vinda.vinda.service;

import com.vinda.vinda.exception.ConfigurationException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.security.SignatureException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Date;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for JwtService.
 * Tests critical security functionality for JWT token generation and validation.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("JWT Service Tests")
class JwtServiceTest {

    @InjectMocks
    private JwtService jwtService;

    private static final String VALID_SECRET_KEY = "ThisIsAVeryLongSecretKeyForTestingPurposesAtLeast32Chars";
    private static final String SHORT_SECRET_KEY = "short";
    private static final String TEST_EMAIL = "test@example.com";
    private static final Long TEST_USER_ID = 1L;
    // Refactor 2026-04-27: TEST_ROLE pasa a AccountRole; TEST_COMPANIES nuevo arg.
    private static final com.vinda.vinda.model.enums.AccountRole TEST_ROLE = com.vinda.vinda.model.enums.AccountRole.USER;
    private static final java.util.List<com.vinda.vinda.model.dto.security.CompanyRoleEntry> TEST_COMPANIES = java.util.List.of();
    private static final Long TEST_PROFILE_ID = 100L;
    private static final Long TEST_EXPIRATION = 3600000L; // 1 hour

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(jwtService, "secretKey", VALID_SECRET_KEY);
        ReflectionTestUtils.setField(jwtService, "expiration", TEST_EXPIRATION);
        ReflectionTestUtils.setField(jwtService, "refreshExpiration", 604800000L); // 7 days
    }

    @Test
    @DisplayName("Should throw ConfigurationException when secret key is null")
    void shouldThrowExceptionWhenSecretKeyIsNull() {
        ReflectionTestUtils.setField(jwtService, "secretKey", null);
        
        assertThrows(ConfigurationException.class, () -> {
            ReflectionTestUtils.invokeMethod(jwtService, "validateSecretKey");
        });
    }

    @Test
    @DisplayName("Should throw ConfigurationException when secret key is empty")
    void shouldThrowExceptionWhenSecretKeyIsEmpty() {
        ReflectionTestUtils.setField(jwtService, "secretKey", "");
        
        assertThrows(ConfigurationException.class, () -> {
            ReflectionTestUtils.invokeMethod(jwtService, "validateSecretKey");
        });
    }

    @Test
    @DisplayName("Should throw ConfigurationException when secret key is too short")
    void shouldThrowExceptionWhenSecretKeyIsTooShort() {
        ReflectionTestUtils.setField(jwtService, "secretKey", SHORT_SECRET_KEY);
        
        ConfigurationException exception = assertThrows(ConfigurationException.class, () -> {
            ReflectionTestUtils.invokeMethod(jwtService, "validateSecretKey");
        });
        
        assertTrue(exception.getMessage().contains("at least 32 characters"));
    }

    @Test
    @DisplayName("Should generate valid access token")
    void shouldGenerateValidAccessToken() {
        String token = jwtService.generateToken(TEST_USER_ID, TEST_EMAIL, TEST_ROLE, TEST_COMPANIES, TEST_PROFILE_ID);
        
        assertNotNull(token);
        assertFalse(token.isEmpty());
        
        // Verify token can be parsed
        Claims claims = jwtService.extractAllClaims(token);
        assertEquals(TEST_EMAIL, claims.getSubject());
        assertEquals(TEST_USER_ID, claims.get("userId", Long.class));
        // Refactor 2026-04-27: claim "role" reemplazado por "accountRole" (USER/ADMIN).
        assertEquals(TEST_ROLE.name(), claims.get("accountRole", String.class));
        assertEquals(TEST_PROFILE_ID, claims.get("profileId", Long.class));
    }

    @Test
    @DisplayName("Should extract email from token")
    void shouldExtractEmailFromToken() {
        String token = jwtService.generateToken(TEST_USER_ID, TEST_EMAIL, TEST_ROLE, TEST_COMPANIES, TEST_PROFILE_ID);
        
        String extractedEmail = jwtService.extractEmail(token);
        
        assertEquals(TEST_EMAIL, extractedEmail);
    }

    @Test
    @DisplayName("Should extract user ID from token")
    void shouldExtractUserIdFromToken() {
        String token = jwtService.generateToken(TEST_USER_ID, TEST_EMAIL, TEST_ROLE, TEST_COMPANIES, TEST_PROFILE_ID);
        
        Long extractedUserId = jwtService.extractUserId(token);
        
        assertEquals(TEST_USER_ID, extractedUserId);
    }

    @Test
    @DisplayName("Should extract role from token")
    void shouldExtractRoleFromToken() {
        String token = jwtService.generateToken(TEST_USER_ID, TEST_EMAIL, TEST_ROLE, TEST_COMPANIES, TEST_PROFILE_ID);
        
        // Refactor 2026-04-27: extractRole deprecado — usar extractAccountRole.
        String extractedRole = jwtService.extractAccountRole(token);

        assertEquals(TEST_ROLE.name(), extractedRole);
    }

    @Test
    @DisplayName("Should extract profile ID from token")
    void shouldExtractProfileIdFromToken() {
        String token = jwtService.generateToken(TEST_USER_ID, TEST_EMAIL, TEST_ROLE, TEST_COMPANIES, TEST_PROFILE_ID);
        
        Long extractedProfileId = jwtService.extractProfileId(token);
        
        assertEquals(TEST_PROFILE_ID, extractedProfileId);
    }

    @Test
    @DisplayName("Should validate token with correct email")
    void shouldValidateTokenWithCorrectEmail() {
        String token = jwtService.generateToken(TEST_USER_ID, TEST_EMAIL, TEST_ROLE, TEST_COMPANIES, TEST_PROFILE_ID);
        
        Boolean isValid = jwtService.validateToken(token, TEST_EMAIL);
        
        assertTrue(isValid);
    }

    @Test
    @DisplayName("Should reject token with incorrect email")
    void shouldRejectTokenWithIncorrectEmail() {
        String token = jwtService.generateToken(TEST_USER_ID, TEST_EMAIL, TEST_ROLE, TEST_COMPANIES, TEST_PROFILE_ID);
        
        Boolean isValid = jwtService.validateToken(token, "wrong@example.com");
        
        assertFalse(isValid);
    }

    @Test
    @DisplayName("Should generate valid refresh token")
    void shouldGenerateValidRefreshToken() {
        String refreshToken = jwtService.generateRefreshToken(TEST_USER_ID, TEST_EMAIL);
        
        assertNotNull(refreshToken);
        assertFalse(refreshToken.isEmpty());
        
        // Verify refresh token can be parsed
        Claims claims = jwtService.extractAllClaims(refreshToken);
        assertEquals(TEST_EMAIL, claims.getSubject());
        assertEquals(TEST_USER_ID, claims.get("userId", Long.class));
        assertEquals("refresh", claims.get("type", String.class));
    }

    @Test
    @DisplayName("Should validate refresh token")
    void shouldValidateRefreshToken() {
        String refreshToken = jwtService.generateRefreshToken(TEST_USER_ID, TEST_EMAIL);
        
        Boolean isValid = jwtService.validateRefreshToken(refreshToken);
        
        assertTrue(isValid);
    }

    @Test
    @DisplayName("Should reject invalid refresh token")
    void shouldRejectInvalidRefreshToken() {
        // Generate access token (not refresh token)
        String accessToken = jwtService.generateToken(TEST_USER_ID, TEST_EMAIL, TEST_ROLE, TEST_COMPANIES, TEST_PROFILE_ID);
        
        Boolean isValid = jwtService.validateRefreshToken(accessToken);
        
        assertFalse(isValid);
    }

    @Test
    @DisplayName("Should reject token with invalid signature")
    void shouldRejectTokenWithInvalidSignature() {
        // Create a token with different secret
        JwtService otherService = new JwtService();
        ReflectionTestUtils.setField(otherService, "secretKey", "DifferentSecretKeyForTestingPurposesAtLeast32Chars");
        ReflectionTestUtils.setField(otherService, "expiration", TEST_EXPIRATION);
        ReflectionTestUtils.setField(otherService, "refreshExpiration", 604800000L);
        
        String token = otherService.generateToken(TEST_USER_ID, TEST_EMAIL, TEST_ROLE, TEST_COMPANIES, TEST_PROFILE_ID);
        
        // Try to validate with original service (different secret)
        assertThrows(SignatureException.class, () -> {
            jwtService.extractAllClaims(token);
        });
    }

    @Test
    @DisplayName("Should extract expiration time from token")
    void shouldExtractExpirationTimeFromToken() {
        String token = jwtService.generateToken(TEST_USER_ID, TEST_EMAIL, TEST_ROLE, TEST_COMPANIES, TEST_PROFILE_ID);
        
        Date expiration = jwtService.extractExpiration(token);
        long expirationMillis = jwtService.getExpirationTimeMillis(token);
        
        assertNotNull(expiration);
        assertTrue(expiration.after(new Date()));
        assertEquals(expiration.getTime(), expirationMillis);
    }

    @Test
    @DisplayName("Should handle expired token")
    void shouldHandleExpiredToken() throws InterruptedException {
        // Set very short expiration
        ReflectionTestUtils.setField(jwtService, "expiration", 100L); // 100ms
        
        String token = jwtService.generateToken(TEST_USER_ID, TEST_EMAIL, TEST_ROLE, TEST_COMPANIES, TEST_PROFILE_ID);
        
        // Wait for token to expire (add extra margin for slow systems)
        Thread.sleep(500);
        
        // Validating expired token should return false (exception is caught internally)
        // OR throw an exception (depending on implementation)
        try {
            Boolean isValid = jwtService.validateToken(token, TEST_EMAIL);
            assertFalse(isValid, "Expired token should be invalid");
        } catch (Exception e) {
            // Expected - expired token throws exception
            assertTrue(e.getMessage().contains("expired") || e.getMessage().contains("JWT"), 
                      "Exception should be related to JWT expiration");
        }
        
        // Extracting claims from expired token should throw exception
        assertThrows(Exception.class, () -> {
            jwtService.extractAllClaims(token);
        }, "Extracting claims from expired token should throw exception");
    }
}

