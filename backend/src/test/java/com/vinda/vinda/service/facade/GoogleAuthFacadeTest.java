package com.vinda.vinda.service.facade;

import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.model.dto.user.LoginResponseDTO;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.RefreshToken;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.AuthProvider;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.ClientProfileRepository;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.service.FamilyMemberService;
import com.vinda.vinda.service.GoogleOAuthService;
import com.vinda.vinda.service.JwtService;
import com.vinda.vinda.service.RefreshTokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for GoogleAuthFacade.
 *
 * GoogleOAuthService is mocked — no real HTTP calls to Google.
 * Covers all cases from the task brief + security review findings:
 *  - REVIEW-2: XSS via name (sanitization verified)
 *  - REVIEW-3: disabled/unverified accounts must be blocked in all flows
 *  - REVIEW-12: javascript: picture URL must be rejected (null-out)
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("GoogleAuthFacade — unit tests")
class GoogleAuthFacadeTest {

    @Mock private GoogleOAuthService googleOAuthService;
    @Mock private UserAccountRepository userAccountRepository;
    @Mock private ClientProfileRepository clientProfileRepository;
    @Mock private JwtService jwtService;
    @Mock private RefreshTokenService refreshTokenService;
    @Mock private FamilyMemberService familyMemberService;
    @Mock private com.vinda.vinda.service.UserRoleAssignmentService userRoleAssignmentService;

    @InjectMocks
    private GoogleAuthFacade googleAuthFacade;

    // ── Fixtures ──────────────────────────────────────────────────────────────

    private static final String RAW_TOKEN = "raw.google.token";
    private static final String GOOGLE_ID = "google-sub-12345";
    private static final String EMAIL = "juan@example.com";
    private static final String NAME = "Juan Perez";
    private static final String PICTURE = "https://lh3.googleusercontent.com/pic.jpg";
    private static final String JWT = "generated.jwt.token";
    private static final String REFRESH = "refresh-token-value";

    private GoogleOAuthService.GoogleUserInfo validInfo;
    private RefreshToken stubRefreshToken;

    @BeforeEach
    void setUp() {
        validInfo = new GoogleOAuthService.GoogleUserInfo(GOOGLE_ID, EMAIL, NAME, PICTURE, true);

        stubRefreshToken = RefreshToken.builder()
                .id(1L)
                .token(REFRESH)
                .expiresAt(LocalDateTime.now().plusDays(7))
                .build();

        // Common stubs used by most tests
        lenient().when(googleOAuthService.verifyToken(RAW_TOKEN)).thenReturn(validInfo);
        // Refactor 2026-04-27: nueva firma generateToken(userId, email, AccountRole, companies, profileId).
        lenient().when(jwtService.generateToken(anyLong(), anyString(), any(com.vinda.vinda.model.enums.AccountRole.class),
                anyList(), anyLong())).thenReturn(JWT);
        lenient().when(refreshTokenService.createRefreshToken(any())).thenReturn(stubRefreshToken);
        lenient().doNothing().when(familyMemberService).checkAndLinkNewAccount(any());
        // Refactor 2026-04-27 fase 4: GoogleAuthFacade.authenticateOrRegister() invoca userRoleAssignmentService.findActiveByUserAccount()
        lenient().when(userRoleAssignmentService.findActiveByUserAccount(any())).thenReturn(java.util.List.of());
    }

    // Helper to build an active, verified ClientProfile-less user account
    private UserAccount activeAccount(Long id) {
        return UserAccount.builder()
                .id(id)
                .email(EMAIL)
                .fullName(NAME)
                .googleId(GOOGLE_ID)
                .role(com.vinda.vinda.model.enums.AccountRole.USER) // refactor 2026-04-27
                .isActive(true)
                .emailVerified(true)
                .emailVerifiedAt(LocalDateTime.now().minusDays(1))
                .authProvider(AuthProvider.GOOGLE)
                .build();
    }

    private ClientProfile stubProfile(UserAccount account, Long profileId) {
        return ClientProfile.builder().id(profileId).userAccount(account).fullName(NAME).build();
    }

    private void stubNoExistingAccount() {
        lenient().when(userAccountRepository.findByGoogleId(GOOGLE_ID)).thenReturn(Optional.empty());
        lenient().when(userAccountRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Case 1: New user (no existing account)
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Case 3: New user registration")
    class NewUserRegistration {

        @Test
        @DisplayName("New user creates account with authProvider=GOOGLE, role=CLIENT, returns JWT")
        void newUser_createsAccountAndReturnsJwt() {
            stubNoExistingAccount();
            UserAccount saved = activeAccount(99L);
            when(userAccountRepository.save(any(UserAccount.class))).thenReturn(saved);
            when(clientProfileRepository.findByUserAccount(saved)).thenReturn(Optional.empty());
            ClientProfile profile = stubProfile(saved, 200L);
            when(clientProfileRepository.save(any(ClientProfile.class))).thenReturn(profile);

            LoginResponseDTO response = googleAuthFacade.authenticateOrRegister(RAW_TOKEN);

            // Verify persisted account properties
            ArgumentCaptor<UserAccount> accountCaptor = ArgumentCaptor.forClass(UserAccount.class);
            verify(userAccountRepository).save(accountCaptor.capture());
            UserAccount persisted = accountCaptor.getValue();

            assertEquals(AuthProvider.GOOGLE, persisted.getAuthProvider());
            // Refactor 2026-04-27: AccountRole.USER reemplaza com.vinda.vinda.model.enums.AccountRole.USER.
            assertEquals(com.vinda.vinda.model.enums.AccountRole.USER, persisted.getRole());
            assertTrue(Boolean.TRUE.equals(persisted.getEmailVerified()),
                    "Google login should mark email as verified");
            assertTrue(Boolean.TRUE.equals(persisted.getIsActive()));
            assertEquals(JWT, response.getToken());
            assertEquals(REFRESH, response.getRefreshToken());
        }

        @Test
        @DisplayName("New user — ClientProfile is also created when missing")
        void newUser_createsClientProfile() {
            stubNoExistingAccount();
            UserAccount saved = activeAccount(99L);
            when(userAccountRepository.save(any(UserAccount.class))).thenReturn(saved);
            when(clientProfileRepository.findByUserAccount(saved)).thenReturn(Optional.empty());
            ClientProfile profile = stubProfile(saved, 200L);
            when(clientProfileRepository.save(any(ClientProfile.class))).thenReturn(profile);

            googleAuthFacade.authenticateOrRegister(RAW_TOKEN);

            verify(clientProfileRepository).save(any(ClientProfile.class));
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // passwordHash NOT NULL constraint — critical fix 2026-04-11
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("createsUserWithEmptyPasswordHash — DB constraint fix")
    class PasswordHashConstraint {

        @Test
        @DisplayName("New Google OAuth user is saved with passwordHash='' (not null) to satisfy DB NOT NULL constraint")
        void createsUserWithEmptyPasswordHash() {
            stubNoExistingAccount();
            UserAccount saved = activeAccount(99L);
            when(userAccountRepository.save(any(UserAccount.class))).thenReturn(saved);
            when(clientProfileRepository.findByUserAccount(saved)).thenReturn(Optional.empty());
            when(clientProfileRepository.save(any(ClientProfile.class)))
                    .thenReturn(stubProfile(saved, 200L));

            googleAuthFacade.authenticateOrRegister(RAW_TOKEN);

            ArgumentCaptor<UserAccount> captor = ArgumentCaptor.forClass(UserAccount.class);
            verify(userAccountRepository).save(captor.capture());
            UserAccount persisted = captor.getValue();

            assertNotNull(persisted.getPasswordHash(),
                    "passwordHash must not be null — DB column is NOT NULL in production");
            assertEquals("", persisted.getPasswordHash(),
                    "OAuth users must have passwordHash='' (empty string, never a valid BCrypt hash)");
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Case 2: Existing user by googleId
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Case 1: Login by googleId")
    class LoginByGoogleId {

        @Test
        @DisplayName("Existing account by googleId → logs in and returns JWT")
        void existingGoogleId_logsInAndReturnsJwt() {
            UserAccount existing = activeAccount(10L);
            when(userAccountRepository.findByGoogleId(GOOGLE_ID)).thenReturn(Optional.of(existing));
            when(clientProfileRepository.findByUserAccount(existing))
                    .thenReturn(Optional.of(stubProfile(existing, 100L)));

            LoginResponseDTO response = googleAuthFacade.authenticateOrRegister(RAW_TOKEN);

            assertEquals(JWT, response.getToken());
            // Should NOT try to save a new account
            verify(userAccountRepository, never()).save(any());
        }

        @Test
        @DisplayName("REVIEW-3: Existing googleId but isActive=false → throws InvalidEntityException")
        void existingGoogleId_inactive_throwsException() {
            UserAccount inactive = UserAccount.builder()
                    .id(10L).email(EMAIL).googleId(GOOGLE_ID)
                    .role(com.vinda.vinda.model.enums.AccountRole.USER) // refactor 2026-04-27.isActive(false).emailVerified(true)
                    .build();
            when(userAccountRepository.findByGoogleId(GOOGLE_ID)).thenReturn(Optional.of(inactive));

            InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                    () -> googleAuthFacade.authenticateOrRegister(RAW_TOKEN));

            assertTrue(ex.getMessage().contains("inactiva") || ex.getMessage().contains("soporte"),
                    "Error should indicate account is inactive");
        }

        @Test
        @DisplayName("REVIEW-3: Existing googleId but emailVerified=false → throws InvalidEntityException")
        void existingGoogleId_emailNotVerified_throwsException() {
            UserAccount unverified = UserAccount.builder()
                    .id(10L).email(EMAIL).googleId(GOOGLE_ID)
                    .role(com.vinda.vinda.model.enums.AccountRole.USER) // refactor 2026-04-27.isActive(true).emailVerified(false)
                    .build();
            when(userAccountRepository.findByGoogleId(GOOGLE_ID)).thenReturn(Optional.of(unverified));

            assertThrows(InvalidEntityException.class,
                    () -> googleAuthFacade.authenticateOrRegister(RAW_TOKEN));
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Case 3: Existing user by email (merge)
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Case 2: Merge by email")
    class MergeByEmail {

        @Test
        @DisplayName("Existing email account (no googleId) → sets googleId, returns JWT")
        void existingEmail_setsGoogleIdAndReturnsJwt() {
            UserAccount emailOnly = UserAccount.builder()
                    .id(20L).email(EMAIL).fullName(NAME)
                    .role(com.vinda.vinda.model.enums.AccountRole.USER) // refactor 2026-04-27
                    .isActive(true)
                    .emailVerified(true)
                    .authProvider(AuthProvider.EMAIL)
                    .build();

            when(userAccountRepository.findByGoogleId(GOOGLE_ID)).thenReturn(Optional.empty());
            when(userAccountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(emailOnly));
            when(clientProfileRepository.findByUserAccount(emailOnly))
                    .thenReturn(Optional.of(stubProfile(emailOnly, 100L)));

            LoginResponseDTO response = googleAuthFacade.authenticateOrRegister(RAW_TOKEN);

            assertEquals(GOOGLE_ID, emailOnly.getGoogleId(),
                    "Merge should set googleId on existing account");
            assertEquals(JWT, response.getToken());
        }

        @Test
        @DisplayName("REVIEW-3: Merged account with isActive=false → throws InvalidEntityException")
        void mergeEmail_inactive_throwsException() {
            UserAccount inactive = UserAccount.builder()
                    .id(20L).email(EMAIL).role(com.vinda.vinda.model.enums.AccountRole.USER)
                    .isActive(false).emailVerified(true)
                    .build();

            when(userAccountRepository.findByGoogleId(GOOGLE_ID)).thenReturn(Optional.empty());
            when(userAccountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(inactive));

            InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                    () -> googleAuthFacade.authenticateOrRegister(RAW_TOKEN));

            assertTrue(ex.getMessage().contains("inactiva") || ex.getMessage().contains("soporte"));
        }

        @Test
        @DisplayName("REVIEW-3: Merged account with emailVerified=false → throws InvalidEntityException")
        void mergeEmail_emailNotVerified_throwsException() {
            UserAccount unverified = UserAccount.builder()
                    .id(20L).email(EMAIL).role(com.vinda.vinda.model.enums.AccountRole.USER)
                    .isActive(true).emailVerified(false)
                    .build();

            when(userAccountRepository.findByGoogleId(GOOGLE_ID)).thenReturn(Optional.empty());
            when(userAccountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(unverified));

            assertThrows(InvalidEntityException.class,
                    () -> googleAuthFacade.authenticateOrRegister(RAW_TOKEN));
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Sanitization tests (REVIEW-2 / REVIEW-12)
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("REVIEW-2 + REVIEW-12: Input sanitization")
    class InputSanitization {

        @Test
        @DisplayName("REVIEW-2: Name with XSS characters is sanitized before storing")
        void xssNameIsSanitizedBeforeStoring() {
            // InputSanitizer.sanitizeName uses a strict ALLOWLIST: only letters (incl. Unicode),
            // digits, spaces, hyphens, apostrophes and dots pass through.
            // All other characters (angle brackets, parentheses, quotes) are stripped entirely.
            String xssName = "<script>alert('xss')</script>Juan";
            GoogleOAuthService.GoogleUserInfo xssInfo =
                    new GoogleOAuthService.GoogleUserInfo(GOOGLE_ID, EMAIL, xssName, PICTURE, true);
            when(googleOAuthService.verifyToken(RAW_TOKEN)).thenReturn(xssInfo);

            stubNoExistingAccount();
            UserAccount saved = activeAccount(99L);
            when(userAccountRepository.save(any(UserAccount.class))).thenReturn(saved);
            when(clientProfileRepository.findByUserAccount(saved)).thenReturn(Optional.empty());
            when(clientProfileRepository.save(any(ClientProfile.class)))
                    .thenReturn(stubProfile(saved, 200L));

            googleAuthFacade.authenticateOrRegister(RAW_TOKEN);

            ArgumentCaptor<UserAccount> captor = ArgumentCaptor.forClass(UserAccount.class);
            verify(userAccountRepository).save(captor.capture());
            String storedName = captor.getValue().getFullName();

            // The allowlist strips < > ( ) ' characters — angle brackets and parens are gone.
            // The remaining content is letter-only fragments: "scriptalertxssscriptJuan"
            assertNotNull(storedName);
            assertFalse(storedName.contains("<"),
                    "Stored name must not contain '<' (angle bracket stripped by allowlist)");
            assertFalse(storedName.contains(">"),
                    "Stored name must not contain '>' (angle bracket stripped by allowlist)");
            assertFalse(storedName.contains("("),
                    "Stored name must not contain '(' (stripped by allowlist)");
            assertFalse(storedName.contains(")"),
                    "Stored name must not contain ')' (stripped by allowlist)");
            // Verify the safe part of the name survives
            assertTrue(storedName.contains("Juan"),
                    "Safe portion of name should survive sanitization");
        }

        @Test
        @DisplayName("REVIEW-12: javascript: picture URL is set to null (rejected)")
        void javascriptPictureUrl_isSetToNull() {
            String dangerousUrl = "javascript:alert('xss')";
            GoogleOAuthService.GoogleUserInfo dangerousInfo =
                    new GoogleOAuthService.GoogleUserInfo(GOOGLE_ID, EMAIL, NAME, dangerousUrl, true);
            when(googleOAuthService.verifyToken(RAW_TOKEN)).thenReturn(dangerousInfo);

            stubNoExistingAccount();
            UserAccount saved = activeAccount(99L);
            when(userAccountRepository.save(any(UserAccount.class))).thenReturn(saved);
            when(clientProfileRepository.findByUserAccount(saved)).thenReturn(Optional.empty());
            when(clientProfileRepository.save(any(ClientProfile.class)))
                    .thenReturn(stubProfile(saved, 200L));

            googleAuthFacade.authenticateOrRegister(RAW_TOKEN);

            ArgumentCaptor<UserAccount> captor = ArgumentCaptor.forClass(UserAccount.class);
            verify(userAccountRepository).save(captor.capture());
            assertNull(captor.getValue().getProfilePictureUrl(),
                    "javascript: picture URL must be discarded (null stored)");
        }

        @Test
        @DisplayName("REVIEW-12: http:// picture URL is rejected (only https:// accepted)")
        void httpPictureUrl_isSetToNull() {
            String httpUrl = "http://example.com/photo.jpg";
            GoogleOAuthService.GoogleUserInfo httpInfo =
                    new GoogleOAuthService.GoogleUserInfo(GOOGLE_ID, EMAIL, NAME, httpUrl, true);
            when(googleOAuthService.verifyToken(RAW_TOKEN)).thenReturn(httpInfo);

            stubNoExistingAccount();
            UserAccount saved = activeAccount(99L);
            when(userAccountRepository.save(any(UserAccount.class))).thenReturn(saved);
            when(clientProfileRepository.findByUserAccount(saved)).thenReturn(Optional.empty());
            when(clientProfileRepository.save(any(ClientProfile.class)))
                    .thenReturn(stubProfile(saved, 200L));

            googleAuthFacade.authenticateOrRegister(RAW_TOKEN);

            ArgumentCaptor<UserAccount> captor = ArgumentCaptor.forClass(UserAccount.class);
            verify(userAccountRepository).save(captor.capture());
            assertNull(captor.getValue().getProfilePictureUrl(),
                    "http:// picture URL must be rejected — only https:// is accepted");
        }

        @Test
        @DisplayName("REVIEW-12: Valid https:// picture URL is stored correctly")
        void httpsUrlPicture_isStoredCorrectly() {
            stubNoExistingAccount();
            UserAccount saved = activeAccount(99L);
            when(userAccountRepository.save(any(UserAccount.class))).thenReturn(saved);
            when(clientProfileRepository.findByUserAccount(saved)).thenReturn(Optional.empty());
            when(clientProfileRepository.save(any(ClientProfile.class)))
                    .thenReturn(stubProfile(saved, 200L));

            googleAuthFacade.authenticateOrRegister(RAW_TOKEN);

            ArgumentCaptor<UserAccount> captor = ArgumentCaptor.forClass(UserAccount.class);
            verify(userAccountRepository).save(captor.capture());
            assertEquals(PICTURE, captor.getValue().getProfilePictureUrl(),
                    "Valid https:// picture URL must be stored as-is");
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // GoogleOAuthService failure propagation
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Token verification failure propagation")
    class TokenVerificationFailure {

        @Test
        @DisplayName("Invalid token from GoogleOAuthService → InvalidEntityException propagates")
        void invalidToken_propagatesException() {
            when(googleOAuthService.verifyToken(RAW_TOKEN))
                    .thenThrow(new InvalidEntityException("Token de Google inválido o expirado."));

            assertThrows(InvalidEntityException.class,
                    () -> googleAuthFacade.authenticateOrRegister(RAW_TOKEN));

            verifyNoInteractions(userAccountRepository);
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Response structure
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("LoginResponseDTO structure")
    class LoginResponseDtoStructure {

        @Test
        @DisplayName("Response contains token, refreshToken, email, role=CLIENT, userId, profileId")
        void response_hasAllRequiredFields() {
            UserAccount existing = activeAccount(10L);
            when(userAccountRepository.findByGoogleId(GOOGLE_ID)).thenReturn(Optional.of(existing));
            when(clientProfileRepository.findByUserAccount(existing))
                    .thenReturn(Optional.of(stubProfile(existing, 100L)));

            LoginResponseDTO response = googleAuthFacade.authenticateOrRegister(RAW_TOKEN);

            assertEquals(JWT, response.getToken());
            assertEquals(REFRESH, response.getRefreshToken());
            assertEquals(EMAIL, response.getEmail());
            // Refactor 2026-04-27: LoginResponseDTO.role → accountRole.
            assertEquals(com.vinda.vinda.model.enums.AccountRole.USER, response.getAccountRole());
            assertEquals(10L, response.getUserId());
            assertEquals(100L, response.getProfileId());
        }
    }
}
