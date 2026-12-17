package com.vinda.vinda.service.facade;

import com.vinda.vinda.event.AdminLoginEvent;
import com.vinda.vinda.model.dto.security.CompanyRoleEntry;
import com.vinda.vinda.model.dto.user.LoginRequestDTO;
import com.vinda.vinda.utils.TimezoneUtils;
import com.vinda.vinda.model.dto.user.LoginResponseDTO;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.RefreshToken;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.entity.UserRoleAssignment;
import com.vinda.vinda.model.enums.AccountRole;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import com.vinda.vinda.repository.ClientProfileRepository;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.service.JwtService;
import com.vinda.vinda.service.ClientProfileService;
import com.vinda.vinda.service.RefreshTokenService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserRoleAssignmentService;
import com.vinda.vinda.util.PiiMaskUtil;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Facade para operaciones de autenticación.
 * 
 * Aplica Facade Pattern - proporciona una interfaz simplificada
 * para el subsistema complejo de autenticación.
 * 
 * Aplica Single Responsibility Principle (SOLID) - centraliza
 * toda la lógica de autenticación en un solo lugar.
 * 
 * Beneficios:
 * - Simplifica el AuthController
 * - Centraliza la lógica de autenticación
 * - Facilita testing y mantenimiento
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthenticationFacade {

    private final UserAccountService userAccountService;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final ClientProfileRepository clientProfileRepository;
    private final ClientProfileService clientProfileService;
    private final UserAccountRepository userAccountRepository;
    private final UserRoleAssignmentService userRoleAssignmentService;
    private final ApplicationEventPublisher applicationEventPublisher;

    /**
     * Autentica un usuario y genera tokens.
     * 
     * Flujo:
     * 1. Autentica credenciales
     * 2. Resuelve o crea ClientProfile
     * 3. Genera JWT token
     * 4. Crea refresh token
     * 
     * @param loginDTO Datos de login
     * @return LoginResponseDTO con tokens y datos del usuario
     * @throws com.vinda.vinda.exception.InvalidEntityException si las credenciales son inválidas
     * @throws com.vinda.vinda.exception.EntityNotFoundException si el usuario no existe
     */
    @Transactional
    public LoginResponseDTO authenticate(LoginRequestDTO loginDTO) {
        log.debug("Authenticating user with email: {}", PiiMaskUtil.maskEmail(loginDTO.getEmail()));
        
        // 1. Autenticar credenciales
        UserAccount userAccount = userAccountService.authenticate(
                loginDTO.getEmail(), 
                loginDTO.getPassword()
        );
        
        log.info("User authenticated successfully. User ID: {}, Role: {}",
                userAccount.getId(), userAccount.getRole());

        // 2. Detect first-login-post-verify BEFORE updating lastLoginAt.
        // First login ↔ lastLoginAt is null AND email is verified (or phone for consumers).
        // Must check BEFORE the update below or the signal is lost forever.
        boolean isFirstLogin = (userAccount.getLastLoginAt() == null);
        String redirectAfterLogin = isFirstLogin ? computeFirstLoginRedirect(userAccount) : null;

        // 3. Update lastLoginAt
        java.time.LocalDateTime loginTime = TimezoneUtils.nowDateTimeFallback();
        userAccount.setLastLoginAt(loginTime);

        // 4. Clear intent fields once consumed — subsequent logins skip the funnel.
        // intendedPlan stays for OWNER until /owner/complete-setup runs (so checkout
        // can read it from the user record). intendedRole is consumed here.
        if (isFirstLogin && redirectAfterLogin != null) {
            // Only clear intendedRole; intendedPlan is needed by /owner/checkout
            // and gets cleared at complete-setup time. Keeping intent atoms separable
            // avoids race conditions where the user closes the tab before checkout.
            userAccount.setIntendedRole(null);
        }
        userAccount = userAccountRepository.save(userAccount);

        // 5. Publish admin login event for security monitoring (after brute-force attack 2026-04-11)
        // WHY after lastLoginAt update: listener compares against previous lastLoginAt to detect >24h gap
        // Refactor 2026-04-27: chequea AccountRole.ADMIN (antes UserRole.ADMINISTRATOR).
        if (userAccount.getRole() == AccountRole.ADMIN) {
            applicationEventPublisher.publishEvent(
                new AdminLoginEvent(this, userAccount.getId(), userAccount.getEmail(), loginTime)
            );
        }

        // 6. Resolver profileId según el rol
        Long profileId = resolveProfileId(userAccount);
        log.info("ProfileId resolved. Profile ID: {}", profileId);

        // 7. Resolver companies (UserRoleAssignment activos) para embeber en el JWT.
        // Refactor 2026-04-27 Fase 4: el JWT ahora lleva accountRole + companies[] en vez
        // del antiguo claim único `role`. Frontend resuelve permisos sin extra round-trips.
        List<CompanyRoleEntry> companies = userRoleAssignmentService.findActiveByUserAccount(userAccount)
                .stream()
                .map(a -> new CompanyRoleEntry(a.getCompany().getId(), a.getRole().name()))
                .toList();

        // 8. Generar JWT token (shape nuevo: accountRole + companies[])
        String token = jwtService.generateToken(
                userAccount.getId(),
                userAccount.getEmail(),
                userAccount.getRole(),
                companies,
                profileId
        );

        // 9. Crear refresh token
        RefreshToken refreshToken = refreshTokenService.createRefreshToken(userAccount);

        log.info("Login successful for user: {} (ID: {}) accountRole={} companies={} (Profile ID: {})",
                PiiMaskUtil.maskEmail(userAccount.getEmail()), userAccount.getId(),
                userAccount.getRole(), companies.size(), profileId);

        // Split fullName into firstName / lastName for mobile convenience
        String[] nameParts = splitFullName(userAccount.getFullName());

        return LoginResponseDTO.builder()
                .token(token)
                .refreshToken(refreshToken.getToken())
                .email(userAccount.getEmail())
                .accountRole(userAccount.getRole())
                .companies(companies)
                .userId(userAccount.getId())
                .profileId(profileId)
                .firstName(nameParts[0])
                .lastName(nameParts[1])
                .fullName(userAccount.getFullName() != null ? userAccount.getFullName().trim() : "")
                .redirectAfterLogin(redirectAfterLogin)
                .build();
    }

    /**
     * Computes the post-first-login redirect path based on the unified-register
     * intent fields (2026-04-25).
     *
     * Decision tree (intendedRole drives, NOT effective role — at first login
     * the OWNER intent has NOT yet been promoted via /owner/complete-setup):
     *
     *   intendedRole=OWNER + intendedPlan != null → /owner/checkout?plan={PLAN}
     *   intendedRole=OWNER + intendedPlan == null → /owner/setup-company?trial=30d
     *   intendedRole=CLIENT (or null/legacy)      → /consumer/home
     *
     * Null intendedRole is treated as CLIENT so legacy users (pre-unified-register)
     * land somewhere sensible instead of getting null and a frontend crash.
     */
    private String computeFirstLoginRedirect(UserAccount user) {
        UserRole intent = user.getIntendedRole();
        if (intent == UserRole.OWNER) {
            SubscriptionPlan plan = user.getIntendedPlan();
            if (plan != null) {
                return "/owner/checkout?plan=" + plan.name();
            }
            return "/owner/setup-company?trial=30d";
        }
        // CLIENT or null (legacy) → consumer home
        return "/consumer/home";
    }

    /**
     * Refresca un access token usando un refresh token.
     * 
     * @param refreshTokenValue Token de refresco
     * @return LoginResponseDTO con nuevo access token
     */
    @Transactional
    public LoginResponseDTO refreshAccessToken(String refreshTokenValue) {
        log.debug("Refreshing access token");

        RefreshToken refreshToken = refreshTokenService.verifyRefreshToken(refreshTokenValue);
        UserAccount userAccount = refreshToken.getUserAccount();

        // Resolver profileId
        Long profileId = resolveProfileId(userAccount);

        // Resolver companies (mismo shape que en authenticate(); refresh devuelve JWT con
        // companies actualizadas — captura cambios post-login como nuevas asignaciones).
        List<CompanyRoleEntry> companies = userRoleAssignmentService.findActiveByUserAccount(userAccount)
                .stream()
                .map(a -> new CompanyRoleEntry(a.getCompany().getId(), a.getRole().name()))
                .toList();

        // Generar nuevo access token con shape JWT post-refactor
        String newToken = jwtService.generateToken(
                userAccount.getId(),
                userAccount.getEmail(),
                userAccount.getRole(),
                companies,
                profileId
        );

        String[] nameParts = splitFullName(userAccount.getFullName());

        return LoginResponseDTO.builder()
                .token(newToken)
                .refreshToken(refreshToken.getToken()) // Mismo refresh token
                .email(userAccount.getEmail())
                .accountRole(userAccount.getRole())
                .companies(companies)
                .userId(userAccount.getId())
                .profileId(profileId)
                .firstName(nameParts[0])
                .lastName(nameParts[1])
                .fullName(userAccount.getFullName() != null ? userAccount.getFullName().trim() : "")
                .build();
    }

    /**
     * Resuelve el profileId según el contexto del usuario.
     *
     * Refactor 2026-04-27: la lógica original se basaba en UserRole.OWNER/SUPERVISOR/
     * ADMINISTRATOR vs CLIENT. Post-refactor:
     *   - ADMIN (AccountRole.ADMIN) → userId (no tiene ClientProfile asociado).
     *   - USER con UserRoleAssignment(OWNER) en alguna empresa → userId (es OWNER, no necesita
     *     ClientProfile para operar el dashboard).
     *   - USER consumer puro → ClientProfile.id (puede reservar turnos).
     *
     * Mantenemos el comportamiento histórico: si el usuario tiene un assignment OWNER o
     * SUPERVISOR en cualquier empresa, retornamos userId. Si no, ClientProfile.
     */
    private Long resolveProfileId(UserAccount userAccount) {
        if (userAccount.getRole() == AccountRole.ADMIN) {
            log.debug("User {} is ADMIN, using userId as profileId", userAccount.getId());
            return userAccount.getId();
        }

        boolean hasOwnerOrSupervisorAssignment = userRoleAssignmentService.findActiveByUserAccount(userAccount)
                .stream()
                .anyMatch(a -> a.getRole() == UserRole.OWNER || a.getRole() == UserRole.SUPERVISOR);
        if (hasOwnerOrSupervisorAssignment) {
            log.debug("User {} has OWNER/SUPERVISOR assignment(s), using userId as profileId", userAccount.getId());
            return userAccount.getId();
        }

        // Consumer puro o profesional sin OWNER/SUPERVISOR → resolver ClientProfile.
        ClientProfile profile = resolveOrCreateClientProfile(userAccount);
        return profile.getId();
    }

    /**
     * Resuelve o crea un ClientProfile para un usuario.
     * 
     * Si existe, lo retorna. Si no existe, intenta obtener datos
     * del ClientProfile y crea uno nuevo.
     * 
     * @param userAccount Usuario
     * @return ClientProfile (existente o nuevo)
     */
    private ClientProfile resolveOrCreateClientProfile(UserAccount userAccount) {
        return clientProfileRepository
                .findByUserAccount(userAccount)
                .orElseGet(() -> {
                    log.warn("ClientProfile not found for user: {}. Creating one automatically...", 
                            PiiMaskUtil.maskEmail(userAccount.getEmail()));
                    
                    // Use UserAccount data to populate the new ClientProfile.
                    // NOTE: Do NOT call clientProfileService.findByUserAccount() here — it throws
                    // EntityNotFoundException (RuntimeException) which marks the outer @Transactional
                    // as rollback-only even when caught, causing UnexpectedRollbackException on commit.
                    String fullName = userAccount.getFullName() != null
                            ? userAccount.getFullName()
                            : userAccount.getEmail();
                    String phone = userAccount.getPhone();
                    java.time.LocalDate birthDate = null;

                    // Crear ClientProfile
                    ClientProfile newProfile = ClientProfile.builder()
                            .userAccount(userAccount)
                            .fullName(fullName)
                            .phone(phone)
                            .birthDate(birthDate)
                            .build();
                    
                    newProfile = clientProfileRepository.save(newProfile);
                    log.info("Created ClientProfile automatically for user: {} (ID: {})", 
                            PiiMaskUtil.maskEmail(userAccount.getEmail()), newProfile.getId());
                    return newProfile;
                });
    }

    /**
     * Splits a fullName into [firstName, lastName].
     * Returns ["", ""] when fullName is null or blank.
     */
    private String[] splitFullName(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            return new String[]{"", ""};
        }
        String trimmed = fullName.trim();
        int idx = trimmed.indexOf(' ');
        if (idx < 0) {
            return new String[]{trimmed, ""};
        }
        return new String[]{trimmed.substring(0, idx), trimmed.substring(idx + 1).trim()};
    }
}

