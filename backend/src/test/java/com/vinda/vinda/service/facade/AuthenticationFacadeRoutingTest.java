package com.vinda.vinda.service.facade;

import com.vinda.vinda.model.dto.user.LoginRequestDTO;
import com.vinda.vinda.model.dto.user.LoginResponseDTO;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.RefreshToken;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.ClientProfileRepository;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.service.ClientProfileService;
import com.vinda.vinda.service.JwtService;
import com.vinda.vinda.service.RefreshTokenService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserRoleAssignmentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for first-login routing logic in {@link AuthenticationFacade} (2026-04-25).
 *
 * The redirectAfterLogin field on LoginResponseDTO must be:
 *   - /owner/checkout?plan={PLAN}        when intendedRole=OWNER + intendedPlan != null
 *   - /owner/setup-company?trial=30d     when intendedRole=OWNER + intendedPlan == null
 *   - /consumer/home                     when intendedRole=CLIENT or null (legacy)
 *
 * AND only on first login (lastLoginAt == null at authentication time).
 * On subsequent logins redirectAfterLogin must be null so the user lands wherever
 * they were before (don't ambush returning users).
 *
 * intendedRole must be cleared from the entity post first-login so future
 * sessions don't re-redirect.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AuthenticationFacade — first-login routing")
class AuthenticationFacadeRoutingTest {

    @Mock private UserAccountService userAccountService;
    @Mock private JwtService jwtService;
    @Mock private RefreshTokenService refreshTokenService;
    @Mock private ClientProfileRepository clientProfileRepository;
    @Mock private ClientProfileService clientProfileService;
    @Mock private UserAccountRepository userAccountRepository;
    // C-phase HR-Test (2026-04-27): nueva dependency post-refactor — sin este mock,
    // resolveProfileId NPE en facade.authenticate (AuthenticationFacade.java:255).
    @Mock private UserRoleAssignmentService userRoleAssignmentService;
    @Mock private ApplicationEventPublisher applicationEventPublisher;

    @InjectMocks
    private AuthenticationFacade facade;

    private static final String EMAIL = "juan@example.com";

    @BeforeEach
    void setUp() {
        // Common stubs that apply to all routing tests — override in individual tests when needed
        // Refactor 2026-04-27: nueva firma generateToken(userId, email, AccountRole, companies, profileId).
        lenient().when(jwtService.generateToken(anyLong(), anyString(),
                any(com.vinda.vinda.model.enums.AccountRole.class), anyList(), anyLong()))
                .thenReturn("jwt.fake.token");

        RefreshToken rt = new RefreshToken();
        rt.setToken("refresh.fake");
        lenient().when(refreshTokenService.createRefreshToken(any())).thenReturn(rt);

        // Save returns the same instance — captures the entity for assertion
        lenient().when(userAccountRepository.save(any(UserAccount.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        // C-phase HR-Test (2026-04-27): stub para resolveProfileId path.
        // Lista vacía = no hay assignment OWNER/SUPERVISOR → consumer puro → resolverá
        // ClientProfile (mockClientProfile en cada test). Si algún test futuro necesita
        // simular OWNER/SUPERVISOR debe hacer when(...) explícito sobreescribiendo este stub.
        lenient().when(userRoleAssignmentService.findActiveByUserAccount(any(UserAccount.class)))
                .thenReturn(Collections.emptyList());
    }

    private LoginRequestDTO loginDto() {
        LoginRequestDTO dto = new LoginRequestDTO();
        dto.setEmail(EMAIL);
        dto.setPassword("secret123");
        return dto;
    }

    // Refactor 2026-04-27: arg 1 ahora es AccountRole (UserAccount.role).
    private UserAccount user(com.vinda.vinda.model.enums.AccountRole role, UserRole intendedRole,
                             SubscriptionPlan intendedPlan, LocalDateTime lastLoginAt) {
        return UserAccount.builder()
                .id(42L)
                .email(EMAIL)
                .fullName("Juan Perez")
                .role(role)
                .intendedRole(intendedRole)
                .intendedPlan(intendedPlan)
                .lastLoginAt(lastLoginAt)
                .build();
    }

    private void mockClientProfile(UserAccount user) {
        ClientProfile cp = ClientProfile.builder().id(7L).userAccount(user).build();
        lenient().when(clientProfileRepository.findByUserAccount(user)).thenReturn(Optional.of(cp));
    }

    // ──────────────── First-login OWNER + plan → /owner/checkout ─────────────

    @Test
    @DisplayName("First-login OWNER + plan ASISTENTE → /owner/checkout?plan=ASISTENTE")
    void firstLoginOwnerWithPlan_redirectsToCheckout() {
        UserAccount u = user(com.vinda.vinda.model.enums.AccountRole.USER, UserRole.OWNER, SubscriptionPlan.ASISTENTE, null);
        when(userAccountService.authenticate(EMAIL, "secret123")).thenReturn(u);
        mockClientProfile(u);

        LoginResponseDTO resp = facade.authenticate(loginDto());

        assertThat(resp.getRedirectAfterLogin()).isEqualTo("/owner/checkout?plan=ASISTENTE");

        // Verify intendedRole was cleared but intendedPlan preserved (used by checkout)
        ArgumentCaptor<UserAccount> captor = ArgumentCaptor.forClass(UserAccount.class);
        verify(userAccountRepository).save(captor.capture());
        assertThat(captor.getValue().getIntendedRole()).isNull();
        assertThat(captor.getValue().getIntendedPlan()).isEqualTo(SubscriptionPlan.ASISTENTE);
    }

    // ──────────────── First-login OWNER without plan → /owner/setup-company ──

    @Test
    @DisplayName("First-login OWNER sin plan → /owner/setup-company?trial=30d")
    void firstLoginOwnerWithoutPlan_redirectsToSetup() {
        UserAccount u = user(com.vinda.vinda.model.enums.AccountRole.USER, UserRole.OWNER, null, null);
        when(userAccountService.authenticate(EMAIL, "secret123")).thenReturn(u);
        mockClientProfile(u);

        LoginResponseDTO resp = facade.authenticate(loginDto());

        assertThat(resp.getRedirectAfterLogin()).isEqualTo("/owner/setup-company?trial=30d");
    }

    // ──────────────── First-login CONSUMER → /consumer/home ──────────────────

    @Test
    @DisplayName("First-login CONSUMER → /consumer/home")
    void firstLoginConsumer_redirectsToHome() {
        // Refactor 2026-04-27: intendedRole=null representa consumer puro (CLIENT desapareció).
        UserAccount u = user(com.vinda.vinda.model.enums.AccountRole.USER, null, null, null);
        when(userAccountService.authenticate(EMAIL, "secret123")).thenReturn(u);
        mockClientProfile(u);

        LoginResponseDTO resp = facade.authenticate(loginDto());

        assertThat(resp.getRedirectAfterLogin()).isEqualTo("/consumer/home");
    }

    // ──────────────── Subsequent login → no redirect ─────────────────────────

    @Test
    @DisplayName("Login subsiguiente (lastLoginAt != null) → redirectAfterLogin=null")
    void subsequentLogin_noRedirect() {
        UserAccount u = user(com.vinda.vinda.model.enums.AccountRole.USER, UserRole.OWNER, SubscriptionPlan.ASISTENTE,
                LocalDateTime.now().minusDays(1));
        when(userAccountService.authenticate(EMAIL, "secret123")).thenReturn(u);
        mockClientProfile(u);

        LoginResponseDTO resp = facade.authenticate(loginDto());

        assertThat(resp.getRedirectAfterLogin()).isNull();
    }

    // ──────────────── Legacy user (intendedRole null) → /consumer/home ───────

    @Test
    @DisplayName("Legacy user sin intendedRole → /consumer/home (no crash)")
    void legacyUser_defaultsToConsumerHome() {
        UserAccount u = user(com.vinda.vinda.model.enums.AccountRole.USER, null, null, null);
        when(userAccountService.authenticate(EMAIL, "secret123")).thenReturn(u);
        mockClientProfile(u);

        LoginResponseDTO resp = facade.authenticate(loginDto());

        // Null intent → safe default to consumer home (avoids null pointer in frontend)
        assertThat(resp.getRedirectAfterLogin()).isEqualTo("/consumer/home");
    }
}
