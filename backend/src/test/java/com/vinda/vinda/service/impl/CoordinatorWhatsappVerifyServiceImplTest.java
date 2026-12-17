package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.dto.company.settings.CoordinatorSendCodeResponse;
import com.vinda.vinda.model.dto.company.settings.CoordinatorVerifyCodeResponse;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.CoordinatorWhatsappVerificationToken;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.entity.UserRoleAssignment;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.CoordinatorWhatsappVerificationTokenRepository;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.repository.UserRoleAssignmentRepository;
import com.vinda.vinda.service.WhatsAppMessageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests para CoordinatorWhatsappVerifyServiceImpl.
 *
 * Cubre paths críticos:
 *   - Happy path send: candidato válido OWNER → manda WA + persiste token.
 *   - IDOR: userId que NO es OWNER/SUPERVISOR de la empresa → IllegalArgumentException.
 *   - Override válido vs invalid: phoneOverride vs User.phone.
 *   - Cooldown: pedir resend dentro de 60s → status COOLDOWN.
 *   - Happy verify: código correcto → persiste verified=true + datos en Company.
 *   - Wrong code: incrementa attempts + mensaje "te quedan N intentos".
 *   - Expired: token vencido → IllegalStateException.
 *   - Burned: max attempts → mensaje "demasiados intentos".
 *
 * Pattern: Mockito puro, sin @SpringBootTest (rápido).
 */
class CoordinatorWhatsappVerifyServiceImplTest {

    private CoordinatorWhatsappVerificationTokenRepository tokenRepo;
    private UserRoleAssignmentRepository roleAssignmentRepo;
    private UserAccountRepository userRepo;
    private CompanyRepository companyRepo;
    private WhatsAppMessageService whatsAppMessageService;
    private CoordinatorWhatsappVerifyServiceImpl service;

    private Company company;
    private UserAccount ownerUser;
    private UserAccount supervisorUser;
    private UserAccount otherCompanyUser;

    @BeforeEach
    void setUp() {
        tokenRepo = mock(CoordinatorWhatsappVerificationTokenRepository.class);
        roleAssignmentRepo = mock(UserRoleAssignmentRepository.class);
        userRepo = mock(UserAccountRepository.class);
        companyRepo = mock(CompanyRepository.class);
        whatsAppMessageService = mock(WhatsAppMessageService.class);

        service = new CoordinatorWhatsappVerifyServiceImpl(
                tokenRepo, roleAssignmentRepo, userRepo, companyRepo, whatsAppMessageService);
        // Default dev-auto false (modo prod).
        ReflectionTestUtils.setField(service, "devAutoVerify", false);

        company = Company.builder().id(1L).name("Laura Psicología").build();

        ownerUser = UserAccount.builder()
                .id(10L)
                .fullName("Laura García")
                .email("laura@example.com")
                .phone("+5491111111111")
                .build();

        supervisorUser = UserAccount.builder()
                .id(20L)
                .fullName("Andy Supervisor")
                .email("andy@example.com")
                .phone("+5491122222222")
                .build();

        otherCompanyUser = UserAccount.builder()
                .id(99L)
                .fullName("User Empresa B")
                .email("ext@example.com")
                .phone("+5491133333333")
                .build();

        // Por default, los candidatos válidos de la empresa son owner + supervisor.
        UserRoleAssignment ownerAssign = UserRoleAssignment.builder()
                .userAccount(ownerUser).company(company).role(UserRole.OWNER).isActive(true).build();
        UserRoleAssignment supAssign = UserRoleAssignment.builder()
                .userAccount(supervisorUser).company(company).role(UserRole.SUPERVISOR).isActive(true).build();
        when(roleAssignmentRepo.findCoordinatorCandidatesByCompany(company))
                .thenReturn(List.of(ownerAssign, supAssign));

        when(tokenRepo.findActiveByCompany(company)).thenReturn(Optional.empty());
        when(tokenRepo.save(any(CoordinatorWhatsappVerificationToken.class)))
                .thenAnswer(inv -> {
                    CoordinatorWhatsappVerificationToken t = inv.getArgument(0);
                    if (t.getId() == null) t.setId(100L);
                    return t;
                });
    }

    @Test
    @DisplayName("send: happy path con OWNER → manda WA y persiste token con hash")
    void sendCode_happy_owner() {
        CoordinatorSendCodeResponse resp = service.sendCode(company, 10L, null);

        assertThat(resp.status()).isEqualTo("SENT");
        assertThat(resp.maskedPhone()).contains("*");
        assertThat(resp.cooldownSeconds()).isEqualTo(60);

        // Verifica que se mandó WA al phone del User (stripped + sin '+').
        ArgumentCaptor<String> phoneCap = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> msgCap = ArgumentCaptor.forClass(String.class);
        verify(whatsAppMessageService).sendTextMessage(phoneCap.capture(), msgCap.capture());
        assertThat(phoneCap.getValue()).isEqualTo("5491111111111"); // sin '+'
        assertThat(msgCap.getValue()).contains("código de verificación VINDA");

        // Verifica que el token persistido NO tiene el código en plain (es hash 64-char hex).
        ArgumentCaptor<CoordinatorWhatsappVerificationToken> tokenCap =
                ArgumentCaptor.forClass(CoordinatorWhatsappVerificationToken.class);
        verify(tokenRepo).save(tokenCap.capture());
        CoordinatorWhatsappVerificationToken persisted = tokenCap.getValue();
        assertThat(persisted.getTokenHash()).hasSize(64);
        assertThat(persisted.getTokenHash()).matches("[0-9a-f]+");
        assertThat(persisted.getPhoneE164()).isEqualTo("+5491111111111");
        assertThat(persisted.getUserId()).isEqualTo(10L);
    }

    @Test
    @DisplayName("send: IDOR — userId que NO pertenece a la empresa → IllegalArgumentException")
    void sendCode_idor_user_no_pertenece() {
        // userId 99 (otherCompanyUser) NO está en la lista de candidatos de la empresa.
        assertThatThrownBy(() -> service.sendCode(company, 99L, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("no es OWNER ni SUPERVISOR");

        // Y NO se mandó WA ni persistió token.
        verify(whatsAppMessageService, never()).sendTextMessage(any(), any());
        verify(tokenRepo, never()).save(any());
    }

    @Test
    @DisplayName("send: phoneOverride E.164 válido se usa en lugar de User.phone")
    void sendCode_override_valido() {
        service.sendCode(company, 10L, "+5491199999999");

        ArgumentCaptor<String> phoneCap = ArgumentCaptor.forClass(String.class);
        verify(whatsAppMessageService).sendTextMessage(phoneCap.capture(), any());
        // El backend strippea '+' antes de mandar a Meta API.
        assertThat(phoneCap.getValue()).isEqualTo("5491199999999");
    }

    @Test
    @DisplayName("send: phoneOverride invalid format → IllegalArgumentException sin mandar WA")
    void sendCode_override_invalido() {
        assertThatThrownBy(() -> service.sendCode(company, 10L, "no-es-e164"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("+5491112345678");

        verify(whatsAppMessageService, never()).sendTextMessage(any(), any());
    }

    @Test
    @DisplayName("send: cooldown — token reciente bloquea resend con status COOLDOWN")
    void sendCode_cooldown() {
        CoordinatorWhatsappVerificationToken recent = CoordinatorWhatsappVerificationToken.builder()
                .id(50L)
                .company(company)
                .tokenHash("dummy")
                .phoneE164("+5491111111111")
                .userId(10L)
                .expiresAt(LocalDateTime.now().plusMinutes(8))
                .attempts(0)
                .build();
        // createdAt: hace 5s — dentro del cooldown de 60s.
        ReflectionTestUtils.setField(recent, "createdAt", LocalDateTime.now().minusSeconds(5));
        when(tokenRepo.findActiveByCompany(company)).thenReturn(Optional.of(recent));

        CoordinatorSendCodeResponse resp = service.sendCode(company, 10L, null);

        assertThat(resp.status()).isEqualTo("COOLDOWN");
        assertThat(resp.cooldownSeconds()).isLessThanOrEqualTo(60);
        // No se manda nuevo WA durante cooldown.
        verify(whatsAppMessageService, never()).sendTextMessage(any(), any());
    }

    @Test
    @DisplayName("verify: código correcto → persiste verified=true + datos en Company")
    void verifyCode_happy() {
        String rawCode = "123456";
        String hashed = sha256Hex(rawCode);
        CoordinatorWhatsappVerificationToken token = CoordinatorWhatsappVerificationToken.builder()
                .id(50L).company(company)
                .tokenHash(hashed).phoneE164("+5491111111111").userId(10L)
                .expiresAt(LocalDateTime.now().plusMinutes(5)).attempts(0).build();
        when(tokenRepo.findActiveByCompany(company)).thenReturn(Optional.of(token));
        when(userRepo.findById(10L)).thenReturn(Optional.of(ownerUser));

        CoordinatorVerifyCodeResponse resp = service.verifyCode(company, rawCode);

        assertThat(resp.verified()).isTrue();
        assertThat(resp.coordinatorWhatsappVerified()).isTrue();
        assertThat(resp.coordinatorUserId()).isEqualTo(10L);
        assertThat(resp.coordinatorName()).isEqualTo("Laura García");

        // Verifica que Company se persistió con los 3 fields.
        ArgumentCaptor<Company> companyCap = ArgumentCaptor.forClass(Company.class);
        verify(companyRepo).save(companyCap.capture());
        Company saved = companyCap.getValue();
        assertThat(saved.getCoordinatorWhatsappVerified()).isTrue();
        assertThat(saved.getCoordinatorUserId()).isEqualTo(10L);
        assertThat(saved.getCoordinatorWhatsapp()).isEqualTo("+5491111111111");
    }

    @Test
    @DisplayName("verify: código incorrecto → incrementa attempts + mensaje de intentos restantes")
    void verifyCode_wrong() {
        String correctHash = sha256Hex("123456");
        CoordinatorWhatsappVerificationToken token = CoordinatorWhatsappVerificationToken.builder()
                .id(50L).company(company)
                .tokenHash(correctHash).phoneE164("+5491111111111").userId(10L)
                .expiresAt(LocalDateTime.now().plusMinutes(5)).attempts(0).build();
        when(tokenRepo.findActiveByCompany(company)).thenReturn(Optional.of(token));

        assertThatThrownBy(() -> service.verifyCode(company, "999999"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Código incorrecto")
                .hasMessageContaining("4 intentos"); // 5 - 1 = 4

        // Verifica que se persistió el incremento de attempts.
        assertThat(token.getAttempts()).isEqualTo(1);
        verify(tokenRepo).save(token);
        // No se persistió Company.
        verify(companyRepo, never()).save(any());
    }

    @Test
    @DisplayName("verify: token expirado → IllegalStateException, no muta nada")
    void verifyCode_expired() {
        String hashed = sha256Hex("123456");
        CoordinatorWhatsappVerificationToken token = CoordinatorWhatsappVerificationToken.builder()
                .id(50L).company(company)
                .tokenHash(hashed).phoneE164("+5491111111111").userId(10L)
                .expiresAt(LocalDateTime.now().minusMinutes(1)) // expirado
                .attempts(0).build();
        when(tokenRepo.findActiveByCompany(company)).thenReturn(Optional.of(token));

        assertThatThrownBy(() -> service.verifyCode(company, "123456"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("venció");

        verify(companyRepo, never()).save(any());
    }

    @Test
    @DisplayName("verify: token quemado (max attempts) → mensaje 'demasiados intentos'")
    void verifyCode_burned() {
        String hashed = sha256Hex("123456");
        CoordinatorWhatsappVerificationToken token = CoordinatorWhatsappVerificationToken.builder()
                .id(50L).company(company)
                .tokenHash(hashed).phoneE164("+5491111111111").userId(10L)
                .expiresAt(LocalDateTime.now().plusMinutes(5))
                .attempts(5) // ya al max
                .build();
        when(tokenRepo.findActiveByCompany(company)).thenReturn(Optional.of(token));

        assertThatThrownBy(() -> service.verifyCode(company, "123456"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Demasiados intentos");

        // El token se marca burned (usedAt set).
        assertThat(token.getUsedAt()).isNotNull();
        verify(companyRepo, never()).save(any());
    }

    @Test
    @DisplayName("verify: no hay token activo → IllegalArgumentException 'pedí uno nuevo'")
    void verifyCode_no_token() {
        when(tokenRepo.findActiveByCompany(company)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.verifyCode(company, "123456"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Pedí uno nuevo");
    }

    // ── Helper: SHA-256 hex igual al del service ────────────────────────────
    private String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(64);
            for (byte b : hash) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
