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
 * Additional unit tests for GoogleAuthFacade.
 * Covers gaps NOT present in the primary GoogleAuthFacadeTest:
 *  - splitFullName edge cases (single word, multi-word, null, blank)
 *  - sanitizePictureUrl with oversized URLs (>512 chars)
 *  - Merge preserves authProvider=EMAIL (does NOT overwrite to GOOGLE)
 *  - Merge does NOT overwrite an existing profilePictureUrl
 *  - ClientProfile NOT duplicated on login by googleId when profile already exists
 *  - FamilyMemberService exception is swallowed (silent fail is intentional)
 *  - New user always gets role=CLIENT regardless of info fields
 *  - New user lastLoginAt is set
 *
 * Security review reference: REVIEW-2, REVIEW-3, REVIEW-7, REVIEW-12 in GoogleAuthFacade.java
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("GoogleAuthFacade — additional unit tests")
class GoogleAuthFacadeAdditionalTest {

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
    private static final String TOKEN = "raw.google.id.token";
    private static final String GOOGLE_ID = "sub-99999";
    private static final String EMAIL = "test@example.com";
    private static final String JWT = "jwt.access.token";
    private static final String REFRESH = "refresh.token";
    private static final String PICTURE = "https://lh3.googleusercontent.com/photo.jpg";

    private RefreshToken stubRefreshToken;

    @BeforeEach
    void setUp() {
        stubRefreshToken = RefreshToken.builder()
                .id(1L).token(REFRESH).expiresAt(LocalDateTime.now().plusDays(7)).build();

        // Refactor 2026-04-27: nueva firma generateToken(userId, email, AccountRole, companies, profileId).
        lenient().when(jwtService.generateToken(anyLong(), anyString(),
                any(com.vinda.vinda.model.enums.AccountRole.class), anyList(), anyLong()))
                .thenReturn(JWT);
        lenient().when(refreshTokenService.createRefreshToken(any())).thenReturn(stubRefreshToken);
        lenient().doNothing().when(familyMemberService).checkAndLinkNewAccount(any());
        // Refactor 2026-04-27 fase 4: GoogleAuthFacade.authenticateOrRegister() invoca userRoleAssignmentService.findActiveByUserAccount()
        lenient().when(userRoleAssignmentService.findActiveByUserAccount(any())).thenReturn(java.util.List.of());
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Picture URL — oversized URL sanitization
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("REVIEW-12: Oversized picture URL is discarded")
    class OversizedPictureUrl {

        @Test
        @DisplayName("Picture URL exactly 512 chars → accepted")
        void pictureUrl_exactly512chars_isAccepted() {
            String url512 = "https://" + "a".repeat(504); // 8 + 504 = 512 chars
            GoogleOAuthService.GoogleUserInfo info =
                    new GoogleOAuthService.GoogleUserInfo(GOOGLE_ID, EMAIL, "Name", url512, true);
            when(googleOAuthService.verifyToken(TOKEN)).thenReturn(info);

            stubNoExistingAccount();
            UserAccount saved = activeAccount(1L);
            when(userAccountRepository.save(any())).thenReturn(saved);
            when(clientProfileRepository.findByUserAccount(saved)).thenReturn(Optional.empty());
            when(clientProfileRepository.save(any())).thenReturn(stubProfile(saved, 10L));

            googleAuthFacade.authenticateOrRegister(TOKEN);

            ArgumentCaptor<UserAccount> captor = ArgumentCaptor.forClass(UserAccount.class);
            verify(userAccountRepository).save(captor.capture());
            assertEquals(url512, captor.getValue().getProfilePictureUrl(),
                    "512-char URL should be accepted");
        }

        @Test
        @DisplayName("Picture URL exactly 513 chars → discarded (null stored)")
        void pictureUrl_513chars_isDiscarded() {
            String url513 = "https://" + "a".repeat(505); // 8 + 505 = 513 chars
            GoogleOAuthService.GoogleUserInfo info =
                    new GoogleOAuthService.GoogleUserInfo(GOOGLE_ID, EMAIL, "Name", url513, true);
            when(googleOAuthService.verifyToken(TOKEN)).thenReturn(info);

            stubNoExistingAccount();
            UserAccount saved = activeAccount(1L);
            when(userAccountRepository.save(any())).thenReturn(saved);
            when(clientProfileRepository.findByUserAccount(saved)).thenReturn(Optional.empty());
            when(clientProfileRepository.save(any())).thenReturn(stubProfile(saved, 10L));

            googleAuthFacade.authenticateOrRegister(TOKEN);

            ArgumentCaptor<UserAccount> captor = ArgumentCaptor.forClass(UserAccount.class);
            verify(userAccountRepository).save(captor.capture());
            assertNull(captor.getValue().getProfilePictureUrl(),
                    "513-char URL must be discarded to prevent abnormal DB entries");
        }

        @Test
        @DisplayName("data: scheme picture URL is discarded")
        void dataSchemeUrl_isDiscarded() {
            String dataUrl = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAA";
            GoogleOAuthService.GoogleUserInfo info =
                    new GoogleOAuthService.GoogleUserInfo(GOOGLE_ID, EMAIL, "Name", dataUrl, true);
            when(googleOAuthService.verifyToken(TOKEN)).thenReturn(info);

            stubNoExistingAccount();
            UserAccount saved = activeAccount(1L);
            when(userAccountRepository.save(any())).thenReturn(saved);
            when(clientProfileRepository.findByUserAccount(saved)).thenReturn(Optional.empty());
            when(clientProfileRepository.save(any())).thenReturn(stubProfile(saved, 10L));

            googleAuthFacade.authenticateOrRegister(TOKEN);

            ArgumentCaptor<UserAccount> captor = ArgumentCaptor.forClass(UserAccount.class);
            verify(userAccountRepository).save(captor.capture());
            assertNull(captor.getValue().getProfilePictureUrl(),
                    "data: URL must be discarded (only https:// accepted)");
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Account merge — authProvider preservation
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Merge: authProvider and picture preservation")
    class MergePreservation {

        @Test
        @DisplayName("Merge does NOT overwrite authProvider=EMAIL to GOOGLE")
        void merge_doesNotOverwriteAuthProvider() {
            UserAccount emailAccount = UserAccount.builder()
                    .id(5L).email(EMAIL).fullName("User").role(com.vinda.vinda.model.enums.AccountRole.USER)
                    .isActive(true).emailVerified(true)
                    .authProvider(AuthProvider.EMAIL)
                    .build();

            stubInfoAndMergeSetup(emailAccount);

            googleAuthFacade.authenticateOrRegister(TOKEN);

            // authProvider was EMAIL before merge — it must remain EMAIL
            assertEquals(AuthProvider.EMAIL, emailAccount.getAuthProvider(),
                    "Merge should NOT change authProvider — existing password login must still work");
        }

        @Test
        @DisplayName("Merge does NOT overwrite existing profilePictureUrl")
        void merge_doesNotOverwriteExistingPicture() {
            String existingPic = "https://lh3.googleusercontent.com/existing.jpg";
            UserAccount emailAccount = UserAccount.builder()
                    .id(5L).email(EMAIL).fullName("User").role(com.vinda.vinda.model.enums.AccountRole.USER)
                    .isActive(true).emailVerified(true)
                    .authProvider(AuthProvider.EMAIL)
                    .profilePictureUrl(existingPic)
                    .build();

            stubInfoAndMergeSetup(emailAccount);

            googleAuthFacade.authenticateOrRegister(TOKEN);

            assertEquals(existingPic, emailAccount.getProfilePictureUrl(),
                    "Merge should NOT overwrite an existing profile picture");
        }

        @Test
        @DisplayName("Merge sets profilePictureUrl when account had none")
        void merge_setsPictureWhenAccountHadNone() {
            UserAccount emailAccount = UserAccount.builder()
                    .id(5L).email(EMAIL).fullName("User").role(com.vinda.vinda.model.enums.AccountRole.USER)
                    .isActive(true).emailVerified(true)
                    .authProvider(AuthProvider.EMAIL)
                    .profilePictureUrl(null)  // no picture yet
                    .build();

            stubInfoAndMergeSetup(emailAccount);

            googleAuthFacade.authenticateOrRegister(TOKEN);

            assertEquals(PICTURE, emailAccount.getProfilePictureUrl(),
                    "Merge should set picture when account had none");
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // ClientProfile — no duplicate creation
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("ClientProfile: no duplicate on existing profile")
    class NoClientProfileDuplicate {

        @Test
        @DisplayName("When ClientProfile already exists → no new profile is saved")
        void existingProfile_noSave() {
            UserAccount existing = activeAccount(10L);
            when(googleOAuthService.verifyToken(TOKEN))
                    .thenReturn(new GoogleOAuthService.GoogleUserInfo(GOOGLE_ID, EMAIL, "Name", PICTURE, true));
            when(userAccountRepository.findByGoogleId(GOOGLE_ID)).thenReturn(Optional.of(existing));
            ClientProfile existingProfile = stubProfile(existing, 55L);
            when(clientProfileRepository.findByUserAccount(existing))
                    .thenReturn(Optional.of(existingProfile));

            LoginResponseDTO response = googleAuthFacade.authenticateOrRegister(TOKEN);

            verify(clientProfileRepository, never()).save(any());
            assertEquals(55L, response.getProfileId(),
                    "Should return existing profileId, not a new one");
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // New user — role enforcement and lastLoginAt
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("New user: role enforcement and lastLoginAt")
    class NewUserGuarantees {

        @Test
        @DisplayName("New user always gets com.vinda.vinda.model.enums.AccountRole.USER (cannot specify OWNER via OAuth)")
        void newUser_roleAlwaysClient() {
            when(googleOAuthService.verifyToken(TOKEN))
                    .thenReturn(new GoogleOAuthService.GoogleUserInfo(GOOGLE_ID, EMAIL, "Name", null, true));
            stubNoExistingAccount();

            UserAccount saved = activeAccount(1L);
            when(userAccountRepository.save(any())).thenReturn(saved);
            when(clientProfileRepository.findByUserAccount(saved)).thenReturn(Optional.empty());
            when(clientProfileRepository.save(any())).thenReturn(stubProfile(saved, 10L));

            googleAuthFacade.authenticateOrRegister(TOKEN);

            ArgumentCaptor<UserAccount> captor = ArgumentCaptor.forClass(UserAccount.class);
            verify(userAccountRepository).save(captor.capture());
            assertEquals(com.vinda.vinda.model.enums.AccountRole.USER, captor.getValue().getRole(),
                    "Google OAuth must always create CLIENT — never OWNER/PROFESSIONAL");
        }

        @Test
        @DisplayName("lastLoginAt is updated for existing account login")
        void existingAccount_lastLoginAtUpdated() {
            UserAccount existing = activeAccount(10L);
            LocalDateTime before = LocalDateTime.now().minusSeconds(1);
            when(googleOAuthService.verifyToken(TOKEN))
                    .thenReturn(new GoogleOAuthService.GoogleUserInfo(GOOGLE_ID, EMAIL, "Name", PICTURE, true));
            when(userAccountRepository.findByGoogleId(GOOGLE_ID)).thenReturn(Optional.of(existing));
            when(clientProfileRepository.findByUserAccount(existing))
                    .thenReturn(Optional.of(stubProfile(existing, 100L)));

            googleAuthFacade.authenticateOrRegister(TOKEN);

            assertNotNull(existing.getLastLoginAt(),
                    "lastLoginAt should be set after OAuth login");
            assertTrue(existing.getLastLoginAt().isAfter(before),
                    "lastLoginAt should be a recent timestamp");
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // FamilyMemberService failure is silently swallowed
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("FamilyMemberService exception is silently swallowed")
    class FamilyMemberSilentFail {

        @Test
        @DisplayName("checkAndLinkNewAccount throwing RuntimeException does not abort login")
        void familyMemberThrows_loginStillSucceeds() {
            UserAccount existing = activeAccount(10L);
            when(googleOAuthService.verifyToken(TOKEN))
                    .thenReturn(new GoogleOAuthService.GoogleUserInfo(GOOGLE_ID, EMAIL, "Name", null, true));
            when(userAccountRepository.findByGoogleId(GOOGLE_ID)).thenReturn(Optional.of(existing));
            when(clientProfileRepository.findByUserAccount(existing))
                    .thenReturn(Optional.of(stubProfile(existing, 100L)));
            doThrow(new RuntimeException("family link failed"))
                    .when(familyMemberService).checkAndLinkNewAccount(any());

            // Must NOT throw — family member failure is intentionally silent
            LoginResponseDTO response = assertDoesNotThrow(
                    () -> googleAuthFacade.authenticateOrRegister(TOKEN));

            assertEquals(JWT, response.getToken(),
                    "Login should succeed even when family link fails");
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // splitFullName edge cases (tested indirectly via response firstName/lastName)
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("splitFullName edge cases")
    class SplitFullNameEdgeCases {

        @Test
        @DisplayName("Single-word name → firstName=word, lastName=empty")
        void singleWordName_firstNameIsWordLastNameEmpty() {
            UserAccount existing = UserAccount.builder()
                    .id(10L).email(EMAIL).fullName("Maria")
                    .googleId(GOOGLE_ID).role(com.vinda.vinda.model.enums.AccountRole.USER)
                    .isActive(true).emailVerified(true).build();
            when(googleOAuthService.verifyToken(TOKEN))
                    .thenReturn(new GoogleOAuthService.GoogleUserInfo(GOOGLE_ID, EMAIL, "Name", null, true));
            when(userAccountRepository.findByGoogleId(GOOGLE_ID)).thenReturn(Optional.of(existing));
            when(clientProfileRepository.findByUserAccount(existing))
                    .thenReturn(Optional.of(stubProfile(existing, 1L)));

            LoginResponseDTO response = googleAuthFacade.authenticateOrRegister(TOKEN);

            assertEquals("Maria", response.getFirstName());
            assertEquals("", response.getLastName());
        }

        @Test
        @DisplayName("Multi-word name → firstName=first token, lastName=rest")
        void multiWordName_firstNameAndRemainingLastName() {
            UserAccount existing = UserAccount.builder()
                    .id(10L).email(EMAIL).fullName("Juan Francisco Perez")
                    .googleId(GOOGLE_ID).role(com.vinda.vinda.model.enums.AccountRole.USER)
                    .isActive(true).emailVerified(true).build();
            when(googleOAuthService.verifyToken(TOKEN))
                    .thenReturn(new GoogleOAuthService.GoogleUserInfo(GOOGLE_ID, EMAIL, "Name", null, true));
            when(userAccountRepository.findByGoogleId(GOOGLE_ID)).thenReturn(Optional.of(existing));
            when(clientProfileRepository.findByUserAccount(existing))
                    .thenReturn(Optional.of(stubProfile(existing, 1L)));

            LoginResponseDTO response = googleAuthFacade.authenticateOrRegister(TOKEN);

            assertEquals("Juan", response.getFirstName());
            assertEquals("Francisco Perez", response.getLastName());
        }

        @Test
        @DisplayName("Null fullName → firstName=empty, lastName=empty (no NPE)")
        void nullFullName_noNpe() {
            UserAccount existing = UserAccount.builder()
                    .id(10L).email(EMAIL).fullName(null)
                    .googleId(GOOGLE_ID).role(com.vinda.vinda.model.enums.AccountRole.USER)
                    .isActive(true).emailVerified(true).build();
            when(googleOAuthService.verifyToken(TOKEN))
                    .thenReturn(new GoogleOAuthService.GoogleUserInfo(GOOGLE_ID, EMAIL, "Name", null, true));
            when(userAccountRepository.findByGoogleId(GOOGLE_ID)).thenReturn(Optional.of(existing));
            when(clientProfileRepository.findByUserAccount(existing))
                    .thenReturn(Optional.of(stubProfile(existing, 1L)));

            LoginResponseDTO response = assertDoesNotThrow(
                    () -> googleAuthFacade.authenticateOrRegister(TOKEN));

            assertEquals("", response.getFirstName());
            assertEquals("", response.getLastName());
        }

        @Test
        @DisplayName("Blank fullName (spaces only) → firstName=empty, lastName=empty")
        void blankFullName_noNpe() {
            UserAccount existing = UserAccount.builder()
                    .id(10L).email(EMAIL).fullName("   ")
                    .googleId(GOOGLE_ID).role(com.vinda.vinda.model.enums.AccountRole.USER)
                    .isActive(true).emailVerified(true).build();
            when(googleOAuthService.verifyToken(TOKEN))
                    .thenReturn(new GoogleOAuthService.GoogleUserInfo(GOOGLE_ID, EMAIL, "Name", null, true));
            when(userAccountRepository.findByGoogleId(GOOGLE_ID)).thenReturn(Optional.of(existing));
            when(clientProfileRepository.findByUserAccount(existing))
                    .thenReturn(Optional.of(stubProfile(existing, 1L)));

            LoginResponseDTO response = assertDoesNotThrow(
                    () -> googleAuthFacade.authenticateOrRegister(TOKEN));

            assertEquals("", response.getFirstName());
            assertEquals("", response.getLastName());
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Helpers
    // ──────────────────────────────────────────────────────────────────────────

    private UserAccount activeAccount(Long id) {
        return UserAccount.builder()
                .id(id).email(EMAIL).fullName("Juan Perez")
                .googleId(GOOGLE_ID).role(com.vinda.vinda.model.enums.AccountRole.USER)
                .isActive(true).emailVerified(true)
                .emailVerifiedAt(LocalDateTime.now().minusDays(1))
                .authProvider(AuthProvider.GOOGLE).build();
    }

    private ClientProfile stubProfile(UserAccount account, Long profileId) {
        return ClientProfile.builder().id(profileId).userAccount(account).fullName("Juan Perez").build();
    }

    private void stubNoExistingAccount() {
        lenient().when(userAccountRepository.findByGoogleId(GOOGLE_ID)).thenReturn(Optional.empty());
        lenient().when(userAccountRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());
    }

    /** Sets up mock for email-based merge (no googleId match, email match) */
    private void stubInfoAndMergeSetup(UserAccount emailAccount) {
        when(googleOAuthService.verifyToken(TOKEN))
                .thenReturn(new GoogleOAuthService.GoogleUserInfo(GOOGLE_ID, EMAIL, "Name", PICTURE, true));
        when(userAccountRepository.findByGoogleId(GOOGLE_ID)).thenReturn(Optional.empty());
        when(userAccountRepository.findByEmail(EMAIL)).thenReturn(Optional.of(emailAccount));
        when(clientProfileRepository.findByUserAccount(emailAccount))
                .thenReturn(Optional.of(stubProfile(emailAccount, 50L)));
    }
}
