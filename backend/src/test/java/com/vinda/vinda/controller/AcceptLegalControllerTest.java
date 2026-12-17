package com.vinda.vinda.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.controller.auth.AcceptLegalController;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.filter.TosAcceptanceFilter;
import com.vinda.vinda.model.dto.auth.AcceptLegalRequestDTO;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.utils.SecurityUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Controller-layer tests for POST /api/auth/accept-legal.
 *
 * MEDIUM-1 (R-phase 2026-04-24): Verifies that the server ALWAYS stores
 * CURRENT_TOS_VERSION / CURRENT_PRIVACY_VERSION regardless of what the
 * client sends in the request body. A client sending tosVersion=999 must
 * NOT have that value persisted — server pins to the constant.
 *
 * Tests:
 *   1. acceptLegal_happyPath_storesServerVersion — normal acceptance stores CURRENT constants
 *   2. acceptLegal_clientSendsFutureVersion_storesServerVersion — MEDIUM-1: version=999 → stored as CURRENT
 *   3. acceptLegal_missingTosVersion_returns400 — Bean Validation null check
 *   4. acceptLegal_missingPrivacyVersion_returns400 — Bean Validation null check
 *   5. acceptLegal_zeroVersion_returns400 — Bean Validation @Min(1) check
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AcceptLegalController — MEDIUM-1 server-side version pin (R-phase 2026-04-24)")
class AcceptLegalControllerTest {

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock private UserAccountService userAccountService;
    @Mock private UserAccountRepository userAccountRepository;
    @Mock private SecurityUtils securityUtils;

    @InjectMocks
    private AcceptLegalController acceptLegalController;

    private static final Long USER_ID = 42L;
    private static final String ENDPOINT = "/api/auth/accept-legal";

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(acceptLegalController)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();
    }

    // ── Happy path ──────────────────────────────────────────────────────────────

    @Test
    @DisplayName("acceptLegal: normal acceptance with current version → 200 + server-pinned version in response")
    void acceptLegal_happyPath_storesServerVersion() throws Exception {
        // Arrange
        UserAccount account = new UserAccount();
        when(securityUtils.getCurrentUserId()).thenReturn(USER_ID);
        when(userAccountService.findById(USER_ID)).thenReturn(account);
        when(userAccountRepository.save(any())).thenReturn(account);

        AcceptLegalRequestDTO dto = AcceptLegalRequestDTO.builder()
                .tosVersion(TosAcceptanceFilter.CURRENT_TOS_VERSION)
                .privacyVersion(TosAcceptanceFilter.CURRENT_PRIVACY_VERSION)
                .build();

        // Act + Assert
        mockMvc.perform(post(ENDPOINT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isOk())
                // Response must echo the server-side constants, not client values
                .andExpect(jsonPath("$.accepted").value(true))
                .andExpect(jsonPath("$.tosVersion").value(TosAcceptanceFilter.CURRENT_TOS_VERSION))
                .andExpect(jsonPath("$.privacyVersion").value(TosAcceptanceFilter.CURRENT_PRIVACY_VERSION));

        // Verify the entity was actually saved with CURRENT constants
        ArgumentCaptor<UserAccount> captor = ArgumentCaptor.forClass(UserAccount.class);
        verify(userAccountRepository).save(captor.capture());
        assertThat(captor.getValue().getAcceptedTosVersion())
                .isEqualTo(TosAcceptanceFilter.CURRENT_TOS_VERSION);
        assertThat(captor.getValue().getAcceptedPrivacyVersion())
                .isEqualTo(TosAcceptanceFilter.CURRENT_PRIVACY_VERSION);
    }

    // ── MEDIUM-1 core test ──────────────────────────────────────────────────────

    @Test
    @DisplayName("MEDIUM-1: client sends future version=999 → stored value is CURRENT_TOS_VERSION, NOT 999")
    void acceptLegal_clientSendsFutureVersion_storesServerVersion() throws Exception {
        // This is the core MEDIUM-1 fix: if the client sends a future version (e.g., 999),
        // the server must IGNORE it and pin CURRENT_TOS_VERSION / CURRENT_PRIVACY_VERSION.
        // Before the fix, the controller stored dto.getTosVersion() verbatim, which allowed
        // an authenticated user to pre-accept ToS versions that don't exist yet, bypassing
        // future re-acceptance gates.

        UserAccount account = new UserAccount();
        when(securityUtils.getCurrentUserId()).thenReturn(USER_ID);
        when(userAccountService.findById(USER_ID)).thenReturn(account);
        when(userAccountRepository.save(any())).thenReturn(account);

        // Attacker sends a future version that doesn't exist yet
        AcceptLegalRequestDTO dto = AcceptLegalRequestDTO.builder()
                .tosVersion(999999)    // future version exploit attempt
                .privacyVersion(999999)
                .build();

        // Act
        mockMvc.perform(post(ENDPOINT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isOk())
                // Response must reflect server-side constants, NOT the client's 999999
                .andExpect(jsonPath("$.tosVersion").value(TosAcceptanceFilter.CURRENT_TOS_VERSION))
                .andExpect(jsonPath("$.privacyVersion").value(TosAcceptanceFilter.CURRENT_PRIVACY_VERSION));

        // Verify that what got persisted is the server constant, not the attacker's value
        ArgumentCaptor<UserAccount> captor = ArgumentCaptor.forClass(UserAccount.class);
        verify(userAccountRepository).save(captor.capture());
        UserAccount saved = captor.getValue();

        // CRITICAL assertion: stored version must equal server constant, not client input
        assertThat(saved.getAcceptedTosVersion())
                .as("Server must pin CURRENT_TOS_VERSION, not client-supplied 999999")
                .isEqualTo(TosAcceptanceFilter.CURRENT_TOS_VERSION)
                .isNotEqualTo(999999);
        assertThat(saved.getAcceptedPrivacyVersion())
                .as("Server must pin CURRENT_PRIVACY_VERSION, not client-supplied 999999")
                .isEqualTo(TosAcceptanceFilter.CURRENT_PRIVACY_VERSION)
                .isNotEqualTo(999999);
    }

    // ── Bean Validation ─────────────────────────────────────────────────────────

    @Test
    @DisplayName("acceptLegal: missing tosVersion → 400 Bad Request")
    void acceptLegal_missingTosVersion_returns400() throws Exception {
        // @NotNull on tosVersion must reject null
        String body = "{\"privacyVersion\":1}";
        mockMvc.perform(post(ENDPOINT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("acceptLegal: missing privacyVersion → 400 Bad Request")
    void acceptLegal_missingPrivacyVersion_returns400() throws Exception {
        // @NotNull on privacyVersion must reject null
        String body = "{\"tosVersion\":1}";
        mockMvc.perform(post(ENDPOINT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("acceptLegal: tosVersion=0 → 400 Bad Request (@Min(1) validation)")
    void acceptLegal_zeroVersion_returns400() throws Exception {
        // @Min(1) must reject zero (prevents trivially invalid requests)
        AcceptLegalRequestDTO dto = AcceptLegalRequestDTO.builder()
                .tosVersion(0)
                .privacyVersion(1)
                .build();
        mockMvc.perform(post(ENDPOINT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isBadRequest());
    }
}
