package com.vinda.vinda.service;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.exception.StepUpRequiredException;
import com.vinda.vinda.model.dto.admin.ActionTokenRequestDTO;
import com.vinda.vinda.model.dto.admin.ActionTokenResponseDTO;
import com.vinda.vinda.model.dto.admin.ActionTokenVerifyDTO;
import com.vinda.vinda.model.entity.ActionToken;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.ActionTokenRepository;
import com.vinda.vinda.service.impl.ActionTokenServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for ActionTokenServiceImpl — ADMIN-07 step-up auth.
 *
 * Test ordering note: these tests are independent — each builds its own mocks
 * in @BeforeEach. Do NOT reorder assuming shared state. R-46 (code-comments.md).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ActionTokenService — step-up authentication (ADMIN-07)")
class ActionTokenServiceTest {

    @Mock
    private ActionTokenRepository actionTokenRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private ActionTokenServiceImpl service;

    private UserAccount adminUser;

    @BeforeEach
    void setUp() {
        adminUser = UserAccount.builder()
                .id(99L)
                .email("admin@vinda.internal")
                .role(com.vinda.vinda.model.enums.AccountRole.ADMIN)
                .passwordHash("$2a$10$hashedPasswordHere")
                .isActive(true)
                .build();
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // Test 1: Happy path — full lifecycle: request then verify
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("Happy path: request issues token, verify consumes it and returns true")
    void happyPath_requestAndVerify() {
        // Arrange — request phase
        ActionTokenRequestDTO requestDTO = ActionTokenRequestDTO.builder()
                .action("SUSPEND_COMPANY")
                .password("CorrectAdminPassword1!")
                .build();

        // No rate-limit hits for this admin
        when(actionTokenRepository.countByAdminIdAndCreatedAtAfter(eq(99L), any(LocalDateTime.class)))
                .thenReturn(0L);

        // Password check passes
        when(passwordEncoder.matches("CorrectAdminPassword1!", "$2a$10$hashedPasswordHere"))
                .thenReturn(true);

        // BCrypt encode for storage
        when(passwordEncoder.encode(anyString())).thenReturn("$2a$10$storedHash");

        // Simulate DB save returning a token with ID
        ArgumentCaptor<ActionToken> savedTokenCaptor = ArgumentCaptor.forClass(ActionToken.class);
        ActionToken persistedToken = ActionToken.builder()
                .id(42L)
                .admin(adminUser)
                .tokenHash("$2a$10$storedHash")
                .action("SUSPEND_COMPANY")
                .expiresAt(LocalDateTime.now().plusMinutes(5))
                .build();
        when(actionTokenRepository.save(any(ActionToken.class))).thenReturn(persistedToken);

        // Act — request
        ActionTokenResponseDTO response = service.request(adminUser, requestDTO);

        // Assert — response shape
        assertThat(response.getTokenId()).isEqualTo(42L);
        assertThat(response.getRawToken()).isNotBlank();
        assertThat(response.getAction()).isEqualTo("SUSPEND_COMPANY");
        assertThat(response.getExpiresAt()).isAfter(LocalDateTime.now());

        // Verify that save was called with a hashed token (never plaintext)
        verify(actionTokenRepository).save(savedTokenCaptor.capture());
        ActionToken capturedToken = savedTokenCaptor.getValue();
        assertThat(capturedToken.getTokenHash()).isEqualTo("$2a$10$storedHash"); // BCrypt hash, not raw UUID
        assertThat(capturedToken.getAction()).isEqualTo("SUSPEND_COMPANY");
        assertThat(capturedToken.getAdmin()).isEqualTo(adminUser);

        // Arrange — verify phase
        // Simulate loadingthe unused token (with PESSIMISTIC_WRITE lock)
        ActionToken unusedToken = ActionToken.builder()
                .id(42L)
                .admin(adminUser)
                .tokenHash("$2a$10$storedHash")
                .action("SUSPEND_COMPANY")
                .expiresAt(LocalDateTime.now().plusMinutes(4)) // still valid
                .usedAt(null)
                .build();
        when(actionTokenRepository.findUnusedByIdForUpdate(42L)).thenReturn(Optional.of(unusedToken));
        // BCrypt verify passes
        when(passwordEncoder.matches(anyString(), eq("$2a$10$storedHash"))).thenReturn(true);
        // Second save (mark usedAt)
        when(actionTokenRepository.save(any(ActionToken.class))).thenReturn(unusedToken);

        ActionTokenVerifyDTO verifyDTO = ActionTokenVerifyDTO.builder()
                .tokenId(42L)
                .rawToken(response.getRawToken())
                .action("SUSPEND_COMPANY")
                .build();

        // Act — verify
        boolean result = service.verify(adminUser, verifyDTO);

        // Assert
        assertThat(result).isTrue();
        // Token must have usedAt set (single-use consumed)
        assertThat(unusedToken.getUsedAt()).isNotNull();
        verify(actionTokenRepository, times(2)).save(any(ActionToken.class)); // once for request, once for verify
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // Test 2: 5-minute expiry rejection
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("Expired token: verify() throws BadRequestException when TTL exceeded")
    void expiredToken_throwsBadRequest() {
        // Arrange — token that expired 1 second ago
        ActionToken expiredToken = ActionToken.builder()
                .id(7L)
                .admin(adminUser)
                .tokenHash("$2a$10$anyHash")
                .action("TOGGLE_USER_ACTIVE")
                // expiresAt in the past — simulates 5-minute TTL elapsed
                .expiresAt(LocalDateTime.now().minusSeconds(1))
                .usedAt(null)
                .build();

        when(actionTokenRepository.findUnusedByIdForUpdate(7L)).thenReturn(Optional.of(expiredToken));

        ActionTokenVerifyDTO dto = ActionTokenVerifyDTO.builder()
                .tokenId(7L)
                .rawToken("some-raw-token")
                .action("TOGGLE_USER_ACTIVE")
                .build();

        // Act & Assert
        assertThatThrownBy(() -> service.verify(adminUser, dto))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("expirado");

        // BCrypt.matches() must NOT be called on an expired token — no point spending
        // the BCrypt cost on a token we're about to reject anyway. But more importantly:
        // checking TTL before BCrypt closes a timing oracle where an attacker could
        // measure BCrypt cost to confirm the token hash was being checked. R-STEP-UP.
        verify(passwordEncoder, never()).matches(anyString(), anyString());
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // Test 3: Single-use rejection after first verify call
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("Single-use: second verify() with the same tokenId throws BadRequestException")
    void singleUse_secondVerifyRejected() {
        // After the first verify(), findUnusedByIdForUpdate returns empty because
        // the DB query filters WHERE usedAt IS NULL — and usedAt was set by the first call.
        // This simulates the DB correctly returning empty for an already-consumed token.
        when(actionTokenRepository.findUnusedByIdForUpdate(55L)).thenReturn(Optional.empty());

        ActionTokenVerifyDTO dto = ActionTokenVerifyDTO.builder()
                .tokenId(55L)
                .rawToken("already-used-raw-token")
                .action("SUSPEND_COMPANY")
                .build();

        // Act & Assert — second verify must be rejected
        assertThatThrownBy(() -> service.verify(adminUser, dto))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("inválido o ya utilizado");

        // Single-use invariant: BCrypt not called when token not found (already consumed/doesn't exist)
        verify(passwordEncoder, never()).matches(anyString(), anyString());
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // Test 4: requireValidToken() — null headers trigger StepUpRequiredException
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("requireValidToken: null tokenId throws StepUpRequiredException immediately")
    void requireValidToken_nullHeaders_throwsStepUpRequired() {
        assertThatThrownBy(() -> service.requireValidToken(adminUser, null, null, "SUSPEND_COMPANY"))
                .isInstanceOf(StepUpRequiredException.class)
                .extracting("action")
                .isEqualTo("SUSPEND_COMPANY");

        // No DB calls when headers are null — fast-path rejection
        verifyNoInteractions(actionTokenRepository);
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // Test 5: Cross-action replay rejected
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("Action mismatch: token issued for SUSPEND_COMPANY cannot verify TOGGLE_USER_ACTIVE")
    void crossActionReplay_rejected() {
        // Arrange — token issued for SUSPEND_COMPANY
        ActionToken token = ActionToken.builder()
                .id(12L)
                .admin(adminUser)
                .tokenHash("$2a$10$anyHash")
                .action("SUSPEND_COMPANY")
                .expiresAt(LocalDateTime.now().plusMinutes(4)) // valid TTL
                .usedAt(null)
                .build();

        when(actionTokenRepository.findUnusedByIdForUpdate(12L)).thenReturn(Optional.of(token));

        // Attempt to use it for a DIFFERENT action
        ActionTokenVerifyDTO dto = ActionTokenVerifyDTO.builder()
                .tokenId(12L)
                .rawToken("raw-token")
                .action("TOGGLE_USER_ACTIVE") // mismatch!
                .build();

        // Act & Assert
        assertThatThrownBy(() -> service.verify(adminUser, dto))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("válido para esta acción");

        // BCrypt not called when action mismatches — no point wasting BCrypt cost
        verify(passwordEncoder, never()).matches(anyString(), anyString());
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // Test 6: Rate limit prevents brute-force via repeated request() calls
    // ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("Rate limit: 5+ requests in 15 minutes throws BadRequestException")
    void rateLimitExceeded_throws() {
        when(actionTokenRepository.countByAdminIdAndCreatedAtAfter(eq(99L), any(LocalDateTime.class)))
                .thenReturn(5L); // already at limit

        ActionTokenRequestDTO dto = ActionTokenRequestDTO.builder()
                .action("SUSPEND_COMPANY")
                .password("AnyPassword")
                .build();

        assertThatThrownBy(() -> service.request(adminUser, dto))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Demasiados intentos");

        // Password check must NOT run when rate-limited — prevent timing oracle
        verify(passwordEncoder, never()).matches(anyString(), anyString());
    }
}
