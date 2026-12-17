package com.vinda.vinda.service;

import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.model.entity.PasswordResetToken;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.PasswordResetTokenRepository;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.service.impl.PasswordResetServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Password Reset Service Tests")
class PasswordResetServiceTest {

    @Mock private PasswordResetTokenRepository tokenRepository;
    @Mock private UserAccountRepository userAccountRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private JavaMailSender mailSender;

    @InjectMocks
    private PasswordResetServiceImpl service;

    private UserAccount testUser;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "publicWebBaseUrl", "https://vinda.app");
        ReflectionTestUtils.setField(service, "mailFrom", "");

        testUser = UserAccount.builder()
                .id(1L)
                .email("test@example.com")
                .fullName("Test User")
                .passwordHash("old-hash")
                .isActive(true)
                .build();
    }

    /**
     * SEC-12: Helper — mirrors the sha256Hex logic in PasswordResetServiceImpl.
     * Tests must mock findByToken(hash), not findByToken(rawToken).
     */
    private static String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    @DisplayName("requestReset — email inexistente no revela info (silencioso)")
    void requestReset_unknownEmail_silent() {
        when(userAccountRepository.findByEmail("unknown@test.com")).thenReturn(Optional.empty());
        assertDoesNotThrow(() -> service.requestReset("unknown@test.com"));
        verify(tokenRepository, never()).save(any());
    }

    @Test
    @DisplayName("requestReset — usuario inactivo no genera token")
    void requestReset_inactiveUser_silent() {
        testUser.setIsActive(false);
        when(userAccountRepository.findByEmail("test@example.com")).thenReturn(Optional.of(testUser));
        service.requestReset("test@example.com");
        verify(tokenRepository, never()).save(any());
    }

    @Test
    @DisplayName("requestReset — rate limit (5/hora)")
    void requestReset_rateLimited() {
        when(userAccountRepository.findByEmail("test@example.com")).thenReturn(Optional.of(testUser));
        when(tokenRepository.countByUserAccountIdAndCreatedAtAfter(eq(1L), any())).thenReturn(5L);
        service.requestReset("test@example.com");
        verify(tokenRepository, never()).save(any());
    }

    @Test
    @DisplayName("requestReset — genera token, lo hashea y lo guarda (SEC-12)")
    void requestReset_success() {
        when(userAccountRepository.findByEmail("test@example.com")).thenReturn(Optional.of(testUser));
        when(tokenRepository.countByUserAccountIdAndCreatedAtAfter(eq(1L), any())).thenReturn(0L);
        when(tokenRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.requestReset("test@example.com");

        ArgumentCaptor<PasswordResetToken> cap = ArgumentCaptor.forClass(PasswordResetToken.class);
        verify(tokenRepository).save(cap.capture());
        PasswordResetToken saved = cap.getValue();
        assertNotNull(saved.getToken());
        // SEC-12: the stored token must be a 64-char hex SHA-256 hash, never the raw token
        assertEquals(64, saved.getToken().length(), "Stored token must be a SHA-256 hex hash (64 chars)");
        assertTrue(saved.getToken().matches("[0-9a-f]{64}"), "Stored token must be lowercase hex");
        assertEquals(testUser, saved.getUserAccount());
        assertTrue(saved.getExpiresAt().isAfter(LocalDateTime.now()));
    }

    @Test
    @DisplayName("resetPassword — token inexistente → InvalidEntityException")
    void resetPassword_invalidToken() {
        // SEC-12: service hashes the input before looking up — mock with the hash
        when(tokenRepository.findByToken(sha256Hex("bad"))).thenReturn(Optional.empty());
        assertThrows(InvalidEntityException.class, () -> service.resetPassword("bad", "NewPass1"));
    }

    @Test
    @DisplayName("resetPassword — token ya usado → error")
    void resetPassword_usedToken() {
        String rawToken = "t1";
        PasswordResetToken prt = PasswordResetToken.builder()
                .token(sha256Hex(rawToken)).userAccount(testUser)
                .expiresAt(LocalDateTime.now().plusMinutes(30))
                .usedAt(LocalDateTime.now().minusMinutes(5))
                .build();
        when(tokenRepository.findByToken(sha256Hex(rawToken))).thenReturn(Optional.of(prt));

        InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                () -> service.resetPassword(rawToken, "NewPass1"));
        assertTrue(ex.getMessage().contains("ya fue utilizado"));
    }

    @Test
    @DisplayName("resetPassword — token expirado → error")
    void resetPassword_expiredToken() {
        String rawToken = "t2";
        PasswordResetToken prt = PasswordResetToken.builder()
                .token(sha256Hex(rawToken)).userAccount(testUser)
                .expiresAt(LocalDateTime.now().minusMinutes(1))
                .build();
        when(tokenRepository.findByToken(sha256Hex(rawToken))).thenReturn(Optional.of(prt));

        InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                () -> service.resetPassword(rawToken, "NewPass1"));
        assertTrue(ex.getMessage().contains("expiró"));
    }

    @Test
    @DisplayName("resetPassword — contraseña corta (< 8 chars) → error")
    void resetPassword_shortPassword() {
        String rawToken = "t3";
        PasswordResetToken prt = PasswordResetToken.builder()
                .token(sha256Hex(rawToken)).userAccount(testUser)
                .expiresAt(LocalDateTime.now().plusMinutes(30))
                .build();
        when(tokenRepository.findByToken(sha256Hex(rawToken))).thenReturn(Optional.of(prt));

        // Cualquier contraseña < 8 chars debe fallar (SEC-PWD-MIN: consistente con DTOs de registro)
        assertThrows(InvalidEntityException.class, () -> service.resetPassword(rawToken, "abc"));
    }

    @Test
    @DisplayName("resetPassword — contraseña de exactamente 7 chars (antes aceptada, ahora rechazada) → error")
    void resetPassword_7CharsPassword_rejectedAfterSecFix() {
        // SEC-PWD-MIN fix: antes el límite era < 6, permitiendo contraseñas de 6-7 chars.
        // Ahora el límite es < 8, consistente con todos los DTOs de registro del sistema.
        String rawToken = "t3b";
        PasswordResetToken prt = PasswordResetToken.builder()
                .token(sha256Hex(rawToken)).userAccount(testUser)
                .expiresAt(LocalDateTime.now().plusMinutes(30))
                .build();
        when(tokenRepository.findByToken(sha256Hex(rawToken))).thenReturn(Optional.of(prt));

        InvalidEntityException ex = assertThrows(InvalidEntityException.class,
                () -> service.resetPassword(rawToken, "1234567")); // exactamente 7 chars
        assertTrue(ex.getMessage().contains("8 caracteres"), "Mensaje debe indicar mínimo 8 caracteres");
    }

    @Test
    @DisplayName("resetPassword — contraseña de exactamente 8 chars → válida")
    void resetPassword_8CharsPassword_accepted() {
        // SEC-PWD-MIN: contraseña de 8 chars exactos debe ser aceptada.
        String rawToken = "t3c";
        PasswordResetToken prt = PasswordResetToken.builder()
                .token(sha256Hex(rawToken)).userAccount(testUser)
                .expiresAt(LocalDateTime.now().plusMinutes(30))
                .build();
        when(tokenRepository.findByToken(sha256Hex(rawToken))).thenReturn(Optional.of(prt));
        when(passwordEncoder.encode("12345678")).thenReturn("encoded");
        when(userAccountRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(tokenRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        assertDoesNotThrow(() -> service.resetPassword(rawToken, "12345678"));
    }

    @Test
    @DisplayName("resetPassword — éxito: cambia hash + marca token usado")
    void resetPassword_success() {
        String rawToken = "good";
        PasswordResetToken prt = PasswordResetToken.builder()
                .token(sha256Hex(rawToken)).userAccount(testUser)
                .expiresAt(LocalDateTime.now().plusMinutes(30))
                .build();
        when(tokenRepository.findByToken(sha256Hex(rawToken))).thenReturn(Optional.of(prt));
        when(passwordEncoder.encode("NewPass1")).thenReturn("encoded-hash");
        when(userAccountRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(tokenRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.resetPassword(rawToken, "NewPass1");

        assertEquals("encoded-hash", testUser.getPasswordHash());
        assertNotNull(prt.getUsedAt());
    }
}
