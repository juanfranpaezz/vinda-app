package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.model.dto.consumer.ConsumerRegisterDTO;
import com.vinda.vinda.model.dto.consumer.ConsumerRegisterStartDTO;
import com.vinda.vinda.model.dto.consumer.ConsumerVerifyOtpDTO;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.AccountStatus;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.ClientProfileRepository;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.service.EmailNotificationService;
import com.vinda.vinda.service.JwtService;
import com.vinda.vinda.service.OtpService;
import com.vinda.vinda.service.RefreshTokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Unit tests for ConsumerAuthServiceImpl — focusing on BP-09 (user enumeration prevention).
 *
 * BP-09: registerConsumer must return the same ConsumerRegisterStartDTO shape regardless of
 * whether phone/email is new or already exists. No exception must be thrown for duplicate paths.
 *
 * Test ordering note: Tests 2 and 3 (existing phone/email) depend on mocked repo returning
 * Optional.of(...) — independent of test 1 (happy path). Do not reorder without adjusting mocks.
 */
@ExtendWith(MockitoExtension.class)
class ConsumerAuthServiceImplTest {

    @Mock private UserAccountRepository userAccountRepository;
    @Mock private ClientProfileRepository clientProfileRepository;
    @Mock private OtpService otpService;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private JwtService jwtService;
    @Mock private RefreshTokenService refreshTokenService;
    @Mock private EmailNotificationService emailNotificationService;

    private ConsumerAuthServiceImpl service;

    // Valid E.164 Argentine number — libphonenumber accepts this format
    private static final String VALID_PHONE = "+5491112345678";

    @BeforeEach
    void setUp() {
        service = new ConsumerAuthServiceImpl(
                userAccountRepository,
                clientProfileRepository,
                otpService,
                passwordEncoder,
                jwtService,
                refreshTokenService,
                emailNotificationService);
    }

    private ConsumerRegisterDTO buildDto() {
        ConsumerRegisterDTO dto = new ConsumerRegisterDTO();
        dto.setPhone(VALID_PHONE);
        dto.setEmail("test@example.com");
        dto.setFullName("Juan Test");
        // OR-07 Ley 25.326 Art 5.2: consent versions required since W-LEGAL-2 (2026-04-24)
        dto.setAcceptedTosVersion(1);
        dto.setAcceptedPrivacyVersion(1);
        return dto;
    }

    // ──────────────────────────── Test (a): happy path ────────────────────────────

    /**
     * BP-09 Test (a): New phone + new email → OTP sent, returns ConsumerRegisterStartDTO, no exception.
     */
    @Test
    @DisplayName("(a) New phone+email: OTP sent, returns start DTO, no exception")
    void registerConsumer_newUser_sendsOtpAndReturnsDto() {
        // Arrange
        ConsumerRegisterDTO dto = buildDto();
        when(userAccountRepository.findByPhone(anyString())).thenReturn(Optional.empty());
        when(userAccountRepository.findByEmail(anyString())).thenReturn(Optional.empty());
        when(passwordEncoder.encode(anyString())).thenReturn("$hashed$");
        UserAccount saved = UserAccount.builder()
                .id(1L)
                .email(dto.getEmail())
                .phone(VALID_PHONE)
                .role(com.vinda.vinda.model.enums.AccountRole.USER)
                .accountStatus(AccountStatus.ACTIVE)
                .isActive(true)
                .build();
        when(userAccountRepository.save(any(UserAccount.class))).thenReturn(saved);
        when(clientProfileRepository.save(any(ClientProfile.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(otpService.getProviderName()).thenReturn("WHATSAPP");

        // Act
        ConsumerRegisterStartDTO result = service.registerConsumer(dto);

        // Assert
        assertThat(result).isNotNull();
        assertThat(result.getOtpSentChannel()).isEqualTo("WHATSAPP");
        assertThat(result.getExpiresInSeconds()).isEqualTo(600);
        verify(otpService).sendOtp(anyString(), anyString());
        verify(userAccountRepository).save(any(UserAccount.class));
    }

    // ──────────────────────────── Test (b): existing phone ────────────────────────────

    /**
     * BP-09 Test (b): Existing phone → same shape DTO returned, NO exception thrown.
     * The caller must NOT be able to distinguish this path from the happy path.
     */
    @Test
    @DisplayName("(b) BP-09: Existing phone → same shape DTO, no exception (anti-enumeration)")
    void registerConsumer_existingPhone_returnsDtoWithoutException() {
        // Arrange
        ConsumerRegisterDTO dto = buildDto();
        UserAccount existingUser = UserAccount.builder()
                .id(99L)
                .phone(VALID_PHONE)
                .email("existing@example.com")
                .role(com.vinda.vinda.model.enums.AccountRole.USER)
                .accountStatus(AccountStatus.ACTIVE)
                .isActive(true)
                .build();
        when(userAccountRepository.findByPhone(anyString())).thenReturn(Optional.of(existingUser));
        when(passwordEncoder.encode(anyString())).thenReturn("$newhash$");
        when(userAccountRepository.save(any(UserAccount.class))).thenReturn(existingUser);
        when(otpService.getProviderName()).thenReturn("WHATSAPP");

        // Act + Assert — NO exception must be thrown (BP-09 core invariant)
        assertThatCode(() -> service.registerConsumer(dto)).doesNotThrowAnyException();

        ConsumerRegisterStartDTO result = service.registerConsumer(dto);
        assertThat(result).isNotNull();
        assertThat(result.getOtpSentChannel()).isEqualTo("WHATSAPP");
        assertThat(result.getExpiresInSeconds()).isEqualTo(600);

        // Existing user must have OTP updated (re-send flow)
        verify(userAccountRepository, atLeastOnce()).save(existingUser);
        // New user must NOT be created
        verify(clientProfileRepository, never()).save(any(ClientProfile.class));
    }

    // ──────────────────────────── Test (c): existing email ────────────────────────────

    /**
     * BP-09 Test (c): Existing email (different phone) → same shape DTO, NO exception thrown.
     * The caller must NOT be able to distinguish "email taken" from "new user".
     */
    @Test
    @DisplayName("(c) BP-09: Existing email (different phone) → same shape DTO, no exception (anti-enumeration)")
    void registerConsumer_existingEmail_returnsDtoWithoutException() {
        // Arrange — phone is new but email belongs to another account
        ConsumerRegisterDTO dto = buildDto();
        UserAccount existingUser = UserAccount.builder()
                .id(88L)
                .phone("+5491100000000")
                .email(dto.getEmail())
                .role(com.vinda.vinda.model.enums.AccountRole.USER)
                .accountStatus(AccountStatus.ACTIVE)
                .isActive(true)
                .build();
        when(userAccountRepository.findByPhone(anyString())).thenReturn(Optional.empty());
        when(userAccountRepository.findByEmail(anyString())).thenReturn(Optional.of(existingUser));
        when(otpService.getProviderName()).thenReturn("WHATSAPP");

        // Act + Assert — NO exception must be thrown (BP-09 core invariant)
        assertThatCode(() -> service.registerConsumer(dto)).doesNotThrowAnyException();

        ConsumerRegisterStartDTO result = service.registerConsumer(dto);
        assertThat(result).isNotNull();
        assertThat(result.getOtpSentChannel()).isEqualTo("WHATSAPP");
        assertThat(result.getExpiresInSeconds()).isEqualTo(600);

        // No new user or profile must be created
        verify(userAccountRepository, never()).save(argThat(u -> !u.equals(existingUser)));
        verify(clientProfileRepository, never()).save(any(ClientProfile.class));
        // No OTP send for this path (email-only collision — no phone to send to)
        verify(otpService, never()).sendOtp(anyString(), anyString());
    }

    // ──────────────────────────── Tests H-3: verifyOtp timing equalization ───────────

    /**
     * H-3 (2026-05-11): Cuando el teléfono no existe, el servicio DEBE ejecutar un bcrypt
     * dummy compare antes de retornar el error genérico. Esto equaliza el timing de la rama
     * "phone no existe" (~1ms sin dummy) con la rama "OTP incorrecto" (~150ms con bcrypt).
     *
     * Verificamos que passwordEncoder.encode() se llama para inicializar el hash dummy
     * Y que passwordEncoder.matches() se llama con el OTP enviado y el hash dummy.
     * Esto confirma que el dummy compare siempre se ejecuta — no hay early-return.
     */
    @Test
    @DisplayName("H-3: verifyOtp con phone inexistente → ejecuta dummy bcrypt (equaliza timing)")
    void verifyOtp_phoneNotFound_executesDummyBcrypt() {
        // Arrange
        ConsumerVerifyOtpDTO dto = new ConsumerVerifyOtpDTO();
        dto.setPhone(VALID_PHONE);
        dto.setOtpCode("123456");

        when(userAccountRepository.findByPhone(anyString())).thenReturn(Optional.empty());
        // El dummy hash se inicializa con encode("000000") en el primer request
        when(passwordEncoder.encode(eq("000000"))).thenReturn("$2a$dummy$hash");
        // El dummy compare llama matches(otpCode, dummyHash)
        when(passwordEncoder.matches(eq("123456"), eq("$2a$dummy$hash"))).thenReturn(false);

        // Act — debe lanzar InvalidEntityException con el mensaje genérico (BP-03)
        assertThatThrownBy(() -> service.verifyOtp(dto))
                .isInstanceOf(InvalidEntityException.class)
                .hasMessageContaining("Código o teléfono inválido");

        // Assert — se llamó encode para inicializar el dummy hash
        verify(passwordEncoder).encode("000000");
        // Assert — se llamó matches para el dummy compare (timing equalization)
        verify(passwordEncoder).matches("123456", "$2a$dummy$hash");
    }

    /**
     * H-3: Segunda llamada con phone inexistente NO debe reinicializar el dummyOtpHash.
     * La inicialización es lazy pero solo se hace una vez (double-checked locking).
     * En la segunda llamada, encode("000000") NO se vuelve a invocar.
     */
    @Test
    @DisplayName("H-3: verifyOtp segunda llamada phone inexistente → reutiliza dummy hash (no re-encode)")
    void verifyOtp_phoneNotFound_secondCall_reusesDummyHash() {
        // Arrange
        ConsumerVerifyOtpDTO dto = new ConsumerVerifyOtpDTO();
        dto.setPhone(VALID_PHONE);
        dto.setOtpCode("999999");

        when(userAccountRepository.findByPhone(anyString())).thenReturn(Optional.empty());
        when(passwordEncoder.encode(eq("000000"))).thenReturn("$2a$dummy$hash");
        when(passwordEncoder.matches(anyString(), anyString())).thenReturn(false);

        // Act — two calls
        assertThatThrownBy(() -> service.verifyOtp(dto)).isInstanceOf(InvalidEntityException.class);
        assertThatThrownBy(() -> service.verifyOtp(dto)).isInstanceOf(InvalidEntityException.class);

        // Assert — encode se llamó solo UNA vez (lazy init no se repite)
        verify(passwordEncoder, times(1)).encode("000000");
        // matches se llamó dos veces (una por cada request)
        verify(passwordEncoder, times(2)).matches(anyString(), anyString());
    }
}
