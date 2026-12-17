package com.vinda.vinda.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.controller.auth.AuthController;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.model.dto.user.LoginResponseDTO;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.monitoring.BusinessMetricsService;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.service.*;
import com.vinda.vinda.service.facade.AuthenticationFacade;
import com.vinda.vinda.service.facade.GoogleAuthFacade;
// Refactor 2026-04-27 (Decisión CEO 6=A): RegistrationStrategyFactory eliminada (commit 9cbaa2fc).
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.utils.SecurityUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Controller-layer tests for POST /api/auth/google.
 *
 * GoogleAuthFacade is mocked — this tests HTTP contract, request validation,
 * and status code mapping in AuthController.
 *
 * Tests 15–17 from the task brief:
 *  15. Valid mock token → 200 + JWT response
 *  16. Null/empty idToken → 400 (Bean Validation)
 *  17. Invalid token → 401
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AuthController — POST /api/auth/google")
class GoogleAuthControllerTest {

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    // All controller dependencies (only googleAuthFacade + businessMetricsService are exercised here)
    @Mock private UserAccountService userAccountService;
    @Mock private UserAccountRepository userAccountRepository;
    @Mock private ProfessionalProfileService professionalProfileService;
    @Mock private ClientProfileService clientProfileService;
    @Mock private JwtService jwtService;
    @Mock private RefreshTokenService refreshTokenService;
    @Mock private TokenBlacklistService tokenBlacklistService;
    @Mock private AuthenticationFacade authenticationFacade;
    @Mock private GoogleAuthFacade googleAuthFacade;
    // Mock RegistrationStrategyFactory removido — clase eliminada por refactor 2026-04-27.
    @Mock private CompanyConfigurationService companyConfigurationService;
    @Mock private CompanyService companyService;
    @Mock private UserRoleAssignmentService userRoleAssignmentService;
    @Mock private ProfessionalCompanyAssignmentService professionalCompanyAssignmentService;
    @Mock private EmployeeScheduleService employeeScheduleService;
    @Mock private ServiceService serviceService;
    @Mock private SecurityUtils securityUtils;
    @Mock private ProfessionalProfileRepository professionalProfileRepository;
    @Mock private BusinessMetricsService businessMetricsService;
    @Mock private FamilyMemberService familyMemberService;
    @Mock private PasswordResetService passwordResetService;
    @Mock private EmailVerificationService emailVerificationService;
    @Mock private BranchService branchService;
    @Mock private RoomService roomService;
    @Mock private com.vinda.vinda.repository.ProfessionalRoomAssignmentRepository professionalRoomAssignmentRepository;
    @Mock private LoginAttemptService loginAttemptService;

    @InjectMocks
    private AuthController authController;

    private static final String GOOGLE_ENDPOINT = "/api/auth/google";
    private static final String VALID_TOKEN = "valid.google.id.token";
    private static final String JWT = "generated.jwt.token";
    private static final String REFRESH = "refresh-token-value";

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(authController)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Test 15: Valid token → 200 + JWT response
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Test 15: Valid token → HTTP 200")
    class ValidToken {

        @Test
        @DisplayName("POST /api/auth/google with valid token returns 200 and JWT body")
        void validToken_returns200WithJwt() throws Exception {
            LoginResponseDTO loginResponse = LoginResponseDTO.builder()
                    .token(JWT)
                    .refreshToken(REFRESH)
                    .email("user@example.com")
                    // Refactor 2026-04-27: LoginResponseDTO.role → accountRole.
                    .accountRole(com.vinda.vinda.model.enums.AccountRole.USER)
                    .userId(1L)
                    .profileId(10L)
                    .firstName("Juan")
                    .lastName("Perez")
                    .build();

            when(googleAuthFacade.authenticateOrRegister(VALID_TOKEN)).thenReturn(loginResponse);
            doNothing().when(businessMetricsService).recordUserLogin(anyString());

            String requestBody = objectMapper.writeValueAsString(
                    new com.vinda.vinda.model.dto.user.GoogleAuthRequestDTO(VALID_TOKEN));

            mockMvc.perform(post(GOOGLE_ENDPOINT)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(requestBody))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.token").value(JWT))
                    .andExpect(jsonPath("$.refreshToken").value(REFRESH))
                    .andExpect(jsonPath("$.email").value("user@example.com"))
                    // Refactor 2026-04-27: LoginResponseDTO.role → accountRole
                    .andExpect(jsonPath("$.accountRole").value("USER"))
                    .andExpect(jsonPath("$.userId").value(1))
                    .andExpect(jsonPath("$.profileId").value(10));

            verify(googleAuthFacade).authenticateOrRegister(VALID_TOKEN);
            verify(businessMetricsService).recordUserLogin("google_oauth");
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Test 16: Null / empty idToken → 400 Bad Request
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Test 16: Missing/blank idToken → HTTP 400")
    class MissingToken {

        @Test
        @DisplayName("POST with null idToken → 400 Bad Request")
        void nullIdToken_returns400() throws Exception {
            String requestBody = "{\"idToken\": null}";

            mockMvc.perform(post(GOOGLE_ENDPOINT)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(requestBody))
                    .andExpect(status().isBadRequest());

            verifyNoInteractions(googleAuthFacade);
        }

        @Test
        @DisplayName("POST with empty idToken → 400 Bad Request")
        void emptyIdToken_returns400() throws Exception {
            String requestBody = "{\"idToken\": \"\"}";

            mockMvc.perform(post(GOOGLE_ENDPOINT)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(requestBody))
                    .andExpect(status().isBadRequest());

            verifyNoInteractions(googleAuthFacade);
        }

        @Test
        @DisplayName("POST with blank idToken (whitespace only) → 400 Bad Request")
        void blankIdToken_returns400() throws Exception {
            String requestBody = "{\"idToken\": \"   \"}";

            mockMvc.perform(post(GOOGLE_ENDPOINT)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(requestBody))
                    .andExpect(status().isBadRequest());

            verifyNoInteractions(googleAuthFacade);
        }

        @Test
        @DisplayName("POST with empty JSON body → 400 Bad Request")
        void emptyBody_returns400() throws Exception {
            mockMvc.perform(post(GOOGLE_ENDPOINT)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{}"))
                    .andExpect(status().isBadRequest());

            verifyNoInteractions(googleAuthFacade);
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Test 17: Invalid token → 401 Unauthorized
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Test 17: Invalid/expired token → HTTP 401")
    class InvalidToken {

        @Test
        @DisplayName("POST with rejected token from GoogleAuthFacade → 401")
        void invalidToken_returns401() throws Exception {
            when(googleAuthFacade.authenticateOrRegister(any()))
                    .thenThrow(new InvalidEntityException("Token de Google inválido o expirado."));

            String requestBody = objectMapper.writeValueAsString(
                    new com.vinda.vinda.model.dto.user.GoogleAuthRequestDTO("expired.token"));

            mockMvc.perform(post(GOOGLE_ENDPOINT)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(requestBody))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error").value("Token de Google inválido o expirado."));
        }

        @Test
        @DisplayName("POST with inactive account → 401 with user-friendly message")
        void inactiveAccount_returns401() throws Exception {
            when(googleAuthFacade.authenticateOrRegister(any()))
                    .thenThrow(new InvalidEntityException(
                            "Tu cuenta está inactiva o no verificada. Contactá soporte."));

            String requestBody = objectMapper.writeValueAsString(
                    new com.vinda.vinda.model.dto.user.GoogleAuthRequestDTO(VALID_TOKEN));

            mockMvc.perform(post(GOOGLE_ENDPOINT)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(requestBody))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error").exists());
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // @Size(max=4096) validation — oversized idToken
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Oversized idToken → HTTP 400 (REVIEW-DoS: token length guard)")
    class OversizedIdToken {

        @Test
        @DisplayName("POST with idToken of 4097 chars → 400 Bad Request")
        void oversizedIdToken_returns400() throws Exception {
            // Google JWT tokens are typically 900-1500 chars.
            // Sending 4097 chars must be rejected before reaching the facade.
            String oversizedToken = "a".repeat(4097);
            String requestBody = "{\"idToken\": \"" + oversizedToken + "\"}";

            mockMvc.perform(post(GOOGLE_ENDPOINT)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(requestBody))
                    .andExpect(status().isBadRequest());

            verifyNoInteractions(googleAuthFacade);
        }

        @Test
        @DisplayName("POST with idToken of exactly 4096 chars → accepted by validation layer")
        void maxSizeIdToken_isAcceptedByValidation() throws Exception {
            // The facade will reject it (not a real Google token), but validation passes.
            String maxToken = "a".repeat(4096);
            when(googleAuthFacade.authenticateOrRegister(any()))
                    .thenThrow(new InvalidEntityException("Token de Google inválido o expirado."));

            String requestBody = "{\"idToken\": \"" + maxToken + "\"}";

            mockMvc.perform(post(GOOGLE_ENDPOINT)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(requestBody))
                    .andExpect(status().isUnauthorized()); // passes validation, rejected by Google

            verify(googleAuthFacade).authenticateOrRegister(maxToken);
        }
    }
}
