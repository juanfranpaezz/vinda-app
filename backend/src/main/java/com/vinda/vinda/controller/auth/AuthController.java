package com.vinda.vinda.controller.auth;

import com.vinda.vinda.model.dto.user.GoogleAuthRequestDTO;
import com.vinda.vinda.model.dto.user.LoginRequestDTO;
import com.vinda.vinda.model.dto.user.LoginResponseDTO;
import com.vinda.vinda.model.dto.user.RegisterDTO;
import com.vinda.vinda.model.dto.user.RegisterResponseDTO;
import com.vinda.vinda.model.dto.user.ResendVerificationRequestDTO;
import com.vinda.vinda.model.dto.user.UserAccountResponseDTO;
import com.vinda.vinda.model.dto.owner.OwnerRegisterDTO;
import com.vinda.vinda.model.dto.owner.OwnerRegisterResponseDTO;
import com.vinda.vinda.model.dto.company.CompanyConfigurationDTO;
import com.vinda.vinda.model.dto.company.CompanyRegisterResponseDTO;
import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.ProfessionalCompanyAssignment;
import com.vinda.vinda.model.entity.ProfessionalRoomAssignment;
import com.vinda.vinda.model.entity.Room;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.entity.UserRoleAssignment;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import com.vinda.vinda.model.dto.user.RefreshTokenRequestDTO;
import com.vinda.vinda.model.entity.RefreshToken;
import com.vinda.vinda.service.JwtService;
import com.vinda.vinda.service.ClientProfileService;
import com.vinda.vinda.service.ProfessionalProfileService;
import com.vinda.vinda.service.RefreshTokenService;
import com.vinda.vinda.service.TokenBlacklistService;
import com.vinda.vinda.service.FamilyMemberService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.CompanyConfigurationService;
import com.vinda.vinda.service.CompanyService;
import com.vinda.vinda.service.UserRoleAssignmentService;
import com.vinda.vinda.service.ProfessionalCompanyAssignmentService;
import com.vinda.vinda.service.EmployeeScheduleService;
import com.vinda.vinda.service.PasswordResetService;
import com.vinda.vinda.model.dto.user.PasswordResetRequestDTO;
import com.vinda.vinda.model.dto.user.PasswordResetDTO;
import com.vinda.vinda.service.EmailNotificationService;
import com.vinda.vinda.service.facade.AuthenticationFacade;
import com.vinda.vinda.service.facade.GoogleAuthFacade;
import com.vinda.vinda.utils.InputSanitizer;
import com.vinda.vinda.utils.SecurityUtils;
import com.vinda.vinda.monitoring.BusinessMetricsService;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import com.vinda.vinda.utils.TimezoneUtils;
import com.vinda.vinda.util.PiiMaskUtil;
import java.time.LocalDateTime;
import org.springframework.security.access.prepost.PreAuthorize;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "Endpoints para autenticación y registro de usuarios")
public class AuthController {

    private final UserAccountService userAccountService;
    private final com.vinda.vinda.repository.UserAccountRepository userAccountRepository;
    private final ProfessionalProfileService professionalProfileService;
    private final ClientProfileService clientProfileService;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final TokenBlacklistService tokenBlacklistService;
    private final AuthenticationFacade authenticationFacade;
    private final GoogleAuthFacade googleAuthFacade;
    // C-phase HR-Strategies (2026-04-27): consolidación a 1 sola strategy (decisión H#6 voto A).
    // UserRegistrationStrategy maneja consumer + profesional internamente vía RegisterDTO.role.
    private final com.vinda.vinda.service.registration.impl.UserRegistrationStrategy userRegistrationStrategy;
    private final CompanyConfigurationService companyConfigurationService;
    private final CompanyService companyService;
    private final UserRoleAssignmentService userRoleAssignmentService;
    private final ProfessionalCompanyAssignmentService professionalCompanyAssignmentService;
    private final EmployeeScheduleService employeeScheduleService;
    private final com.vinda.vinda.service.ServiceService serviceService;
    private final SecurityUtils securityUtils;
    private final ProfessionalProfileRepository professionalProfileRepository;
    private final BusinessMetricsService businessMetricsService;
    private final FamilyMemberService familyMemberService;
    private final PasswordResetService passwordResetService;
    private final com.vinda.vinda.service.EmailVerificationService emailVerificationService;
    private final com.vinda.vinda.service.BranchService branchService;
    private final com.vinda.vinda.service.RoomService roomService;
    private final com.vinda.vinda.repository.ProfessionalRoomAssignmentRepository professionalRoomAssignmentRepository;
    private final com.vinda.vinda.service.LoginAttemptService loginAttemptService;
    private final com.vinda.vinda.service.ConsumerAuthService consumerAuthService;
    private final EmailNotificationService emailNotificationService;

    // ──────────── Password Reset (D8) ────────────

    @PostMapping("/forgot-password")
    @Operation(summary = "Solicitar restablecimiento de contraseña (público)")
    public ResponseEntity<Void> forgotPassword(@Valid @RequestBody PasswordResetRequestDTO dto) {
        passwordResetService.requestReset(dto.getEmail());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/reset-password")
    @Operation(summary = "Restablecer contraseña con token de email")
    public ResponseEntity<Void> resetPassword(@Valid @RequestBody PasswordResetDTO dto) {
        passwordResetService.resetPassword(dto.getToken(), dto.getNewPassword());
        return ResponseEntity.ok().build();
    }

    // ──────────── Email Verification ────────────

    /**
     * 2026-05-16: legacy link-based verify endpoint.
     * Returns 410 Gone with a redirect-friendly message so the frontend (and any old email click)
     * lands on the new code-input screen. Kept temporarily to handle pre-migration emails (TTL 24h).
     * Will be removed ~1-2 months after migration deployment.
     */
    @GetMapping("/verify-email")
    @Operation(summary = "[DEPRECATED 2026-05-16] Verificar email con token (público) — migración a código 6 dígitos")
    @Deprecated
    public ResponseEntity<java.util.Map<String, String>> verifyEmail(@RequestParam(required = false) String token) {
        // 410 Gone is the correct HTTP semantic: "this resource intentionally no longer exists".
        // Frontend's VerifyEmail.jsx handles 410 by showing the 6-box input directly (the user
        // clicked an old link, but the new screen lets them request a fresh code on the spot).
        return ResponseEntity.status(HttpStatus.GONE).body(java.util.Map.of(
                "message", "El enlace de verificación cambió. Pedí un código de 6 dígitos en vinda.app/verify-email.",
                "code", "VERIFY_LINK_DEPRECATED"));
    }

    /**
     * 2026-05-16: new code-based verification endpoint.
     * Replaces the GET /verify-email link flow with a POST that takes email + 6-digit code.
     * The service handles attempts, expiry, and cache eviction.
     */
    @PostMapping("/verify-email-code")
    @Operation(summary = "Verificar email con código de 6 dígitos (público)")
    public ResponseEntity<java.util.Map<String, String>> verifyEmailCode(
            @Valid @RequestBody com.vinda.vinda.model.dto.user.VerifyEmailCodeRequestDTO dto) {
        emailVerificationService.verifyByCode(dto.getEmail(), dto.getCode());
        return ResponseEntity.ok(java.util.Map.of(
                "message", "Email verificado correctamente. Ya podés iniciar sesión."));
    }

    @PostMapping("/resend-verification")
    @Operation(summary = "Reenviar email de verificación (público)")
    public ResponseEntity<java.util.Map<String, Object>> resendVerification(
            @Valid @RequestBody ResendVerificationRequestDTO dto) {
        String email = dto.getEmail();
        boolean sent = true;
        try {
            emailVerificationService.resendVerification(email);
        } catch (com.vinda.vinda.exception.InvalidEntityException e) {
            // Rate-limit, cooldown, or validation error — surface to client (frontend renders message).
            throw e;
        } catch (Exception e) {
            // SMTP failure — log but do not expose 500 to the client
            log.warn("resend-verification SMTP failure for email={}: {}", email, e.getMessage());
            sent = false;
        }
        return ResponseEntity.ok(java.util.Map.of("sent", sent));
    }

    /**
     * 2026-05-16: alias of /resend-verification with a clearer name for the new 6-digit flow.
     * Both endpoints route to the same service method; kept as alias for back-compat with any
     * existing API client (the frontend's authAPI.resendVerification() still points to the old path).
     */
    @PostMapping("/resend-verification-code")
    @Operation(summary = "Reenviar código de verificación (público) — alias de /resend-verification")
    public ResponseEntity<java.util.Map<String, Object>> resendVerificationCode(
            @Valid @RequestBody ResendVerificationRequestDTO dto) {
        return resendVerification(dto);
    }

    // ──────────── Registro ────────────

    /**
     * Endpoint unificado de registro que acepta cualquier tipo de usuario.
     * Usa Strategy Pattern para manejar diferentes tipos de registro.
     * 
     * @param registerDTO DTO con los datos de registro incluyendo el rol
     * @return DTO con la información del usuario y perfil creados
     */
    @Operation(
            summary = "Registro de usuario",
            description = "Registra un nuevo usuario en el sistema. Acepta diferentes roles: CLIENT, PROFESSIONAL, OWNER"
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Usuario registrado exitosamente"),
            @ApiResponse(responseCode = "400", description = "Datos de registro inválidos"),
            @ApiResponse(responseCode = "409", description = "El email ya está registrado")
    })
    @PostMapping("/register")
    public ResponseEntity<RegisterResponseDTO> register(
            @Valid @RequestBody RegisterDTO registerDTO) {
        log.debug("Registro unificado con email: {} y rol: {}",
                PiiMaskUtil.maskEmail(registerDTO.getEmail()), registerDTO.getRole());

        // PENTEST-G11 + REFACTOR_ROLES_PLAN_2026-04-27: server-side allowlist.
        // CWE-639 (Authorization Bypass via User-Controlled Key) + CWE-269 (Improper Privilege Mgmt).
        // Refactor 2026-04-27: el field `role` ahora solo acepta null (consumer puro) o
        // UserRole.PROFESSIONAL (profesional independiente). OWNER/SUPERVISOR son rechazados
        // server-side. La cuenta se crea siempre como AccountRole.USER; el rol intra-empresa
        // se asigna después via UserRoleAssignment (OWNER via /owner/complete-setup,
        // PROFESSIONAL/SUPERVISOR via invitación del OWNER).
        UserRole requestedRole = registerDTO.getRole();
        if (requestedRole != null && requestedRole != UserRole.PROFESSIONAL) {
            log.warn("PENTEST-G11: rejected privilege escalation attempt — email={}, requestedRole={}",
                    PiiMaskUtil.maskEmail(registerDTO.getEmail()), requestedRole);
            throw new com.vinda.vinda.exception.InvalidEntityException("UserAccount",
                    "Tipo de cuenta no válido para este endpoint");
        }

        // XSS-02: Sanitize free-text fields before processing (not password, not email)
        registerDTO.setFullName(InputSanitizer.sanitize(registerDTO.getFullName()));
        if (registerDTO.getBio() != null) {
            registerDTO.setBio(InputSanitizer.sanitize(registerDTO.getBio()));
        }

        // C-phase HR-Strategies (2026-04-27): 1 sola strategy. El flag PROFESSIONAL en RegisterDTO
        // solo decide qué profile entity crear (Client vs Professional), no cambia el AccountRole
        // resultante (siempre USER). La selección la hace UserRegistrationStrategy.createProfile().
        userRegistrationStrategy.validate(registerDTO);

        // Registrar usuario (siempre AccountRole.USER)
        UserAccountResponseDTO userAccountDTO = userRegistrationStrategy.register(registerDTO);

        // Obtener el usuario creado para crear el perfil
        UserAccount userAccount = userAccountService.findById(userAccountDTO.getId());

        // Crear perfil específico (Client o Professional según RegisterDTO.role)
        Long profileId = userRegistrationStrategy.createProfile(userAccount, registerDTO);

        // ── Punto 7: auto-vincular si el email ya fue registrado como familiar ──
        try {
            familyMemberService.checkAndLinkNewAccount(userAccount);
        } catch (Exception e) {
            log.warn("checkAndLinkNewAccount failed silently for user {}: {}", PiiMaskUtil.maskEmail(userAccount.getEmail()), e.getMessage());
        }

        RegisterResponseDTO response = RegisterResponseDTO.builder()
                .userId(userAccountDTO.getId())
                .email(userAccountDTO.getEmail())
                .role(userAccountDTO.getRole())
                .profileId(profileId)
                .createdAt(userAccountDTO.getCreatedAt())
                .build();

        log.info("Usuario registrado exitosamente: userId={}, profileId={}, kind={}",
                userAccountDTO.getId(), profileId,
                requestedRole == UserRole.PROFESSIONAL ? "PROFESSIONAL" : "CONSUMER");

        // Métrica de negocio (kind para distinguir consumer vs profesional independiente).
        businessMetricsService.recordUserRegistration(
                requestedRole == UserRole.PROFESSIONAL ? "PROFESSIONAL" : "USER");

        // ── Email verification ──
        boolean emailSent = true;
        try {
            emailVerificationService.sendVerificationEmail(userAccount);
        } catch (Exception e) {
            // SMTP failed — user is NOT verified yet; front-end will show resend option
            emailSent = false;
            log.warn("Verification email could not be sent for userId={}: {}", userAccount.getId(), e.getMessage());
        }

        response.setEmailSent(emailSent);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /**
     * Login unificado que detecta automáticamente el rol del usuario.
     * Usa AuthenticationFacade para simplificar la lógica (Facade Pattern).
     */
    @Operation(
            summary = "Iniciar sesión",
            description = "Autentica un usuario y retorna tokens JWT (access token y refresh token)"
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Login exitoso"),
            @ApiResponse(responseCode = "401", description = "Credenciales inválidas"),
            @ApiResponse(responseCode = "403", description = "Usuario no autorizado")
    })
    @PostMapping("/login")
    public ResponseEntity<LoginResponseDTO> login(
            @Valid @RequestBody LoginRequestDTO loginDTO) {
        log.debug("Login attempt with email: {}", PiiMaskUtil.maskEmail(loginDTO.getEmail()));

        // N-30: Check lockout BEFORE authenticating
        try {
            loginAttemptService.checkNotLocked(loginDTO.getEmail());
        } catch (org.springframework.web.server.ResponseStatusException lockEx) {
            businessMetricsService.recordUserLoginFailed("ACCOUNT_LOCKED");
            return ResponseEntity.status(lockEx.getStatusCode())
                    .body(LoginResponseDTO.builder()
                            .error(lockEx.getReason())
                            .build());
        }

        try {
            LoginResponseDTO response = authenticationFacade.authenticate(loginDTO);

            // Si hay error en la respuesta, manejarlo
            if (response.getError() != null) {
                if (response.getError().contains("administradores")) {
                    return ResponseEntity.status(HttpStatus.FORBIDDEN).body(response);
                }
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            log.info("Login successful for user: {}", PiiMaskUtil.maskEmail(loginDTO.getEmail()));

            // N-30: Clear failed attempt counter on success
            loginAttemptService.recordSuccess(loginDTO.getEmail());

            // ✅ Registrar métrica de negocio: login exitoso
            businessMetricsService.recordUserLogin(loginDTO.getEmail());

            // ── Punto 7: auto-vincular si el email ya fue registrado como familiar ──
            try {
                UserAccount userAccount = userAccountService.findByEmail(loginDTO.getEmail());
                familyMemberService.checkAndLinkNewAccount(userAccount);
            } catch (Exception e) {
                log.warn("checkAndLinkNewAccount failed silently on login for {}: {}", PiiMaskUtil.maskEmail(loginDTO.getEmail()), e.getMessage());
            }

            return ResponseEntity.ok(response);
        } catch (com.vinda.vinda.exception.InvalidEntityException e) {
            if ("EMAIL_NOT_VERIFIED".equals(e.getMessage())) {
                log.info("Login attempt with unverified email: {}", PiiMaskUtil.maskEmail(loginDTO.getEmail()));
                businessMetricsService.recordUserLoginFailed("EMAIL_NOT_VERIFIED");
                // N-30: EMAIL_NOT_VERIFIED counts as a failed attempt
                loginAttemptService.recordFailure(loginDTO.getEmail());
                // A-01: 401 instead of 403 — all credential failures must be uniform to prevent
                // oracle attacks (attacker could distinguish "email exists + unverified" from
                // "wrong password" via different status codes). Body preserves the error code so
                // Login.jsx can still display the "resend verification" CTA. R-04 / A-01.
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(LoginResponseDTO.builder()
                                .error("EMAIL_NOT_VERIFIED")
                                .build());
            }
            log.warn("Invalid credentials for email: {}", PiiMaskUtil.maskEmail(loginDTO.getEmail()));

            // N-30: Record failed attempt for bad credentials
            loginAttemptService.recordFailure(loginDTO.getEmail());
            businessMetricsService.recordUserLoginFailed("INVALID_CREDENTIALS");

            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(LoginResponseDTO.builder()
                            .error("Email o contraseña incorrectos.")
                            .build());
        } catch (com.vinda.vinda.exception.EntityNotFoundException e) {
            log.warn("User not found for email: {}", PiiMaskUtil.maskEmail(loginDTO.getEmail()));

            // N-30: Record failure even for unknown user (prevents user enumeration via different behavior)
            loginAttemptService.recordFailure(loginDTO.getEmail());
            businessMetricsService.recordUserLoginFailed("USER_NOT_FOUND");

            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(LoginResponseDTO.builder()
                            .error("Email o contraseña incorrectos.")
                            .build());
        } catch (Exception e) {
            log.error("Unexpected error during login for email: {}", PiiMaskUtil.maskEmail(loginDTO.getEmail()), e);

            // ❌ Registrar métrica de login fallido
            businessMetricsService.recordUserLoginFailed("UNEXPECTED_ERROR");

            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(LoginResponseDTO.builder()
                            .error("Error inesperado al iniciar sesión. Por favor, contacta al soporte.")
                            .build());
        }
    }

    @Operation(
            summary = "Refrescar token",
            description = "Obtiene un nuevo access token usando un refresh token válido"
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Token refrescado exitosamente"),
            @ApiResponse(responseCode = "401", description = "Refresh token inválido o expirado")
    })
    @PostMapping("/refresh")
    public ResponseEntity<LoginResponseDTO> refreshToken(
            @Valid @RequestBody RefreshTokenRequestDTO request) {
        log.info("Refresh token request");
        
        try {
            LoginResponseDTO response = authenticationFacade.refreshAccessToken(request.getRefreshToken());
            return ResponseEntity.ok(response);
        } catch (com.vinda.vinda.exception.InvalidEntityException e) {
            log.warn("Invalid refresh token or administrator refresh: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        } catch (com.vinda.vinda.exception.EntityNotFoundException e) {
            log.warn("Entity not found during refresh: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        } catch (Exception e) {
            log.error("Error refreshing token", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @Valid @RequestBody RefreshTokenRequestDTO request,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        log.info("Logout request");
        
        // Revoke refresh token
        refreshTokenService.revokeToken(request.getRefreshToken());
        
        // Blacklist access token if present
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            String accessToken = authHeader.substring(7);
            try {
                long expirationTime = jwtService.getExpirationTimeMillis(accessToken);
                tokenBlacklistService.blacklistToken(accessToken, expirationTime);
                log.debug("Access token blacklisted during logout");
            } catch (Exception e) {
                log.warn("Could not blacklist access token during logout: {}", e.getMessage());
            }
        }
        
        return ResponseEntity.ok().build();
    }

    /**
     * Registra un nuevo dueño de empresa.
     * Crea UserAccount con rol OWNER y marca email como verificado automáticamente.
     * 
     * Flujo:
     * 1. Crea UserAccount con rol OWNER
     * 2. Marca email como verificado (sistema simplificado)
     * 3. Crea ClientProfile (todos pueden ser clientes)
     * 4. Retorna respuesta con userId y emailVerified = true
     * 
     * @param registerDTO DTO con datos de registro del dueño
     * @return DTO con información del usuario creado
     */
    @PostMapping("/register-owner")
    public ResponseEntity<OwnerRegisterResponseDTO> registerOwner(
            @Valid @RequestBody OwnerRegisterDTO registerDTO) {
        log.info("Registering owner with email: {}", PiiMaskUtil.maskEmail(registerDTO.getEmail()));

        try {
            // 1. Crear UserAccount con rol OWNER
            UserAccountResponseDTO userAccountDTO = userAccountService.registerOwner(
                    registerDTO.getEmail(),
                    registerDTO.getPassword(),
                    registerDTO.getFullName(),
                    registerDTO.getPhone()
            );

            // 2. Obtener el usuario creado
            UserAccount userAccount = userAccountService.findById(userAccountDTO.getId());

            // Ley 25.326 Art 5.2: persist explicit consent with server-side timestamp (OR-07)
            // Validated by @Valid above (@NotNull @Min(1)); null/0 cases already rejected
            LocalDateTime consentAt = TimezoneUtils.nowDateTimeFallback();
            userAccount.setAcceptedTosVersion(registerDTO.getAcceptedTosVersion());
            userAccount.setAcceptedTosAt(consentAt);
            userAccount.setAcceptedPrivacyVersion(registerDTO.getAcceptedPrivacyVersion());
            userAccount.setAcceptedPrivacyAt(consentAt);
            userAccount = userAccountRepository.save(userAccount);

            // 3. Crear ClientProfile via service (todos pueden ser clientes)
            com.vinda.vinda.model.entity.ClientProfile clientProfile =
                    clientProfileService.create(userAccount, registerDTO.getFullName(), registerDTO.getPhone(), null);

            log.info("Owner registered successfully: userId={}, emailVerified={}, clientProfileId={}",
                    userAccount.getId(), userAccount.getEmailVerified(), clientProfile.getId());

            // ── Email verification ──
            boolean emailSent = true;
            try {
                emailVerificationService.sendVerificationEmail(userAccount);
            } catch (Exception e) {
                emailSent = false;
                log.warn("Verification email could not be sent for owner userId={}: {}", userAccount.getId(), e.getMessage());
            }

            OwnerRegisterResponseDTO response = OwnerRegisterResponseDTO.builder()
                    .userId(userAccount.getId())
                    .email(userAccount.getEmail())
                    .emailVerified(userAccount.getEmailVerified())
                    .emailSent(emailSent)
                    .message("Dueño registrado exitosamente. Verificá tu email para activar tu cuenta.")
                    .build();

            return ResponseEntity.status(HttpStatus.CREATED).body(response);
        } catch (com.vinda.vinda.exception.InvalidEntityException e) {
            log.warn("Registration failed: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(OwnerRegisterResponseDTO.builder()
                            .message("Error al registrar: " + e.getMessage())
                            .build());
        } catch (Exception e) {
            log.error("Unexpected error during owner registration", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(OwnerRegisterResponseDTO.builder()
                            .message("Error inesperado al registrar. Por favor, intenta nuevamente.")
                            .build());
        }
    }

    /**
     * Valida si un nombre de empresa está disponible.
     * Requiere autenticación.
     * 
     * @param companyName Nombre de la empresa a validar
     * @return true si está disponible, false si ya existe
     */
    @GetMapping("/owner/validate-company-name")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<java.util.Map<String, Object>> validateCompanyName(
            @RequestParam String companyName) {
        log.info("Validating company name: {}", companyName);
        
        try {
            // Verificar que el usuario esté autenticado
            Long userId = securityUtils.getCurrentUserId();
            if (userId == null) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(java.util.Map.of("error", "No authenticated user"));
            }
            
            // Verificar si el nombre ya existe
            boolean exists = companyService.existsByName(companyName);
            
            java.util.Map<String, Object> response = new java.util.HashMap<>();
            response.put("available", !exists);
            response.put("companyName", companyName);
            
            if (exists) {
                response.put("message", "Ya existe una empresa con el nombre '" + companyName + "'. Por favor, elige otro nombre.");
            }
            
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            log.error("Error validating company name: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(java.util.Map.of("error", "Error al validar el nombre de la empresa"));
        }
    }

    /**
     * Completa la configuración de la empresa después del registro del dueño.
     * 
     * Flujo:
     * 1. Obtener UserAccount del token JWT
     * 2. Validar que el email esté verificado
     * 3. Validar configuración
     * 4. Crear Company con preset
     * 5. Crear UserRoleAssignment (OWNER en la empresa)
     * 6. Si ownerIsProfessional: true, crear ProfessionalProfile y ProfessionalCompanyAssignment
     * 7. Retornar respuesta con companyId y preset
     * 
     * @param companyName Nombre de la empresa
     * @param configDTO DTO con las respuestas del cuestionario
     * @return DTO con información de la empresa creada
     */
    @PostMapping("/owner/complete-setup")
    // BUG-1 fix (2026-05-30): InvalidEntityException and EntityNotFoundException are business
    // validation errors thrown BEFORE any DB write (steps 1-4b: userId lookup, role check,
    // email-verified check, duplicate-company check). Without noRollbackFor, Spring marks the
    // transaction rollback-only on those exceptions → UnexpectedRollbackException → 500 instead
    // of 400. noRollbackFor is safe here because those exceptions are thrown before step 5
    // (createCompanyWithConfiguration), which is the first DB write.
    @Transactional(rollbackFor = Exception.class,
            noRollbackFor = {com.vinda.vinda.exception.InvalidEntityException.class,
                             com.vinda.vinda.exception.EntityNotFoundException.class})
    public ResponseEntity<CompanyRegisterResponseDTO> completeCompanySetup(
            @RequestParam String companyName,
            // planSelected: wizard step 6 sends chosen plan (Fase F 2026-04-19); defaults to ESENCIAL
            @RequestParam(required = false, defaultValue = "ESENCIAL") String planSelected,
            // paymentMethodToken: reserved for Fase G (MP card capture); ignored until then
            @RequestParam(required = false) String paymentMethodToken,
            @Valid @RequestBody CompanyConfigurationDTO configDTO) {
        log.info("Completing company setup for company name: {}, planSelected: {}", companyName, planSelected);

        try {
            // 1. Obtener UserAccount del token JWT
            Long userId = securityUtils.getCurrentUserId();
            if (userId == null) {
                throw new com.vinda.vinda.exception.EntityNotFoundException(
                        "No authenticated user found");
            }

            UserAccount userAccount = userAccountService.findById(userId);

            // 2. Validar que sea AccountRole.USER (refactor 2026-04-27: post-refactor todos los
            // usuarios reales son USER; ADMIN no debería crear empresas vía este flujo).
            if (userAccount.getRole() != com.vinda.vinda.model.enums.AccountRole.USER) {
                throw new com.vinda.vinda.exception.InvalidEntityException("UserAccount",
                        "Solo usuarios USER pueden completar la configuración de empresa");
            }

            // 3. Email must be verified before company setup.
            // Structural invariant: all active login paths (password, Google OAuth) require
            // emailVerified=true before issuing a JWT. This check is the endpoint-level
            // defense-in-depth — it catches any future login path that forgets the gate.
            // DO NOT replace with silent auto-verify: that pattern is a latent attack surface —
            // any future OAuth provider that maps email_verified=false would bypass email
            // confirmation entirely. Dev bypass: vinda.email.auto-verify.enabled=true in
            // UnifiedRegisterServiceImpl (already covers the case before this point is reached).
            if (!userAccountService.isEmailVerified(userId)) {
                log.warn("[complete-setup] emailVerified=false for userId={} — rejecting. " +
                        "Possible cause: new login path without emailVerified gate. " +
                        "In dev: enable vinda.email.auto-verify.enabled=true",
                        userId);
                throw new com.vinda.vinda.exception.InvalidEntityException("UserAccount",
                        "Debés verificar tu email antes de configurar tu empresa. " +
                        "Revisá tu correo o solicitá un nuevo link de verificación.");
            }
            
            // 4. El usuario ya es CLIENT (no necesita cambio de rol)
            // El rol de OWNER se asignará mediante UserRoleAssignment cuando se cree la empresa

            // 4b. Verificar si el usuario ya tiene una empresa (evitar 500 por constraint de DB)
            List<Company> existingCompanies = companyService.findByOwner(userAccount);
            if (!existingCompanies.isEmpty()) {
                log.warn("User {} already owns {} company/companies — rejecting duplicate setup",
                        PiiMaskUtil.maskEmail(userAccount.getEmail()), existingCompanies.size());
                throw new com.vinda.vinda.exception.InvalidEntityException("Company",
                        "El usuario ya tiene una empresa configurada. No se puede crear una segunda empresa.");
            }

            // 5. Validar y crear empresa con configuración
            Company company = companyConfigurationService.createCompanyWithConfiguration(
                    userAccount,
                    companyName,
                    configDTO
            );

            // 5.1. Iniciar trial D3 2026-04-19: 30d desde creación, status=TRIAL.
            // Day 31 TrialExpiryScheduler flips status → SUSPENDED si no hay pago.
            // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
            LocalDateTime now = TimezoneUtils.nowDateTimeFallback();
            // PENTEST-B01 (2026-04-21): planSelected is IGNORED here — client-controlled plan
            // selection at registration was CWE-639 (self-assign premium plan during trial).
            // All new companies start on ESENCIAL; upgrades go through /api/owner/billing/change-plan
            // with payment verification. We still log the client-sent value for analytics/audit.
            if (planSelected != null && !planSelected.equalsIgnoreCase("ESENCIAL")) {
                log.warn("PENTEST-B01: planSelected='{}' received at complete-setup — IGNORED, " +
                        "forcing ESENCIAL. Plan upgrades require /api/owner/billing/change-plan.",
                        planSelected);
            }
            company.setSubscriptionPlan(SubscriptionPlan.ESENCIAL);
            company.setSubscriptionStatus(com.vinda.vinda.model.enums.SubscriptionStatus.TRIAL);
            company.setSubscriptionStartedAt(now);
            company.setTrialEndsAt(now.plusDays(30));
            company = companyService.save(company);

            // 6. Crear UserRoleAssignment (OWNER en la empresa)
            userRoleAssignmentService.create(userAccount, company, UserRole.OWNER);

            // 7. Si ownerIsProfessional: true, usar o crear ProfessionalProfile y ProfessionalCompanyAssignment
            if (Boolean.TRUE.equals(configDTO.getOwnerIsProfessional())) {
                log.debug("Owner is also a professional, checking for existing ProfessionalProfile");

                ProfessionalProfile professionalProfile;

                // Usar el repositorio directamente (retorna Optional sin lanzar excepción).
                // Llamar al servicio aquí provocaba EntityNotFoundException dentro de
                // @Transactional, lo que marcaba la transacción externa como rollback-only
                // aunque el catch la capturara.
                java.util.Optional<ProfessionalProfile> existingProfileOpt =
                        professionalProfileRepository.findByUserAccount(userAccount);

                // Slot minutes configurado en el wizard, con fallback a 45 min
                int slotMinutes = (configDTO.getDefaultSlotMinutes() != null && configDTO.getDefaultSlotMinutes() > 0)
                        ? configDTO.getDefaultSlotMinutes() : 45;

                if (existingProfileOpt.isPresent()) {
                    professionalProfile = existingProfileOpt.get();
                    log.info("Found existing ProfessionalProfile for user id: {}", userId);
                    professionalProfile.setIsIndependent(false);
                    professionalProfile.setDefaultSlotMinutes(slotMinutes);
                    professionalProfile = professionalProfileService.update(professionalProfile);
                } else {
                    log.info("No existing ProfessionalProfile found, creating new one");

                    // Obtener datos del ClientProfile sin lanzar excepción
                    String fullName = userAccount.getEmail(); // Fallback
                    String phone = null;

                    java.util.Optional<ClientProfile> existingClientOpt =
                            clientProfileService.findByUserAccountOptional(userAccount);
                    if (existingClientOpt.isPresent()) {
                        ClientProfile clientProfile = existingClientOpt.get();
                        fullName = clientProfile.getFullName();
                        phone = clientProfile.getPhone();
                    } else {
                        log.warn("No ClientProfile found for user {}, using email as name", userId);
                    }

                    professionalProfile = professionalProfileService.create(
                            userAccount,
                            fullName,
                            phone,
                            null,
                            slotMinutes,
                            "America/Argentina/Buenos_Aires"
                    );
                    professionalProfile.setIsIndependent(false);
                    professionalProfile = professionalProfileService.update(professionalProfile);
                }

                // Crear o verificar ProfessionalCompanyAssignment
                java.util.Optional<ProfessionalCompanyAssignment> existingAssignment = 
                    professionalCompanyAssignmentService.findByProfessionalAndCompany(professionalProfile, company);
                
                if (existingAssignment.isEmpty() || !Boolean.TRUE.equals(existingAssignment.get().getIsActive())) {
                    professionalCompanyAssignmentService.create(
                            professionalProfile,
                            company,
                            null, // branch (puede asignarse después)
                            UserRole.PROFESSIONAL
                    );
                    log.info("ProfessionalCompanyAssignment created for owner id: {}", userId);
                } else {
                    log.info("ProfessionalCompanyAssignment already exists for owner id: {}", userId);
                }
                // Si la empresa es "solo horarios de trabajo", el owner queda como scheduleOnly
                if (Boolean.TRUE.equals(configDTO.getScheduleOnlyCompany())) {
                    employeeScheduleService.setScheduleOnly(professionalProfile.getId(), company.getId(), true);
                    log.info("Owner-professional set to scheduleOnly for company id: {}", company.getId());
                }

                // [BUG-001 FIX]: Si la empresa tiene exactamente 1 sala, asignar
                // al profesional-owner automáticamente para que la búsqueda lo detecte como INDEPENDENT.
                try {
                    List<Branch> activeBranches = branchService.findActiveByCompany(company);
                    if (activeBranches.size() == 1) {
                        List<Room> activeRooms = roomService.findActiveByBranch(activeBranches.get(0));
                        if (activeRooms.size() == 1) {
                            Room defaultRoom = activeRooms.get(0);
                            boolean alreadyAssigned = professionalRoomAssignmentRepository
                                    .existsByProfessionalAndRoomAndIsActiveTrue(professionalProfile, defaultRoom);
                            if (!alreadyAssigned) {
                                ProfessionalRoomAssignment pra = ProfessionalRoomAssignment.builder()
                                        .professional(professionalProfile)
                                        .room(defaultRoom)
                                        .weekday(null)
                                        .startTime(null)
                                        .endTime(null)
                                        .isActive(true)
                                        .status(com.vinda.vinda.model.enums.AssignmentStatus.ACCEPTED)
                                        .assignedBy(userAccount)
                                        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
                                        .acceptedAt(TimezoneUtils.nowDateTimeFallback())
                                        .build();
                                professionalRoomAssignmentRepository.save(pra);
                                log.info("Auto-created PRA for owner-professional {} in room {} (BUG-001 fix)",
                                        professionalProfile.getId(), defaultRoom.getId());
                            }
                        }
                    }
                } catch (Exception e) {
                    log.warn("Could not auto-create PRA during setup: {}", e.getMessage());
                }

                // UserRoleAssignment PROFESSIONAL ya fue creado internamente por
                // professionalCompanyAssignmentService.create(). Crearlo de nuevo aquí
                // lanzaría InvalidEntityException y envenenarí­a la transacción externa.
            }

            log.info("Company setup completed successfully: companyId={}, ownerId={}",
                    company.getId(), userId);

            // ✅ FIXED: Crear servicio por defecto automáticamente (IDEMPOTENTE)
            // Esto permite que los turnos sean reservables aunque el owner no haya creado servicios manualmente
            log.info("[INFO] [AuthController] Creating default service for company: {}", company.getId());
            try {
                // ✅ FIX: Check idempotente - solo crear si NO existe "Consulta General"
                List<com.vinda.vinda.model.entity.Service> existingServices = 
                    serviceService.getAllServices(company);
                
                boolean consultaGeneralExists = existingServices.stream()
                    .anyMatch(s -> "Consulta General".equals(s.getName()));
                
                if (consultaGeneralExists) {
                    log.info("[INFO] [AuthController] 'Consulta General' already exists for company {}, skipping creation",
                            company.getId());
                } else {
                    // Derivar maxCapacity desde clientsPerAppointment:
                    // ONE      → 1 (individual estándar)
                    // MULTIPLE → 10 (grupal; el owner puede ajustarlo por servicio)
                    // BOTH     → 10 (puede ser individual o grupal — se configura por servicio)
                    // NONE     → 1  (uso interno/espacio; sin clientes externos pero necesita valor válido)
                    int defaultCapacity = switch (configDTO.getClientsPerAppointment()) {
                        case MULTIPLE, BOTH -> 10;
                        default -> 1;
                    };

                    int serviceDuration = (configDTO.getDefaultSlotMinutes() != null && configDTO.getDefaultSlotMinutes() > 0)
                            ? configDTO.getDefaultSlotMinutes() : 60;
                    log.debug("[INFO] [AuthController] Calling serviceService.createService with params: companyId={}, name='Consulta General', duration={}, capacity={} (clientsPerAppointment={})",
                            company.getId(), serviceDuration, defaultCapacity, configDTO.getClientsPerAppointment());

                    // Servicio por defecto con precio placeholder ARS $1.
                    // El owner debe configurar el precio real desde el panel de administración.
                    // Se requiere al menos un precio para que MercadoPago pueda generar preferencias (Q8=B, 2026-05-10).
                    com.vinda.vinda.model.dto.service.ServicePriceRequestDTO defaultPrice =
                            com.vinda.vinda.model.dto.service.ServicePriceRequestDTO.builder()
                                    .currency("ARS")
                                    .amount(java.math.BigDecimal.ONE)
                                    .active(true)
                                    .build();
                    com.vinda.vinda.model.entity.Service defaultService = serviceService.createService(
                            company,
                            "Consulta General",
                            "Servicio por defecto - Puede ser editado o eliminado",
                            serviceDuration,
                            defaultCapacity,
                            java.util.List.of(defaultPrice),
                            false
                    );
                    
                    log.debug("[INFO] [AuthController] Service created, checking isActive...");
                    
                    // ✅ CAUSA #12: Verificación inmediata después de crear
                    Boolean isActiveAfterCreation = defaultService.getIsActive();
                    log.info("[OK] [AuthController] Default service created with id: {} for company {} - isActive: {}",
                            defaultService.getId(), company.getId(), isActiveAfterCreation);
                    
                    // ✅ CAUSA #13: Validación crítica - si está inactivo, es un error grave
                    if (!Boolean.TRUE.equals(isActiveAfterCreation)) {
                        log.error("[ERROR] [AuthController] CRITICAL ERROR: Default service {} was created as INACTIVE! isActive={}",
                                defaultService.getId(), isActiveAfterCreation);
                        // Intentar corregir inmediatamente
                        serviceService.activateService(defaultService.getId());
                        log.warn("[WARN] [AuthController] Attempted to activate service {} manually", defaultService.getId());
                    }
                }
            } catch (IllegalArgumentException e) {
                // ✅ FIX: Capturar IllegalArgumentException específicamente (validación, etc.)
                // Con el check idempotente, esto NO debería ocurrir más por duplicados
                log.error("[ERROR] [AuthController] Validation error creating default service for company {}: {}",
                        company.getId(), e.getMessage(), e);
            } catch (Exception e) {
                // ✅ CAUSA #14: Log detallado del error
                log.error("[ERROR] [AuthController] Failed to create default service for company {}: {} - Exception type: {}",
                        company.getId(), e.getMessage(), e.getClass().getName(), e);
                // No fallar el setup si falla la creación del servicio por defecto
                // El owner puede crearlo manualmente después
            }

            // Refactor 2026-04-27: AccountRole.role NO se cambia. El usuario sigue siendo USER
            // globalmente; el rol OWNER intra-empresa vive en UserRoleAssignment (creado en paso 6).
            // El JWT nuevo lleva el claim companies[] con {companyId, role=OWNER}.
            // Clear intended-plan now that the OWNER funnel is complete — prevents future
            // logins from re-redirecting to /owner/checkout.
            userAccount.setIntendedPlan(null);
            userAccount.setIntendedPlanChosenAt(null);
            userAccount = userAccountRepository.save(userAccount);
            log.info("Owner setup completed for user id: {} — UserRoleAssignment(OWNER) created for company id: {}",
                    userAccount.getId(), company.getId());

            // Emitir nuevo JWT con accountRole + companies[] (refactor 2026-04-27 Fase 4).
            // Para OWNER el profileId convencional es el userId.
            java.util.List<com.vinda.vinda.model.entity.UserRoleAssignment> userAssignments =
                    userRoleAssignmentService.findActiveByUserAccount(userAccount);
            java.util.List<com.vinda.vinda.model.dto.security.CompanyRoleEntry> companies =
                    userAssignments.stream()
                            .map(a -> new com.vinda.vinda.model.dto.security.CompanyRoleEntry(
                                    a.getCompany().getId(), a.getRole().name()))
                            .toList();
            String newToken = jwtService.generateToken(
                    userAccount.getId(),
                    userAccount.getEmail(),
                    userAccount.getRole(),
                    companies,
                    userAccount.getId()
            );

            // Owner welcome email — Q5=B (2026-05-09): only if email verified.
            // Defense-in-depth (R-46): wizard upstream blocks company creation without verified email;
            // this guard confirms the invariant. CEO 2026-05-09: "técnicamente A y B son lo mismo".
            // Non-blocking: @Async in sendOwnerWelcome — company creation never fails due to email.
            if (userAccount.hasVerifiedEmail()) {
                String ownerFullName = null;
                try {
                    java.util.Optional<ClientProfile> cp =
                            clientProfileService.findByUserAccountOptional(userAccount);
                    if (cp.isPresent()) {
                        ownerFullName = cp.get().getFullName();
                    }
                } catch (Exception ignored) { /* name is optional; proceed without it */ }

                emailNotificationService.sendOwnerWelcome(
                        userAccount.getEmail(),
                        ownerFullName,
                        company.getName(),
                        // R-46: display name derived from saved plan post-persist — source of truth is the
                        // DB record, not the wizard param (PENTEST-B01: client-sent planSelected is validated
                        // but the persisted Company.subscriptionPlan is always authoritative).
                        planNameDisplay(company.getSubscriptionPlan()),
                        company.getId(),
                        Boolean.TRUE.equals(configDTO.getOwnerIsProfessional())
                );
            } else {
                log.warn("[OwnerWelcome] Email not verified for owner {} — welcome email skipped (R-46)",
                        PiiMaskUtil.maskEmail(userAccount.getEmail()));
            }

            // Billing fields added (Fase B 2026-04-19): SetupComplete.jsx needs plan + trialEndsAt
            // for the trial countdown and payment method card without an extra /billing/status call.
            CompanyRegisterResponseDTO response = CompanyRegisterResponseDTO.builder()
                    .companyId(company.getId())
                    .ownerId(userAccount.getId())
                    .companyName(company.getName())
                    .configurationPreset(company.getConfigurationPreset())
                    .newToken(newToken)
                    .subscriptionPlan(company.getSubscriptionPlan())
                    .trialEndsAt(company.getTrialEndsAt())
                    .paymentMethodBrand(company.getPaymentMethodBrand())
                    .paymentMethodLastFour(company.getPaymentMethodLastFour())
                    .build();

            return ResponseEntity.status(HttpStatus.CREATED).body(response);
        } catch (com.vinda.vinda.exception.InvalidEntityException e) {
            log.warn("Company setup failed: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(CompanyRegisterResponseDTO.builder()
                            .build());
        } catch (com.vinda.vinda.exception.EntityNotFoundException e) {
            log.warn("Company setup failed: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(CompanyRegisterResponseDTO.builder()
                            .build());
        } catch (Exception e) {
            log.error("Unexpected error during company setup: {}", e.getMessage(), e);
            e.printStackTrace(); // Para debugging
            // Devolver mensaje de error más descriptivo
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(CompanyRegisterResponseDTO.builder()
                            .build());
        }
    }

    /**
     * Verifica si un owner tiene empresa configurada.
     * 
     * @return true si tiene empresa, false si no
     */
    @GetMapping("/owner/check-setup")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<java.util.Map<String, Object>> checkOwnerSetup() {
        log.info("Checking owner setup status");
        
        try {
            Long userId = securityUtils.getCurrentUserId();
            if (userId == null) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(java.util.Map.of("hasCompany", false, "error", "No authenticated user"));
            }

            UserAccount userAccount = userAccountService.findById(userId);
            
            // Verificar si el usuario tiene rol de OWNER en alguna empresa mediante UserRoleAssignment
            java.util.List<UserRoleAssignment> ownerAssignments = userRoleAssignmentService
                    .findByUserAccountAndRole(userAccount, UserRole.OWNER);
            
            // Filtrar solo las asignaciones activas
            ownerAssignments = ownerAssignments.stream()
                    .filter(assignment -> Boolean.TRUE.equals(assignment.getIsActive()))
                    .collect(java.util.stream.Collectors.toList());
            
            boolean hasCompany = !ownerAssignments.isEmpty();
            
            // Obtener la primera empresa donde es owner (si existe)
            Company firstCompany = null;
            if (hasCompany && !ownerAssignments.isEmpty()) {
                firstCompany = ownerAssignments.get(0).getCompany();
            }
            
            java.util.Map<String, Object> response = new java.util.HashMap<>();
            response.put("hasCompany", hasCompany);
            if (hasCompany && firstCompany != null) {
                response.put("companyId", firstCompany.getId());
                response.put("companyName", firstCompany.getName());
            }
            
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            log.error("Error checking owner setup: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(java.util.Map.of("hasCompany", false, "error", "Error al verificar configuración"));
        }
    }

    /**
     * Verifica si un profesional tiene empresa configurada.
     * 
     * @return true si tiene empresa, false si no
     */
    @GetMapping("/professional/check-setup")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<java.util.Map<String, Object>> checkProfessionalSetup() {
        log.info("Checking professional setup status");
        
        try {
            Long userId = securityUtils.getCurrentUserId();
            if (userId == null) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(java.util.Map.of("hasCompany", false, "error", "No authenticated user"));
            }

            UserAccount userAccount = userAccountService.findById(userId);
            
            // Verificar si el usuario tiene rol de PROFESSIONAL en alguna empresa mediante UserRoleAssignment
            java.util.List<UserRoleAssignment> professionalAssignments = userRoleAssignmentService
                    .findByUserAccountAndRole(userAccount, UserRole.PROFESSIONAL);
            
            // Filtrar solo las asignaciones activas
            professionalAssignments = professionalAssignments.stream()
                    .filter(assignment -> Boolean.TRUE.equals(assignment.getIsActive()))
                    .collect(java.util.stream.Collectors.toList());
            
            boolean hasCompany = !professionalAssignments.isEmpty();
            
            // Obtener la primera empresa donde es profesional (si existe)
            Company firstCompany = null;
            if (hasCompany && !professionalAssignments.isEmpty()) {
                firstCompany = professionalAssignments.get(0).getCompany();
            }
            
            java.util.Map<String, Object> response = new java.util.HashMap<>();
            response.put("hasCompany", hasCompany);
            if (hasCompany && firstCompany != null) {
                response.put("companyId", firstCompany.getId());
                response.put("companyName", firstCompany.getName());
            }
            
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            log.error("Error checking professional setup: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(java.util.Map.of("hasCompany", false, "error", "Error al verificar configuración"));
        }
    }

    /**
     * Obtiene todos los roles del usuario en empresas.
     * Devuelve información sobre en qué empresas tiene roles y qué roles tiene.
     * 
     * @return Lista de roles del usuario en empresas
     */
    @GetMapping("/user/roles")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<java.util.Map<String, Object>> getUserRoles() {
        log.info("Getting user roles");
        
        try {
            Long userId = securityUtils.getCurrentUserId();
            if (userId == null) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(java.util.Map.of("error", "No authenticated user"));
            }

            UserAccount userAccount;
            try {
                userAccount = userAccountService.findById(userId);
            } catch (com.vinda.vinda.exception.EntityNotFoundException e) {
                log.warn("UserAccount not found for userId: {} - token may be invalid", userId);
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(java.util.Map.of("error", "Usuario no encontrado. Por favor, inicia sesión nuevamente."));
            }
            
            // Obtener todas las asignaciones activas del usuario
            java.util.List<UserRoleAssignment> assignments = userRoleAssignmentService
                    .findActiveByUserAccount(userAccount);
            
            // Agrupar por rol
            java.util.Map<UserRole, java.util.List<java.util.Map<String, Object>>> rolesByType = new java.util.HashMap<>();
            boolean isOwner = false;
            boolean isProfessional = false;
            boolean isSupervisor = false;
            
            for (UserRoleAssignment assignment : assignments) {
                UserRole role = assignment.getRole();
                Company company = assignment.getCompany();
                
                java.util.Map<String, Object> companyInfo = new java.util.HashMap<>();
                companyInfo.put("companyId", company.getId());
                companyInfo.put("companyName", company.getName());
                companyInfo.put("scheduleOnly", resolveScheduleOnlyForRoles(userAccount, company, role));
                
                rolesByType.computeIfAbsent(role, k -> new java.util.ArrayList<>()).add(companyInfo);
                
                if (role == UserRole.OWNER) {
                    isOwner = true;
                } else if (role == UserRole.PROFESSIONAL) {
                    isProfessional = true;
                } else if (role == UserRole.SUPERVISOR) {
                    isSupervisor = true;
                }
            }
            
            java.util.Map<String, Object> response = new java.util.HashMap<>();
            response.put("isOwner", isOwner);
            response.put("isProfessional", isProfessional);
            response.put("isSupervisor", isSupervisor);
            response.put("roles", rolesByType);
            response.put("companies", assignments.stream()
                    .map(a -> {
                        java.util.Map<String, Object> companyInfo = new java.util.HashMap<>();
                        companyInfo.put("companyId", a.getCompany().getId());
                        companyInfo.put("companyName", a.getCompany().getName());
                        companyInfo.put("role", a.getRole().name());
                        companyInfo.put("scheduleOnly", resolveScheduleOnlyForRoles(
                                userAccount, a.getCompany(), a.getRole()));
                        return companyInfo;
                    })
                    .collect(java.util.stream.Collectors.toList()));
            
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            log.error("Error getting user roles: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(java.util.Map.of("error", "Error al obtener roles del usuario"));
        }
    }

    /**
     * §32 — Indica si el profesional está en modo "solo horarios" en esa empresa.
     */
    private boolean resolveScheduleOnlyForRoles(UserAccount user, Company company, UserRole role) {
        if (role != UserRole.PROFESSIONAL) {
            return false;
        }
        try {
            ProfessionalProfile prof = professionalProfileService.findByUserAccount(user);
            return professionalCompanyAssignmentService
                    .findByProfessionalAndCompany(prof, company)
                    .map(a -> Boolean.TRUE.equals(a.getScheduleOnly()))
                    .orElse(false);
        } catch (com.vinda.vinda.exception.EntityNotFoundException ex) {
            return false;
        }
    }

    // ──────────── Google OAuth (Phase 1 — CLIENT only) ────────────

    /**
     * Authenticates or registers a CLIENT via Google OAuth.
     *
     * Flow:
     * 1. Verify Google ID token server-side (never trust frontend email)
     * 2. Find by googleId → login
     * 3. Find by email → merge existing account → login
     * 4. Not found → create new CLIENT account → login
     *
     * Returns the same LoginResponseDTO as /api/auth/login.
     * Phase 1: CLIENT role only. OWNER/PROFESSIONAL flows are a separate phase.
     */
    @Operation(
            summary = "Iniciar sesión con Google (CLIENT)",
            description = "Autentica o registra un cliente usando Google OAuth. " +
                          "Verifica el ID token en los servidores de Google. " +
                          "Si el email ya existe, vincula la cuenta (merge). " +
                          "Devuelve el mismo LoginResponseDTO que /api/auth/login."
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Autenticación exitosa"),
            @ApiResponse(responseCode = "400", description = "Token inválido o faltante"),
            @ApiResponse(responseCode = "401", description = "Token de Google inválido o expirado")
    })
    @PostMapping("/google")
    public ResponseEntity<LoginResponseDTO> googleAuth(
            @Valid @RequestBody GoogleAuthRequestDTO request) {
        log.info("Google OAuth authentication request received");
        try {
            LoginResponseDTO response = googleAuthFacade.authenticateOrRegister(request.getIdToken());
            businessMetricsService.recordUserLogin("google_oauth");
            return ResponseEntity.ok(response);
        } catch (com.vinda.vinda.exception.InvalidEntityException e) {
            log.warn("Google OAuth failed: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(LoginResponseDTO.builder()
                            .error(e.getMessage())
                            .build());
        } catch (Exception e) {
            log.error("Unexpected error during Google OAuth", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(LoginResponseDTO.builder()
                            .error("Error inesperado al autenticar con Google.")
                            .build());
        }
    }

    // ──────────── Consumer Phone Auth (D-SEC-5, Bloque D 2026-04-19) ──────────

    /**
     * C.6: Inicia registro de consumer con envío de OTP.
     *
     * D-SEC-5: validación E.164 + OTP envío via WA template.
     * MF-1: rate-limited a 3 intentos por teléfono por hora (per-phone, not per-IP).
     *
     * @param dto email, phone (E.164), fullName
     * @return canal de envío OTP ("WHATSAPP" | "SMS_FALLBACK")
     */
    @Operation(
            summary = "Registro de consumer vía phone + OTP",
            description = "Crea cuenta de consumer y envía código OTP al teléfono. " +
                          "Validación E.164 server-side. Rate limit: 3 OTP/phone/hora."
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "OTP enviado correctamente"),
            @ApiResponse(responseCode = "400", description = "Teléfono inválido o datos incorrectos"),
            @ApiResponse(responseCode = "409", description = "Teléfono o email ya registrado"),
            @ApiResponse(responseCode = "429", description = "Rate limit excedido — máx 3 OTP/hora")
    })
    @PostMapping("/consumer-register")
    public ResponseEntity<com.vinda.vinda.model.dto.consumer.ConsumerRegisterStartDTO> consumerRegister(
            @Valid @RequestBody com.vinda.vinda.model.dto.consumer.ConsumerRegisterDTO dto) {
        log.info("[Auth] Consumer registration request for phone ending in {}",
                maskPhoneForLog(dto.getPhone()));
        try {
            com.vinda.vinda.model.dto.consumer.ConsumerRegisterStartDTO response =
                    consumerAuthService.registerConsumer(dto);
            return ResponseEntity.ok(response);
        } catch (com.vinda.vinda.exception.InvalidEntityException e) {
            log.warn("[Auth] Consumer registration failed: {}", e.getMessage());
            // BP-09: Never return 409 (CONFLICT) for duplicate phone/email — that response code
            // itself leaks existence. Only distinguish rate-limit (429) from validation (400).
            // Duplicate paths now handled in service layer returning generic 200 response.
            HttpStatus status = e.getMessage().contains("límite")
                    ? HttpStatus.TOO_MANY_REQUESTS
                    : HttpStatus.BAD_REQUEST;
            return ResponseEntity.status(status)
                    .body(com.vinda.vinda.model.dto.consumer.ConsumerRegisterStartDTO.builder()
                            .otpSentChannel("ERROR")
                            .expiresInSeconds(0)
                            .build());
        } catch (Exception e) {
            log.error("[Auth] Unexpected error during consumer registration", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(com.vinda.vinda.model.dto.consumer.ConsumerRegisterStartDTO.builder()
                            .otpSentChannel("ERROR")
                            .expiresInSeconds(0)
                            .build());
        }
    }

    /**
     * C.7: Verifica OTP y emite JWT.
     *
     * D-SEC-5: verifica código OTP contra phoneVerificationCode + expiry.
     * Setea phoneVerified=true, emite JWT + refresh token.
     *
     * @param dto phone (E.164), otpCode (6 dígitos)
     * @return JWT + refresh token (igual formato que /login)
     */
    @Operation(
            summary = "Verificar OTP de consumer",
            description = "Verifica el código OTP y emite JWT. " +
                          "El código expira en 10 minutos."
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "OTP verificado — JWT emitido"),
            // PENTEST-OFF-01: 400 unificado — no exponer 404 (enumeración de usuarios)
            @ApiResponse(responseCode = "400", description = "Código inválido o expirado (teléfono inexistente y OTP incorrecto usan el mismo status)")
    })
    @PostMapping("/consumer-verify-otp")
    public ResponseEntity<LoginResponseDTO> consumerVerifyOtp(
            @Valid @RequestBody com.vinda.vinda.model.dto.consumer.ConsumerVerifyOtpDTO dto) {
        log.info("[Auth] Consumer OTP verification for phone ending in {}",
                maskPhoneForLog(dto.getPhone()));
        try {
            LoginResponseDTO response = consumerAuthService.verifyOtp(dto);
            log.info("[Auth] Consumer OTP verified successfully for userId={}", response.getUserId());
            return ResponseEntity.ok(response);
        } catch (com.vinda.vinda.exception.InvalidEntityException e) {
            // PENTEST-OFF-01: mensaje genérico uniforme — no distinguir "OTP inválido" de "teléfono no existe"
            // para evitar enumeración de usuarios. El log interno sí registra el detalle para debugging.
            log.warn("[Auth] Consumer OTP verification failed (InvalidEntity): {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(LoginResponseDTO.builder()
                            .error("Código inválido o expirado")
                            .build());
        } catch (com.vinda.vinda.exception.EntityNotFoundException e) {
            // PENTEST-OFF-01: mismo status y mismo mensaje que InvalidEntityException — un atacante
            // no puede distinguir "teléfono inexistente" de "código incorrecto" por el response.
            log.warn("[Auth] Consumer OTP verification failed (EntityNotFound): {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(LoginResponseDTO.builder()
                            .error("Código inválido o expirado")
                            .build());
        } catch (Exception e) {
            log.error("[Auth] Unexpected error during consumer OTP verification", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(LoginResponseDTO.builder()
                            .error("Error inesperado al verificar el código")
                            .build());
        }
    }

    /**
     * Masks phone for logging (PII protection).
     * +5491112345678 → ***5678
     */
    private String maskPhoneForLog(String phone) {
        if (phone == null || phone.length() < 4) {
            return "****";
        }
        return "***" + phone.substring(phone.length() - 4);
    }

    /**
     * Maps a SubscriptionPlan enum value to its Spanish display name for outbound emails.
     *
     * R-46 invariant: email display names MUST mirror SubscriptionPlan.java Javadoc names.
     * If a new plan is added to the enum, add a case here — compile will NOT catch the omission,
     * so keep this method adjacent to where it's used (AuthController) for easy diff visibility.
     * Default falls back to enum.name() (e.g. "ESENCIAL") rather than silently swallowing unknowns.
     */
    private String planNameDisplay(com.vinda.vinda.model.enums.SubscriptionPlan plan) {
        if (plan == null) return "Esencial";
        return switch (plan) {
            case ESENCIAL   -> "Esencial";
            case ASISTENTE  -> "Asistente";
            case SECRETARIA -> "Secretaria";
            case OFICINA    -> "Oficina";
        };
    }
}

