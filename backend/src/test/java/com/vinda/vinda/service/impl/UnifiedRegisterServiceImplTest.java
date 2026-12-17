package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.EmailDeliveryException;
import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.filter.TosAcceptanceFilter;
import com.vinda.vinda.model.dto.auth.UnifiedRegisterRequestDTO;
import com.vinda.vinda.model.dto.auth.UnifiedRegisterResponseDTO;
import com.vinda.vinda.model.dto.consumer.ConsumerRegisterStartDTO;
import com.vinda.vinda.model.dto.user.UserAccountResponseDTO;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.ProfessionalInvitationRepository;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.service.ClientProfileService;
import com.vinda.vinda.service.ConsumerAuthService;
import com.vinda.vinda.service.EmailVerificationService;
import com.vinda.vinda.service.UserAccountService;
import org.springframework.context.ApplicationEventPublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link UnifiedRegisterServiceImpl}.
 *
 * Coverage matrix (per task brief 2026-04-25):
 *  - Owner WITHOUT plan          → trial flag (intendedPlan null persisted)
 *  - Owner WITH plan             → plan persisted on entity
 *  - Consumer WITHOUT plan       → success (CLIENT, plan stays null)
 *  - Consumer WITH plan          → 400 validation error (cross-field rule)
 *  - Email duplicate (owner)     → InvalidEntityException bubbles from delegate
 *  - Versions pinned server-side → client value 999 ignored, CURRENT stored
 *  - intendedRole=PROFESSIONAL   → 400 (only OWNER/CLIENT valid)
 */
@ExtendWith(MockitoExtension.class)
class UnifiedRegisterServiceImplTest {

    @Mock private UserAccountService userAccountService;
    @Mock private UserAccountRepository userAccountRepository;
    @Mock private ConsumerAuthService consumerAuthService;
    @Mock private ClientProfileService clientProfileService;
    @Mock private EmailVerificationService emailVerificationService;
    // 2026-05-16 (fix Caso B deadlock): la detección de invitaciones PENDING se movió a
    // UserRegisteredEventListener via ApplicationEventPublisher (AFTER_COMMIT). Antes era
    // llamada directa con ProfessionalInvitationRepository + RealTimeNotificationService.
    @Mock private ApplicationEventPublisher eventPublisher;
    // 2026-05-16 (register-with-invitation token flow): repo se usa solo cuando viene
    // dto.invitationToken — para todos los tests existentes (flow normal sin token) queda
    // inactivo. Los tests específicos del flow nuevo lo configuran con when().
    @Mock private ProfessionalInvitationRepository professionalInvitationRepository;

    private UnifiedRegisterServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new UnifiedRegisterServiceImpl(
                userAccountService,
                userAccountRepository,
                consumerAuthService,
                clientProfileService,
                emailVerificationService,
                eventPublisher,
                professionalInvitationRepository);
    }

    private UnifiedRegisterRequestDTO baseDto() {
        return UnifiedRegisterRequestDTO.builder()
                .name("Juan Perez")
                .email("juan@example.com")
                .password("secret123")
                .acceptedTosVersion(1)
                .acceptedPrivacyVersion(1)
                .marketingConsent(false)
                .build();
    }

    private UserAccount baseUser() {
        return UserAccount.builder()
                .id(42L)
                .email("juan@example.com")
                .role(com.vinda.vinda.model.enums.AccountRole.USER)
                .build();
    }

    private void mockOwnerLikeFlow(UserAccount returned) {
        when(userAccountService.registerOwner(anyString(), anyString(), anyString(), any()))
                .thenReturn(UserAccountResponseDTO.builder().id(returned.getId()).email(returned.getEmail()).role(com.vinda.vinda.model.enums.AccountRole.USER).build());
        when(userAccountService.findById(returned.getId())).thenReturn(returned);
        when(userAccountRepository.save(any(UserAccount.class))).thenAnswer(inv -> inv.getArgument(0));
        // ClientProfile may or may not be present — default empty so create() is invoked
        lenient().when(clientProfileService.findByUserAccountOptional(any())).thenReturn(Optional.empty());
        lenient().when(clientProfileService.create(any(), anyString(), any(), any())).thenReturn(null);
    }

    // ──────────────── Owner WITHOUT plan → trial flag ─────────────────────────

    @Test
    @DisplayName("Owner sin plan → intendedPlan stays null, intendedRole=OWNER, nextStep=VERIFY_EMAIL")
    void ownerWithoutPlan_persistsIntentAndDispatchesEmail() {
        UnifiedRegisterRequestDTO dto = baseDto();
        dto.setIntendedRole("OWNER") /* refactor 2026-04-27: String */;
        dto.setIntendedPlan(null);

        UserAccount user = baseUser();
        mockOwnerLikeFlow(user);

        UnifiedRegisterResponseDTO resp = service.register(dto);

        // Refactor 2026-04-27: UnifiedRegisterResponseDTO.intendedRole ahora es String
        assertThat(resp.getIntendedRole()).isEqualTo("OWNER");
        assertThat(resp.getIntendedPlan()).isNull();
        assertThat(resp.getNextStep()).isEqualTo("VERIFY_EMAIL");
        assertThat(resp.getUserId()).isEqualTo(42L);

        // Verify intent was applied on the saved user
        ArgumentCaptor<UserAccount> captor = ArgumentCaptor.forClass(UserAccount.class);
        verify(userAccountRepository, times(1)).save(captor.capture());
        UserAccount saved = captor.getValue();
        assertThat(saved.getIntendedRole()).isEqualTo(UserRole.OWNER);
        assertThat(saved.getIntendedPlan()).isNull();
        // Without plan → no chosen-at timestamp
        assertThat(saved.getIntendedPlanChosenAt()).isNull();

        verify(emailVerificationService).sendVerificationEmail(user);
    }

    // ──────────────── Owner WITH plan → plan persisted ────────────────────────

    @Test
    @DisplayName("Owner con plan ASISTENTE → intendedPlan persisted + chosen-at stamped")
    void ownerWithPlan_persistsPlanAndChosenAt() {
        UnifiedRegisterRequestDTO dto = baseDto();
        dto.setIntendedRole("OWNER") /* refactor 2026-04-27: String */;
        dto.setIntendedPlan(SubscriptionPlan.ASISTENTE);

        UserAccount user = baseUser();
        mockOwnerLikeFlow(user);

        UnifiedRegisterResponseDTO resp = service.register(dto);

        assertThat(resp.getIntendedPlan()).isEqualTo(SubscriptionPlan.ASISTENTE);
        ArgumentCaptor<UserAccount> captor = ArgumentCaptor.forClass(UserAccount.class);
        verify(userAccountRepository).save(captor.capture());
        assertThat(captor.getValue().getIntendedPlan()).isEqualTo(SubscriptionPlan.ASISTENTE);
        assertThat(captor.getValue().getIntendedPlanChosenAt()).isNotNull();
    }

    // ──────────────── Consumer WITHOUT plan → email-only path ─────────────────

    @Test
    @DisplayName("Consumer sin phone, sin plan → email-only flow, nextStep=VERIFY_EMAIL")
    void consumerEmailOnly_succeeds() {
        UnifiedRegisterRequestDTO dto = baseDto();
        dto.setIntendedRole("CLIENT") /* refactor 2026-04-27: dto.intendedRole es String */;
        dto.setIntendedPlan(null);
        dto.setPhone(null);

        UserAccount user = baseUser();
        mockOwnerLikeFlow(user);

        UnifiedRegisterResponseDTO resp = service.register(dto);

        assertThat(resp.getIntendedRole()).isNull() /* refactor 2026-04-27: consumer puro = intendedRole=null */;
        assertThat(resp.getNextStep()).isEqualTo("VERIFY_EMAIL");
        // Consumer path → never delegates to consumerAuthService
        verify(consumerAuthService, never()).registerConsumer(any());
    }

    // ──────────────── Consumer WITH plan → 400 validation error ───────────────

    @Test
    @DisplayName("Consumer + plan → InvalidEntityException (cross-field rule)")
    void consumerWithPlan_throwsValidation() {
        UnifiedRegisterRequestDTO dto = baseDto();
        dto.setIntendedRole("CLIENT") /* refactor 2026-04-27: dto.intendedRole es String */;
        dto.setIntendedPlan(SubscriptionPlan.ESENCIAL); // INVALID combo

        assertThatThrownBy(() -> service.register(dto))
                .isInstanceOf(InvalidEntityException.class)
                .hasMessageContaining("intendedPlan debe ser null");

        // No side effects when validation fails before delegation
        verify(userAccountService, never()).registerOwner(anyString(), anyString(), anyString(), any());
        verify(consumerAuthService, never()).registerConsumer(any());
    }

    // ──────────────── intendedRole invalid (e.g. PROFESSIONAL) → 400 ──────────

    @Test
    @DisplayName("intendedRole=PROFESSIONAL → InvalidEntityException (only OWNER/CLIENT valid)")
    void invalidIntendedRole_throws() {
        UnifiedRegisterRequestDTO dto = baseDto();
        dto.setIntendedRole("PROFESSIONAL") /* refactor 2026-04-27: String */;

        assertThatThrownBy(() -> service.register(dto))
                .isInstanceOf(InvalidEntityException.class)
                // Refactor 2026-04-27: ajuste al mensaje real del production code
                .hasMessageContaining("OWNER")
                .hasMessageContaining("CLIENT");
    }

    // ──────────────── Versions pinned server-side ─────────────────────────────

    @Test
    @DisplayName("Versiones legales pinned server-side: client envía 999 → CURRENT stored")
    void versionsArePinnedServerSide() {
        UnifiedRegisterRequestDTO dto = baseDto();
        dto.setIntendedRole("OWNER") /* refactor 2026-04-27: String */;
        dto.setAcceptedTosVersion(999);       // Attacker pre-accepting future version
        dto.setAcceptedPrivacyVersion(999);

        UserAccount user = baseUser();
        mockOwnerLikeFlow(user);

        service.register(dto);

        ArgumentCaptor<UserAccount> captor = ArgumentCaptor.forClass(UserAccount.class);
        verify(userAccountRepository).save(captor.capture());
        UserAccount saved = captor.getValue();
        // Constants from TosAcceptanceFilter — never the client's 999
        assertThat(saved.getAcceptedTosVersion()).isEqualTo(TosAcceptanceFilter.CURRENT_TOS_VERSION);
        assertThat(saved.getAcceptedPrivacyVersion()).isEqualTo(TosAcceptanceFilter.CURRENT_PRIVACY_VERSION);
    }

    // ──────────────── Email duplicate bubbles up ──────────────────────────────

    @Test
    @DisplayName("Email duplicado → InvalidEntityException bubbles desde registerOwner")
    void duplicateEmail_bubblesUp() {
        UnifiedRegisterRequestDTO dto = baseDto();
        dto.setIntendedRole("OWNER") /* refactor 2026-04-27: String */;

        when(userAccountService.registerOwner(anyString(), anyString(), anyString(), any()))
                .thenThrow(new InvalidEntityException("UserAccount", "User already exists"));

        assertThatThrownBy(() -> service.register(dto))
                .isInstanceOf(InvalidEntityException.class)
                .hasMessageContaining("User already exists");
    }

    // ──────────────── Consumer with phone → OTP path ──────────────────────────

    @Test
    @DisplayName("Consumer + phone → delegates a ConsumerAuthService, nextStep=VERIFY_OTP")
    void consumerWithPhone_delegatesToConsumerAuth() {
        UnifiedRegisterRequestDTO dto = baseDto();
        dto.setIntendedRole("CLIENT") /* refactor 2026-04-27: dto.intendedRole es String */;
        dto.setPhone("+5491112345678");

        when(consumerAuthService.registerConsumer(any())).thenReturn(
                ConsumerRegisterStartDTO.builder()
                        .otpSentChannel("WHATSAPP")
                        .expiresInSeconds(600)
                        .build());
        // After consumerAuthService creates the user, our code looks it up by email
        when(userAccountRepository.findByEmail(eq(dto.getEmail()))).thenReturn(Optional.of(baseUser()));
        when(userAccountRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        UnifiedRegisterResponseDTO resp = service.register(dto);

        assertThat(resp.getNextStep()).isEqualTo("VERIFY_OTP");
        assertThat(resp.getOtpChannel()).isEqualTo("WHATSAPP");
        assertThat(resp.getIntendedRole()).isNull() /* refactor 2026-04-27: consumer puro = intendedRole=null */;
        verify(consumerAuthService).registerConsumer(any());
        verify(emailVerificationService, never()).sendVerificationEmail(any());
    }

    // ──────────────── BUG-3 fix: SMTP failure → EmailDeliveryException (2026-05-17) ──

    /**
     * BUG-3 (2026-05-17): when EmailVerificationService throws (SMTP / Resend down),
     * UnifiedRegisterServiceImpl must propagate EmailDeliveryException so that
     * GlobalExceptionHandler can map it to HTTP 503.
     *
     * Covers both OWNER path and CONSUMER email-only path (same helper method, tested once
     * via OWNER path which is the most common entry point for verification emails).
     *
     * Previously: the catch block swallowed the exception and returned false — the user
     * registered successfully but never received the verification code.
     */
    @Test
    @DisplayName("BUG-3: SMTP failure durante registro OWNER → EmailDeliveryException propagada (no silenciada)")
    void ownerPath_smtpFailure_propagatesEmailDeliveryException() {
        UnifiedRegisterRequestDTO dto = baseDto();
        dto.setIntendedRole("OWNER");
        dto.setIntendedPlan(null);

        UserAccount user = baseUser();
        mockOwnerLikeFlow(user);

        // Simulate SMTP / Resend failure — EmailVerificationServiceImpl throws RuntimeException
        // (see sendEmailNow() javadoc: it wraps MailException + MessagingException).
        org.mockito.Mockito.doThrow(new RuntimeException("SMTP connection refused"))
                .when(emailVerificationService).sendVerificationEmail(any(UserAccount.class));

        assertThatThrownBy(() -> service.register(dto))
                .isInstanceOf(EmailDeliveryException.class)
                .hasMessageContaining("No pudimos enviarte el código de verificación");
    }

    @Test
    @DisplayName("BUG-3: SMTP failure durante registro CONSUMER email-only → EmailDeliveryException propagada")
    void consumerEmailOnly_smtpFailure_propagatesEmailDeliveryException() {
        UnifiedRegisterRequestDTO dto = baseDto();
        dto.setIntendedRole("CLIENT");
        dto.setIntendedPlan(null);
        dto.setPhone(null);

        UserAccount user = baseUser();
        mockOwnerLikeFlow(user);

        org.mockito.Mockito.doThrow(new RuntimeException("Resend API key rejected"))
                .when(emailVerificationService).sendVerificationEmail(any(UserAccount.class));

        assertThatThrownBy(() -> service.register(dto))
                .isInstanceOf(EmailDeliveryException.class)
                .hasMessageContaining("No pudimos enviarte el código de verificación");
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Register-with-invitation token flow (Caso B link directo, 2026-05-16)
    // ══════════════════════════════════════════════════════════════════════════
    //
    // Tests específicos del flow nuevo. Cubren:
    //  1. Token válido + email match → emailVerified=true + nextStep=LOGIN + token consumed
    //  2. Token inválido (not found) → nextStep=INVITATION_TOKEN_INVALID, no user creado
    //  3. Token usado (tokenUsedAt != null) → nextStep=INVITATION_TOKEN_INVALID
    //  4. Token expirado → nextStep=INVITATION_TOKEN_INVALID
    //  5. Email mismatch (frente 4) → nextStep=INVITATION_EMAIL_MISMATCH
    //  6. verifyInvitationToken: token válido → DTO con email + companyName + role
    //  7. verifyInvitationToken: token bogus → Optional.empty (no leak de motivo)
    //  8. verifyInvitationToken: token de invitación no-PENDING → Optional.empty

    private com.vinda.vinda.model.entity.ProfessionalInvitation invitationFixture(
            String token, com.vinda.vinda.model.enums.InvitationStatus status,
            java.time.LocalDateTime expiresAt, java.time.LocalDateTime tokenUsedAt) {
        com.vinda.vinda.model.entity.Company company = com.vinda.vinda.model.entity.Company.builder()
                .id(99L)
                .name("Salón Laura")
                .isActive(true)
                .build();
        com.vinda.vinda.model.entity.ProfessionalInvitation inv =
                com.vinda.vinda.model.entity.ProfessionalInvitation.builder()
                        .id(7L)
                        .uniqueToken(token)
                        .inviteeEmail("invitee@example.com")
                        .company(company)
                        .status(status)
                        .expiresAt(expiresAt)
                        .tokenUsedAt(tokenUsedAt)
                        .targetRole(UserRole.PROFESSIONAL)
                        .build();
        return inv;
    }

    @Test
    @DisplayName("Token válido + email match → user creado emailVerified=true, nextStep=LOGIN, token consumed")
    void registerWithInvitation_validToken_succeeds() {
        String token = "12345678-1234-4567-8901-123456789012";
        UnifiedRegisterRequestDTO dto = baseDto();
        dto.setEmail("invitee@example.com");
        dto.setIntendedRole("CLIENT");
        dto.setInvitationToken(token);

        com.vinda.vinda.model.entity.ProfessionalInvitation inv = invitationFixture(token,
                com.vinda.vinda.model.enums.InvitationStatus.PENDING,
                java.time.LocalDateTime.now().plusDays(5), null);
        when(professionalInvitationRepository.findByUniqueToken(token)).thenReturn(Optional.of(inv));
        when(professionalInvitationRepository.save(any(com.vinda.vinda.model.entity.ProfessionalInvitation.class)))
                .thenAnswer(invc -> invc.getArgument(0));

        UserAccount user = UserAccount.builder()
                .id(42L)
                .email("invitee@example.com")
                .role(com.vinda.vinda.model.enums.AccountRole.USER)
                .build();
        mockOwnerLikeFlow(user);

        UnifiedRegisterResponseDTO resp = service.register(dto);

        assertThat(resp.getNextStep()).isEqualTo("LOGIN");
        assertThat(resp.getUserId()).isEqualTo(42L);
        assertThat(resp.getVerificationEmailSent()).isFalse();

        // Verify user got emailVerified=true (skip verify-email step)
        ArgumentCaptor<UserAccount> userCaptor = ArgumentCaptor.forClass(UserAccount.class);
        verify(userAccountRepository, org.mockito.Mockito.atLeast(1)).save(userCaptor.capture());
        boolean atLeastOneEmailVerified = userCaptor.getAllValues().stream()
                .anyMatch(u -> Boolean.TRUE.equals(u.getEmailVerified()));
        assertThat(atLeastOneEmailVerified).isTrue();

        // Token marked as consumed
        ArgumentCaptor<com.vinda.vinda.model.entity.ProfessionalInvitation> invCaptor =
                ArgumentCaptor.forClass(com.vinda.vinda.model.entity.ProfessionalInvitation.class);
        verify(professionalInvitationRepository).save(invCaptor.capture());
        assertThat(invCaptor.getValue().getTokenUsedAt()).isNotNull();

        // No verification email sent (skip verify-email)
        verify(emailVerificationService, never()).sendVerificationEmail(any());
    }

    @Test
    @DisplayName("Token no encontrado → INVITATION_TOKEN_INVALID, sin user creado")
    void registerWithInvitation_tokenNotFound_returnsInvalid() {
        String token = "00000000-0000-4000-8000-000000000000";
        UnifiedRegisterRequestDTO dto = baseDto();
        dto.setEmail("invitee@example.com");
        dto.setIntendedRole("CLIENT");
        dto.setInvitationToken(token);

        when(professionalInvitationRepository.findByUniqueToken(token)).thenReturn(Optional.empty());

        UnifiedRegisterResponseDTO resp = service.register(dto);

        assertThat(resp.getNextStep()).isEqualTo("INVITATION_TOKEN_INVALID");
        assertThat(resp.getUserId()).isNull();
        verify(userAccountService, never()).registerOwner(anyString(), anyString(), anyString(), any());
    }

    @Test
    @DisplayName("Token usado (tokenUsedAt != null) → INVITATION_TOKEN_INVALID, frente 2 single-use")
    void registerWithInvitation_tokenAlreadyUsed_returnsInvalid() {
        String token = "12345678-1234-4567-8901-aaaaaaaaaaaa";
        UnifiedRegisterRequestDTO dto = baseDto();
        dto.setEmail("invitee@example.com");
        dto.setIntendedRole("CLIENT");
        dto.setInvitationToken(token);

        com.vinda.vinda.model.entity.ProfessionalInvitation inv = invitationFixture(token,
                com.vinda.vinda.model.enums.InvitationStatus.PENDING,
                java.time.LocalDateTime.now().plusDays(5),
                java.time.LocalDateTime.now().minusMinutes(10)); // used 10 min ago
        when(professionalInvitationRepository.findByUniqueToken(token)).thenReturn(Optional.of(inv));

        UnifiedRegisterResponseDTO resp = service.register(dto);

        assertThat(resp.getNextStep()).isEqualTo("INVITATION_TOKEN_INVALID");
        verify(userAccountService, never()).registerOwner(anyString(), anyString(), anyString(), any());
    }

    @Test
    @DisplayName("Token expirado → INVITATION_TOKEN_INVALID, frente 3 time-bound")
    void registerWithInvitation_tokenExpired_returnsInvalid() {
        String token = "12345678-1234-4567-8901-bbbbbbbbbbbb";
        UnifiedRegisterRequestDTO dto = baseDto();
        dto.setEmail("invitee@example.com");
        dto.setIntendedRole("CLIENT");
        dto.setInvitationToken(token);

        com.vinda.vinda.model.entity.ProfessionalInvitation inv = invitationFixture(token,
                com.vinda.vinda.model.enums.InvitationStatus.PENDING,
                java.time.LocalDateTime.now().minusDays(1), // expired yesterday
                null);
        when(professionalInvitationRepository.findByUniqueToken(token)).thenReturn(Optional.of(inv));

        UnifiedRegisterResponseDTO resp = service.register(dto);

        assertThat(resp.getNextStep()).isEqualTo("INVITATION_TOKEN_INVALID");
    }

    @Test
    @DisplayName("Email del request NO coincide con inviteeEmail del token → INVITATION_EMAIL_MISMATCH (frente 4)")
    void registerWithInvitation_emailMismatch_returnsMismatch() {
        String token = "12345678-1234-4567-8901-cccccccccccc";
        UnifiedRegisterRequestDTO dto = baseDto();
        dto.setEmail("ATTACKER@example.com"); // diferente al inviteeEmail
        dto.setIntendedRole("CLIENT");
        dto.setInvitationToken(token);

        com.vinda.vinda.model.entity.ProfessionalInvitation inv = invitationFixture(token,
                com.vinda.vinda.model.enums.InvitationStatus.PENDING,
                java.time.LocalDateTime.now().plusDays(5), null);
        when(professionalInvitationRepository.findByUniqueToken(token)).thenReturn(Optional.of(inv));

        UnifiedRegisterResponseDTO resp = service.register(dto);

        assertThat(resp.getNextStep()).isEqualTo("INVITATION_EMAIL_MISMATCH");
        verify(userAccountService, never()).registerOwner(anyString(), anyString(), anyString(), any());
    }

    @Test
    @DisplayName("verifyInvitationToken: válido → Optional con email+companyName+role")
    void verifyInvitationToken_valid_returnsDTO() {
        String token = "12345678-1234-4567-8901-dddddddddddd";
        com.vinda.vinda.model.entity.ProfessionalInvitation inv = invitationFixture(token,
                com.vinda.vinda.model.enums.InvitationStatus.PENDING,
                java.time.LocalDateTime.now().plusDays(5), null);
        when(professionalInvitationRepository.findByUniqueToken(token)).thenReturn(Optional.of(inv));

        Optional<com.vinda.vinda.model.dto.auth.InvitationVerifyResponseDTO> result =
                service.verifyInvitationToken(token);

        assertThat(result).isPresent();
        assertThat(result.get().getInviteeEmail()).isEqualTo("invitee@example.com");
        assertThat(result.get().getCompanyName()).isEqualTo("Salón Laura");
        assertThat(result.get().getRole()).isEqualTo("profesional");
    }

    @Test
    @DisplayName("verifyInvitationToken: token no existe → Optional.empty (frente 5 enumeration)")
    void verifyInvitationToken_notFound_returnsEmpty() {
        String token = "00000000-0000-4000-8000-000000000001";
        when(professionalInvitationRepository.findByUniqueToken(token)).thenReturn(Optional.empty());

        Optional<com.vinda.vinda.model.dto.auth.InvitationVerifyResponseDTO> result =
                service.verifyInvitationToken(token);

        assertThat(result).isEmpty();
    }

    @Test
    @DisplayName("verifyInvitationToken: status != PENDING → Optional.empty (frente 5 enumeration)")
    void verifyInvitationToken_nonPendingStatus_returnsEmpty() {
        String token = "12345678-1234-4567-8901-eeeeeeeeeeee";
        com.vinda.vinda.model.entity.ProfessionalInvitation inv = invitationFixture(token,
                com.vinda.vinda.model.enums.InvitationStatus.ACCEPTED,
                java.time.LocalDateTime.now().plusDays(5), null);
        when(professionalInvitationRepository.findByUniqueToken(token)).thenReturn(Optional.of(inv));

        Optional<com.vinda.vinda.model.dto.auth.InvitationVerifyResponseDTO> result =
                service.verifyInvitationToken(token);

        assertThat(result).isEmpty();
    }

    @Test
    @DisplayName("verifyInvitationToken: input shape inválido (no UUID) → Optional.empty (frente 11 economía DB)")
    void verifyInvitationToken_invalidShape_returnsEmpty() {
        // Sin tocar DB por validación de length — economía bajo brute force
        Optional<com.vinda.vinda.model.dto.auth.InvitationVerifyResponseDTO> result =
                service.verifyInvitationToken("not-a-uuid");

        assertThat(result).isEmpty();
        verify(professionalInvitationRepository, never()).findByUniqueToken(anyString());
    }
}
