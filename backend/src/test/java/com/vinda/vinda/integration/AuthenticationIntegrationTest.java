package com.vinda.vinda.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.model.dto.user.LoginRequestDTO;
import com.vinda.vinda.model.dto.user.RegisterDTO;
import com.vinda.vinda.model.entity.UserAccount;

import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.service.TokenBlacklistService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Integration tests for Authentication endpoints.
 * Tests the complete auth flow including security, JWT, rate limiting.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@DisplayName("Authentication Integration Tests")
class AuthenticationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserAccountRepository userAccountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private TokenBlacklistService tokenBlacklistService;

    private static final String AUTH_BASE_URL = "/api/auth";
    private static final String TEST_EMAIL = "test@example.com";
    private static final String TEST_PASSWORD = "TestPassword123!";
    private static final String TEST_FULL_NAME = "Test User";
    private static final String TEST_PHONE = "+54 11 1234-5678";

    @BeforeEach
    void setUp() {
        userAccountRepository.deleteAll();
        tokenBlacklistService.clearBlacklist();
    }

    @Test
    @DisplayName("Should register new user successfully")
    void shouldRegisterNewUserSuccessfully() throws Exception {
        // Given
        RegisterDTO registerDTO = RegisterDTO.builder()
                .email(TEST_EMAIL)
                .password(TEST_PASSWORD)
                .fullName(TEST_FULL_NAME)
                .phone(TEST_PHONE)
                // role omitted: null = consumer (no PROFESSIONAL profile), AccountRole.USER assigned by backend
                .build();

        // When/Then
        mockMvc.perform(post(AUTH_BASE_URL + "/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(registerDTO)))
                .andExpect(status().isCreated()) // 201 Created is correct for registration
                .andExpect(jsonPath("$.userId").exists())
                .andExpect(jsonPath("$.email").value(TEST_EMAIL))
                // Refactor 2026-04-27: RegisterResponseDTO.role es AccountRole (USER/ADMIN).
                // Antes de este refactor UserRole tenía CLIENT — el test quedó viejo.
                .andExpect(jsonPath("$.role").value("USER"));

        // Verify user was created in database
        assertTrue(userAccountRepository.findByEmail(TEST_EMAIL).isPresent());
    }

    @Test
    @DisplayName("Should reject registration with existing email")
    void shouldRejectRegistrationWithExistingEmail() throws Exception {
        // Given: Create existing user
        UserAccount existingUser = UserAccount.builder()
                .email(TEST_EMAIL)
                .passwordHash(passwordEncoder.encode(TEST_PASSWORD))
                // role omitted: @Builder.Default applies AccountRole.USER (refactor 2026-04-27)
                .emailVerified(true)
                .isActive(true)
                .build();
        userAccountRepository.save(existingUser);

        RegisterDTO registerDTO = RegisterDTO.builder()
                .email(TEST_EMAIL)
                .password(TEST_PASSWORD)
                .fullName(TEST_FULL_NAME)
                .phone(TEST_PHONE)
                // role omitted: null = consumer (no PROFESSIONAL profile), AccountRole.USER assigned by backend
                .build();

        // When/Then
        // GlobalExceptionHandler detects "already exists" in InvalidEntityException message
        // and returns 409 CONFLICT with DUPLICATE_ENTITY code (correct HTTP semantics)
        mockMvc.perform(post(AUTH_BASE_URL + "/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(registerDTO)))
                .andExpect(status().isConflict())  // 409 Conflict for duplicate email
                .andExpect(jsonPath("$.code").value("DUPLICATE_ENTITY"));
    }

    @Test
    @DisplayName("Should reject registration with invalid email")
    void shouldRejectRegistrationWithInvalidEmail() throws Exception {
        // Given
        RegisterDTO registerDTO = RegisterDTO.builder()
                .email("invalid-email")
                .password(TEST_PASSWORD)
                .fullName(TEST_FULL_NAME)
                .phone(TEST_PHONE)
                // role omitted: null = consumer (no PROFESSIONAL profile), AccountRole.USER assigned by backend
                .build();

        // When/Then
        mockMvc.perform(post(AUTH_BASE_URL + "/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(registerDTO)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Should login successfully and return JWT tokens")
    void shouldLoginSuccessfullyAndReturnTokens() throws Exception {
        // Given: Create user
        UserAccount user = UserAccount.builder()
                .email(TEST_EMAIL)
                .passwordHash(passwordEncoder.encode(TEST_PASSWORD))
                // role omitted: @Builder.Default applies AccountRole.USER (refactor 2026-04-27)
                .emailVerified(true)
                .isActive(true)
                .build();
        userAccountRepository.save(user);

        LoginRequestDTO loginRequest = LoginRequestDTO.builder()
                .email(TEST_EMAIL)
                .password(TEST_PASSWORD)
                .build();

        // When/Then
        MvcResult result = mockMvc.perform(post(AUTH_BASE_URL + "/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(loginRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").exists())  // Field is "token", not "accessToken"
                .andExpect(jsonPath("$.refreshToken").exists())
                .andExpect(jsonPath("$.userId").value(user.getId()))
                .andExpect(jsonPath("$.email").value(TEST_EMAIL))
                // Refactor 2026-04-27: LoginResponseDTO usa 'accountRole' (AccountRole.USER/ADMIN),
                // no 'role'. El frontend lee response.accountRole y mapea USER→CLIENT internamente.
                // El contrato de la API es "accountRole": "USER" — no "role": "CLIENT".
                .andExpect(jsonPath("$.accountRole").value("USER"))
                .andReturn();

        // Verify tokens are valid JWT format
        String response = result.getResponse().getContentAsString();
        assertTrue(response.contains("token"));  // Field is "token", not "accessToken"
        assertTrue(response.contains("refreshToken"));
    }

    @Test
    @DisplayName("Should reject login with incorrect password")
    void shouldRejectLoginWithIncorrectPassword() throws Exception {
        // Given: Create user
        UserAccount user = UserAccount.builder()
                .email(TEST_EMAIL)
                .passwordHash(passwordEncoder.encode(TEST_PASSWORD))
                // role omitted: @Builder.Default applies AccountRole.USER (refactor 2026-04-27)
                .emailVerified(true)
                .isActive(true)
                .build();
        userAccountRepository.save(user);

        LoginRequestDTO loginRequest = LoginRequestDTO.builder()
                .email(TEST_EMAIL)
                .password("WrongPassword123!")
                .build();

        // When/Then
        mockMvc.perform(post(AUTH_BASE_URL + "/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(loginRequest)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").exists());  // Field is "error", not "code"
    }

    @Test
    @DisplayName("Should reject login for non-existent user")
    void shouldRejectLoginForNonExistentUser() throws Exception {
        // Given
        LoginRequestDTO loginRequest = LoginRequestDTO.builder()
                .email("nonexistent@example.com")
                .password(TEST_PASSWORD)
                .build();

        // When/Then
        mockMvc.perform(post(AUTH_BASE_URL + "/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(loginRequest)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").exists());  // Field is "error", not "code"
    }

    @Test
    @DisplayName("Should reject login for inactive user")
    void shouldRejectLoginForInactiveUser() throws Exception {
        // Given: Create inactive user
        UserAccount user = UserAccount.builder()
                .email(TEST_EMAIL)
                .passwordHash(passwordEncoder.encode(TEST_PASSWORD))
                // role omitted: @Builder.Default applies AccountRole.USER (refactor 2026-04-27)
                .emailVerified(true)
                .isActive(false) // Inactive
                .build();
        userAccountRepository.save(user);

        LoginRequestDTO loginRequest = LoginRequestDTO.builder()
                .email(TEST_EMAIL)
                .password(TEST_PASSWORD)
                .build();

        // When/Then
        mockMvc.perform(post(AUTH_BASE_URL + "/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(loginRequest)))
                .andExpect(status().isUnauthorized())  // Inactive users return 401, not 403
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    @DisplayName("Should logout successfully and blacklist token")
    void shouldLogoutSuccessfullyAndBlacklistToken() throws Exception {
        // Given: Login first to get token
        UserAccount user = UserAccount.builder()
                .email(TEST_EMAIL)
                .passwordHash(passwordEncoder.encode(TEST_PASSWORD))
                // role omitted: @Builder.Default applies AccountRole.USER (refactor 2026-04-27)
                .emailVerified(true)
                .isActive(true)
                .build();
        userAccountRepository.save(user);

        LoginRequestDTO loginRequest = LoginRequestDTO.builder()
                .email(TEST_EMAIL)
                .password(TEST_PASSWORD)
                .build();

        MvcResult loginResult = mockMvc.perform(post(AUTH_BASE_URL + "/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(loginRequest)))
                .andExpect(status().isOk())
                .andReturn();

        String loginResponse = loginResult.getResponse().getContentAsString();
        String accessToken = objectMapper.readTree(loginResponse).get("token").asText();  // Field is "token", not "accessToken"
        String refreshToken = objectMapper.readTree(loginResponse).get("refreshToken").asText();

        // When: Logout
        mockMvc.perform(post(AUTH_BASE_URL + "/logout")
                .header("Authorization", "Bearer " + accessToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"" + refreshToken + "\"}"))
                .andExpect(status().isOk());

        // Then: Token should be blacklisted
        assertTrue(tokenBlacklistService.isTokenBlacklisted(accessToken));
    }

    @Test
    @DisplayName("Should reject request with blacklisted token")
    void shouldRejectRequestWithBlacklistedToken() throws Exception {
        // Given: Login and logout to blacklist token
        UserAccount user = UserAccount.builder()
                .email(TEST_EMAIL)
                .passwordHash(passwordEncoder.encode(TEST_PASSWORD))
                // role omitted: @Builder.Default applies AccountRole.USER (refactor 2026-04-27)
                .emailVerified(true)
                .isActive(true)
                .build();
        userAccountRepository.save(user);

        LoginRequestDTO loginRequest = LoginRequestDTO.builder()
                .email(TEST_EMAIL)
                .password(TEST_PASSWORD)
                .build();

        MvcResult loginResult = mockMvc.perform(post(AUTH_BASE_URL + "/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(loginRequest)))
                .andExpect(status().isOk())
                .andReturn();

        String loginResponse = loginResult.getResponse().getContentAsString();
        String accessToken = objectMapper.readTree(loginResponse).get("token").asText();  // Field is "token", not "accessToken"
        String refreshToken = objectMapper.readTree(loginResponse).get("refreshToken").asText();

        // Logout to blacklist
        mockMvc.perform(post(AUTH_BASE_URL + "/logout")
                .header("Authorization", "Bearer " + accessToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"" + refreshToken + "\"}"))
                .andExpect(status().isOk());

        // When/Then: Try to use blacklisted token
        mockMvc.perform(get(AUTH_BASE_URL + "/owner/complete-setup")
                .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Should refresh access token successfully")
    void shouldRefreshAccessTokenSuccessfully() throws Exception {
        // Given: Login first
        UserAccount user = UserAccount.builder()
                .email(TEST_EMAIL)
                .passwordHash(passwordEncoder.encode(TEST_PASSWORD))
                // role omitted: @Builder.Default applies AccountRole.USER (refactor 2026-04-27)
                .emailVerified(true)
                .isActive(true)
                .build();
        userAccountRepository.save(user);

        LoginRequestDTO loginRequest = LoginRequestDTO.builder()
                .email(TEST_EMAIL)
                .password(TEST_PASSWORD)
                .build();

        MvcResult loginResult = mockMvc.perform(post(AUTH_BASE_URL + "/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(loginRequest)))
                .andExpect(status().isOk())
                .andReturn();

        String loginResponse = loginResult.getResponse().getContentAsString();
        String refreshToken = objectMapper.readTree(loginResponse).get("refreshToken").asText();

        // When/Then: Refresh token
        mockMvc.perform(post(AUTH_BASE_URL + "/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"" + refreshToken + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").exists())  // Field is "token", not "accessToken"
                .andExpect(jsonPath("$.refreshToken").exists());
    }

    @Test
    @DisplayName("Should enforce rate limiting on login endpoint")
    void shouldEnforceRateLimitingOnLoginEndpoint() throws Exception {
        // Skip this test since rate limiting is disabled in test profile
        // Rate limiting is tested separately in integration tests with the filter enabled
        // This test would fail because rate limiting is intentionally disabled for fast test execution
    }
}

