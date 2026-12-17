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
 * Additional edge-case unit tests for GoogleOAuthService.
 * Covers scenarios NOT in the primary GoogleOAuthServiceTest:
 *  - Extra whitespace / unusual JSON values
 *  - Empty string 'sub' / 'email' (blank but not missing)
 *  - email_verified with unexpected string values
 *  - GoogleOAuthService behaviour when tokeninfo returns HTTP error responses
 *  - RestTemplate exception types (HttpClientErrorException, etc.)
 *
 * Security review reference: REVIEW-1 through REVIEW-13 in GoogleOAuthService.java
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("GoogleOAuthService — additional edge-case tests")
class GoogleOAuthServiceAdditionalTest {

    @Mock
    private RestTemplate restTemplate;

    @InjectMocks
    private GoogleOAuthService googleOAuthService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private static final String CLIENT_ID = "test-client.apps.googleusercontent.com";
    private static final String VALID_TOKEN = "header.payload.signature";

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(googleOAuthService, "googleClientId", CLIENT_ID);
        ReflectionTestUtils.setField(googleOAuthService, "objectMapper", objectMapper);
    }

    // ──────────────────────────────────────────────────────────────────────────
    // email_verified edge values
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("email_verified edge values")
    class EmailVerifiedEdgeCases {

        @Test
        @DisplayName("email_verified='TRUE' (uppercase) is treated as verified")
        void emailVerifiedUppercase_isAccepted() {
            String json = buildJson("google123", "user@test.com", "TRUE", CLIENT_ID, "Name", null);
            stubResponse(json);

            GoogleOAuthService.GoogleUserInfo info = googleOAuthService.verifyToken(VALID_TOKEN);
            assertTrue(info.emailVerified());
        }

        @Test
        @DisplayName("email_verified='True' (mixed case) is treated as verified")
        void emailVerifiedMixedCase_isAccepted() {
            String json = buildJson("google123", "user@test.com", "True", CLIENT_ID, "Name", null);
            stubResponse(json);

            GoogleOAuthService.GoogleUserInfo info = googleOAuthService.verifyToken(VALID_TOKEN);
            assertTrue(info.emailVerified());
        }

        @Test
        @DisplayName("email_verified='1' (numeric) is NOT treated as verified → throws")
        void emailVerifiedNumericOne_notAccepted() {
            // Our check uses equalsIgnoreCase("true") — '1' must NOT pass
            String json = buildJson("google123", "user@test.com", "1", CLIENT_ID, "Name", null);
            stubResponse(json);

            assertThrows(InvalidEntityException.class,
                    () -> googleOAuthService.verifyToken(VALID_TOKEN));
        }

        @Test
        @DisplayName("email_verified absent (missing field) → throws")
        void emailVerifiedMissing_throwsException() {
            // JsonNode.path("email_verified").asText("false") returns "false" when field absent
            String json = "{\"sub\":\"g123\",\"email\":\"u@t.com\",\"aud\":\"" + CLIENT_ID + "\",\"name\":\"N\"}";
            stubResponse(json);

            assertThrows(InvalidEntityException.class,
                    () -> googleOAuthService.verifyToken(VALID_TOKEN));
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Empty vs blank required fields (sub / email)
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Empty-string required fields")
    class EmptyStringRequiredFields {

        @Test
        @DisplayName("sub = empty string → throws (blank check)")
        void emptyStringSub_throwsException() {
            String json = buildJson("", "user@test.com", "true", CLIENT_ID, "Name", null);
            stubResponse(json);

            assertThrows(InvalidEntityException.class,
                    () -> googleOAuthService.verifyToken(VALID_TOKEN));
        }

        @Test
        @DisplayName("email = empty string → throws (blank check)")
        void emptyStringEmail_throwsException() {
            String json = buildJson("google123", "", "true", CLIENT_ID, "Name", null);
            stubResponse(json);

            assertThrows(InvalidEntityException.class,
                    () -> googleOAuthService.verifyToken(VALID_TOKEN));
        }

        @Test
        @DisplayName("sub = whitespace only → throws (blank check)")
        void whitespaceSub_throwsException() {
            String json = buildJson("   ", "user@test.com", "true", CLIENT_ID, "Name", null);
            stubResponse(json);

            assertThrows(InvalidEntityException.class,
                    () -> googleOAuthService.verifyToken(VALID_TOKEN));
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // RestTemplate failure modes beyond simple RuntimeException
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("RestTemplate error variants")
    class RestTemplateErrorVariants {

        @Test
        @DisplayName("RestTemplate throws IllegalArgumentException → mapped to InvalidEntityException")
        void restTemplateIllegalArg_throwsInvalidEntity() {
            when(restTemplate.getForObject(anyString(), eq(String.class)))
                    .thenThrow(new IllegalArgumentException("Bad URL"));

            assertThrows(InvalidEntityException.class,
                    () -> googleOAuthService.verifyToken(VALID_TOKEN));
        }

        @Test
        @DisplayName("RestTemplate throws StackOverflowError (extreme) is NOT caught — propagates")
        void restTemplateStackOverflow_propagates() {
            // We only catch Exception, not Error — this is intentional in GoogleOAuthService.
            // This test documents that behaviour.
            when(restTemplate.getForObject(anyString(), eq(String.class)))
                    .thenThrow(new StackOverflowError());

            assertThrows(StackOverflowError.class,
                    () -> googleOAuthService.verifyToken(VALID_TOKEN));
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // JSON structure edge cases
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("JSON structure edge cases")
    class JsonStructureEdgeCases {

        @Test
        @DisplayName("Empty JSON object '{}' → throws (sub/email blank)")
        void emptyJsonObject_throwsException() {
            stubResponse("{}");
            assertThrows(InvalidEntityException.class,
                    () -> googleOAuthService.verifyToken(VALID_TOKEN));
        }

        @Test
        @DisplayName("JSON array (not object) → throws (parse/field failure)")
        void jsonArray_throwsException() {
            stubResponse("[\"sub\",\"email\"]");
            // readTree parses the array without error, but field lookups return missing nodes
            // → aud mismatch or sub/email blank → throws
            assertThrows(InvalidEntityException.class,
                    () -> googleOAuthService.verifyToken(VALID_TOKEN));
        }

        @Test
        @DisplayName("JSON with extra unknown fields is tolerated (only known fields used)")
        void extraFields_areIgnored() {
            String json = "{\"sub\":\"g123\",\"email\":\"u@t.com\",\"email_verified\":\"true\","
                    + "\"aud\":\"" + CLIENT_ID + "\",\"name\":\"N\",\"unknown_field\":\"whatever\","
                    + "\"another\":12345}";
            stubResponse(json);

            GoogleOAuthService.GoogleUserInfo info = googleOAuthService.verifyToken(VALID_TOKEN);
            assertNotNull(info);
            assertEquals("g123", info.googleId());
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Helpers
    // ──────────────────────────────────────────────────────────────────────────

    private void stubResponse(String json) {
        when(restTemplate.getForObject(anyString(), eq(String.class))).thenReturn(json);
    }

    private String buildJson(String sub, String email, String emailVerified,
                             String aud, String name, String picture) {
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"sub\":\"").append(sub).append("\",");
        sb.append("\"email\":\"").append(email).append("\",");
        sb.append("\"email_verified\":\"").append(emailVerified).append("\",");
        sb.append("\"aud\":\"").append(aud).append("\",");
        sb.append("\"name\":\"").append(name).append("\"");
        if (picture != null) {
            sb.append(",\"picture\":\"").append(picture).append("\"");
        }
        sb.append("}");
        return sb.toString();
    }
}
