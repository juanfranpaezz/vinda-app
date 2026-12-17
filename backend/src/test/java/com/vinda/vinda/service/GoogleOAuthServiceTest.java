package com.vinda.vinda.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.exception.InvalidEntityException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for GoogleOAuthService.
 * All calls to the real Google tokeninfo endpoint are mocked via RestTemplate.
 *
 * Security findings covered:
 *  - REVIEW-1: blank google.client.id must throw before any HTTP call
 *  - REVIEW-6 (observability): token URL structure is not tested to avoid exposing it
 *  - Audience mismatch rejection
 *  - Expired / error token rejection
 *  - email_verified=false rejection
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("GoogleOAuthService — unit tests")
class GoogleOAuthServiceTest {

    @Mock
    private RestTemplate restTemplate;

    @InjectMocks
    private GoogleOAuthService googleOAuthService;

    // Use a real ObjectMapper — it has no side-effects and avoids JSON stub fragility
    private final ObjectMapper objectMapper = new ObjectMapper();

    private static final String CLIENT_ID = "test-client-id.apps.googleusercontent.com";
    private static final String VALID_TOKEN = "valid.google.id.token";
    private static final String GOOGLE_ID = "1234567890";
    private static final String EMAIL = "user@example.com";
    private static final String NAME = "Juan Perez";
    private static final String PICTURE = "https://lh3.googleusercontent.com/photo.jpg";

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(googleOAuthService, "googleClientId", CLIENT_ID);
        ReflectionTestUtils.setField(googleOAuthService, "objectMapper", objectMapper);
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Helpers
    // ──────────────────────────────────────────────────────────────────────────

    private String buildTokenInfoJson(String sub, String email, String emailVerified,
                                     String aud, String name, String picture) {
        return String.format(
                "{\"sub\":\"%s\",\"email\":\"%s\",\"email_verified\":\"%s\"," +
                "\"aud\":\"%s\",\"name\":\"%s\",\"picture\":\"%s\"}",
                sub, email, emailVerified, aud, name, picture != null ? picture : "");
    }

    private void stubGoogleResponse(String json) {
        when(restTemplate.getForObject(anyString(), eq(String.class))).thenReturn(json);
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Test group 1: REVIEW-1 — missing google.client.id
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("REVIEW-1: google.client.id configuration guard")
    class ClientIdConfigurationGuard {

        @Test
        @DisplayName("Blank google.client.id throws InvalidEntityException before HTTP call")
        void blankClientId_throwsBeforeHttpCall() {
            ReflectionTestUtils.setField(googleOAuthService, "googleClientId", "");

            InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                    () -> googleOAuthService.verifyToken(VALID_TOKEN));

            assertTrue(ex.getMessage().contains("disponible"),
                    "User-facing message should indicate service unavailability");
            // Must NOT reach the HTTP call
            verifyNoInteractions(restTemplate);
        }

        @Test
        @DisplayName("Whitespace-only google.client.id throws before HTTP call")
        void whitespaceClientId_throwsBeforeHttpCall() {
            ReflectionTestUtils.setField(googleOAuthService, "googleClientId", "   ");

            assertThrows(InvalidEntityException.class,
                    () -> googleOAuthService.verifyToken(VALID_TOKEN));

            verifyNoInteractions(restTemplate);
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Test group 2: Valid token → correct GoogleUserInfo
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Valid token scenarios")
    class ValidTokenScenarios {

        @Test
        @DisplayName("Valid token returns GoogleUserInfo with all fields populated correctly")
        void validToken_returnsCorrectGoogleUserInfo() {
            String json = buildTokenInfoJson(GOOGLE_ID, EMAIL, "true", CLIENT_ID, NAME, PICTURE);
            stubGoogleResponse(json);

            GoogleOAuthService.GoogleUserInfo info = googleOAuthService.verifyToken(VALID_TOKEN);

            assertNotNull(info);
            assertEquals(GOOGLE_ID, info.googleId());
            assertEquals(EMAIL, info.email());
            assertEquals(NAME, info.name());
            assertEquals(PICTURE, info.pictureUrl());
            assertTrue(info.emailVerified());
        }

        @Test
        @DisplayName("Valid token with null picture returns null pictureUrl")
        void validToken_nullPicture_returnsNullPictureUrl() {
            // Google sometimes omits the picture field entirely
            String json = String.format(
                    "{\"sub\":\"%s\",\"email\":\"%s\",\"email_verified\":\"true\"," +
                    "\"aud\":\"%s\",\"name\":\"%s\"}",
                    GOOGLE_ID, EMAIL, CLIENT_ID, NAME);
            stubGoogleResponse(json);

            GoogleOAuthService.GoogleUserInfo info = googleOAuthService.verifyToken(VALID_TOKEN);

            assertNull(info.pictureUrl());
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Test group 3: Token errors from Google
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Invalid token scenarios (Google error responses)")
    class InvalidTokenScenarios {

        @Test
        @DisplayName("Google returns error_description → throws InvalidEntityException")
        void googleErrorDescription_throwsException() {
            String json = "{\"error_description\":\"Invalid Value\"}";
            stubGoogleResponse(json);

            InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                    () -> googleOAuthService.verifyToken(VALID_TOKEN));

            // REVIEW-13: error_description must NOT appear in user-facing message
            assertFalse(ex.getMessage().contains("Invalid Value"),
                    "Raw Google error_description must not be exposed to clients");
            assertTrue(ex.getMessage().contains("inválido") || ex.getMessage().contains("expirado"),
                    "User-facing message should be generic");
        }

        @Test
        @DisplayName("HTTP call to Google throws exception → invalid token exception")
        void httpCallFails_throwsInvalidEntityException() {
            when(restTemplate.getForObject(anyString(), eq(String.class)))
                    .thenThrow(new RuntimeException("Connection refused"));

            InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                    () -> googleOAuthService.verifyToken(VALID_TOKEN));

            assertNotNull(ex.getMessage());
        }

        @Test
        @DisplayName("Google returns null response body → throws InvalidEntityException")
        void nullResponseBody_throwsException() {
            when(restTemplate.getForObject(anyString(), eq(String.class))).thenReturn(null);

            assertThrows(InvalidEntityException.class,
                    () -> googleOAuthService.verifyToken(VALID_TOKEN));
        }

        @Test
        @DisplayName("Google returns non-JSON response → throws InvalidEntityException")
        void malformedJson_throwsException() {
            stubGoogleResponse("not-json-at-all");

            assertThrows(InvalidEntityException.class,
                    () -> googleOAuthService.verifyToken(VALID_TOKEN));
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Test group 4: Audience (aud) validation
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Audience (aud) claim validation")
    class AudienceValidation {

        @Test
        @DisplayName("Token with wrong aud → throws InvalidEntityException")
        void wrongAudience_throwsException() {
            String json = buildTokenInfoJson(GOOGLE_ID, EMAIL, "true",
                    "other-app.apps.googleusercontent.com", NAME, PICTURE);
            stubGoogleResponse(json);

            InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                    () -> googleOAuthService.verifyToken(VALID_TOKEN));

            assertTrue(ex.getMessage().contains("aplicación"),
                    "Error message should mention application mismatch");
        }

        @Test
        @DisplayName("Token with missing aud field → throws InvalidEntityException")
        void missingAudience_throwsException() {
            String json = String.format(
                    "{\"sub\":\"%s\",\"email\":\"%s\",\"email_verified\":\"true\",\"name\":\"%s\"}",
                    GOOGLE_ID, EMAIL, NAME);
            stubGoogleResponse(json);

            assertThrows(InvalidEntityException.class,
                    () -> googleOAuthService.verifyToken(VALID_TOKEN));
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Test group 5: email_verified validation
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("email_verified claim validation")
    class EmailVerifiedValidation {

        @Test
        @DisplayName("email_verified=false → throws InvalidEntityException")
        void emailNotVerified_throwsException() {
            String json = buildTokenInfoJson(GOOGLE_ID, EMAIL, "false", CLIENT_ID, NAME, PICTURE);
            stubGoogleResponse(json);

            InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                    () -> googleOAuthService.verifyToken(VALID_TOKEN));

            assertTrue(ex.getMessage().contains("verificado"),
                    "Error message should mention email verification");
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Test group 6: Missing required fields
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Missing required claims (sub / email)")
    class MissingRequiredClaims {

        @Test
        @DisplayName("Missing sub (googleId) → throws InvalidEntityException")
        void missingSubClaim_throwsException() {
            String json = String.format(
                    "{\"email\":\"%s\",\"email_verified\":\"true\",\"aud\":\"%s\",\"name\":\"%s\"}",
                    EMAIL, CLIENT_ID, NAME);
            stubGoogleResponse(json);

            assertThrows(InvalidEntityException.class,
                    () -> googleOAuthService.verifyToken(VALID_TOKEN));
        }

        @Test
        @DisplayName("Missing email claim → throws InvalidEntityException")
        void missingEmailClaim_throwsException() {
            String json = String.format(
                    "{\"sub\":\"%s\",\"email_verified\":\"true\",\"aud\":\"%s\",\"name\":\"%s\"}",
                    GOOGLE_ID, CLIENT_ID, NAME);
            stubGoogleResponse(json);

            assertThrows(InvalidEntityException.class,
                    () -> googleOAuthService.verifyToken(VALID_TOKEN));
        }
    }
}
