package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.model.dto.user.RegisterDTO;
import com.vinda.vinda.model.dto.user.UserAccountResponseDTO;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.entity.UserAccountChangeLog;
import com.vinda.vinda.model.enums.AccountRole;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.UserAccountChangeLogRepository;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.service.registration.impl.UserRegistrationStrategy;
import com.vinda.vinda.service.UserAccountService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import com.vinda.vinda.util.EmailNormalizer;
import com.vinda.vinda.utils.TimezoneUtils;
import com.vinda.vinda.util.PiiMaskUtil;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserAccountServiceImpl implements UserAccountService {

    // W2-RT-03 (2026-05-08 audit): pre-computed bcrypt hash used to equalize login timing
    // for non-existent emails. Without this, "email not found" path exits in ~22ms while
    // "email found + wrong password" exits in ~447ms (bcrypt) — a 20x differential that
    // allows email enumeration via timing attacks. BCrypt.matches() here adds ~200-400ms.
    // Hash generated with: BCrypt.hashpw("timing-equalization-dummy-login", BCrypt.gensalt(10))
    // NOT a real password — exists only to force bcrypt work during timing equalization.
    private static final String DUMMY_BCRYPT_HASH =
            "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lh7y";
    private static final String DUMMY_PASSWORD = "timing-equalization-dummy-login";

    private final UserAccountRepository userAccountRepository;
    private final PasswordEncoder passwordEncoder;
    // C-phase HR-Strategies (2026-04-27): consolidación a 1 sola strategy (decisión H#6 voto A).
    // Antes había 2 (User + Professional) + factory. Ahora UserRegistrationStrategy maneja
    // ambos paths internamente vía RegisterDTO.role (PROFESSIONAL vs null/consumer).
    private final UserRegistrationStrategy userRegistrationStrategy;
    // C03-10 (2026-04-25): audit trail for Art 16 rectificación. Service writes one
    // change-log row per field modified — passwordHash + verification codes use the
    // REDACTED marker (only the FACT is logged, never the value).
    private final UserAccountChangeLogRepository userAccountChangeLogRepository;

    @Override
    @Transactional
    public UserAccountResponseDTO register(RegisterDTO registerDTO) {
        log.info("Registering user with email: {} and intendedKind: {}", PiiMaskUtil.maskEmail(registerDTO.getEmail()),
                registerDTO.getRole() == UserRole.PROFESSIONAL ? "PROFESSIONAL" : "CONSUMER");

        // C-phase HR-Strategies (2026-04-27): 1 sola strategy. La selección del profile (Client
        // vs Professional) la hace UserRegistrationStrategy.createProfile() internamente según
        // RegisterDTO.role. Allowlist en AuthController valida valores antes de llegar acá.
        userRegistrationStrategy.validate(registerDTO);

        // Registrar usuario (siempre AccountRole.USER)
        UserAccountResponseDTO userAccountDTO = userRegistrationStrategy.register(registerDTO);

        // Obtener el usuario creado para crear el perfil
        UserAccount userAccount = findById(userAccountDTO.getId());

        // Crear perfil específico (Client o Professional según RegisterDTO.role)
        Long profileId = userRegistrationStrategy.createProfile(userAccount, registerDTO);
        log.info("User registered successfully with id: {} and profile id: {}",
                userAccount.getId(), profileId);

        return userAccountDTO;
    }

    @Override
    @Transactional
    @Deprecated
    public UserAccountResponseDTO registerProfessional(String email, String password, String fullName) {
        log.debug("Registering professional with email: {} (using deprecated method)", email);
        
        RegisterDTO registerDTO = RegisterDTO.builder()
                .email(email)
                .password(password)
                .fullName(fullName)
                .role(UserRole.PROFESSIONAL)
                .build();
        
        return register(registerDTO);
    }

    @Override
    @Transactional
    @Deprecated
    public UserAccountResponseDTO registerPatient(String email, String password, String fullName) {
        log.debug("Registering client with email: {} (using deprecated method)", email);

        // Refactor 2026-04-27: el field `role` post-refactor solo acepta null o PROFESSIONAL.
        // null = consumer puro = path UserRegistrationStrategy → ClientProfile.
        RegisterDTO registerDTO = RegisterDTO.builder()
                .email(email)
                .password(password)
                .fullName(fullName)
                .role(null)
                .build();

        return register(registerDTO);
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = "userAccounts", key = "#id", unless = "#result == null")
    public UserAccount findById(Long id) {
        return userAccountRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("UserAccount", id));
    }

    /**
     * Check if user is active (cached for performance).
     * Used by JWT filter to avoid querying database on every request.
     */
    @Cacheable(value = "userActiveStatus", key = "#id")
    public boolean isUserActive(Long id) {
        try {
            UserAccount user = findById(id);
            return user.getIsActive() != null && user.getIsActive();
        } catch (EntityNotFoundException e) {
            return false;
        }
    }

    /**
     * Invalidate cache when user is deactivated.
     */
    @CacheEvict(value = "userActiveStatus", key = "#id")
    public void invalidateUserCache(Long id) {
        log.debug("Invalidated cache for user id: {}", id);
    }

    @Override
    @Transactional(readOnly = true)
    public UserAccount findByEmail(String email) {
        return userAccountRepository.findByEmail(email)
                .orElseThrow(() -> new EntityNotFoundException("UserAccount", "email", email));
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsByEmail(String email) {
        return userAccountRepository.existsByEmail(email);
    }

    @Override
    public UserAccount authenticate(String email, String password) {
        // Q13-2026-05-11: normalizar Gmail antes de buscar — usuario puede ingresar con
        // user.name@gmail.com pero la cuenta fue registrada como username@gmail.com.
        String normalizedEmail = EmailNormalizer.normalize(email);
        log.debug("Authenticating user with email: {}", normalizedEmail);

        // BP-03 (CWE-204): Use same generic message for "email not found" and "wrong password"
        // so an attacker cannot distinguish registered vs unregistered emails via HTTP status
        // or message differences. EntityNotFoundException (404) would leak email existence.
        final String AUTH_ERROR = "Correo electrónico o contraseña incorrectos";
        UserAccount userAccount = userAccountRepository.findByEmail(normalizedEmail)
                .orElseGet(() -> {
                    // W2-RT-03 (2026-05-08 audit): equalize timing when email is not found.
                    // BCrypt.matches() takes ~200-400ms, matching the real bcrypt path so
                    // attackers cannot enumerate valid emails by measuring response latency.
                    passwordEncoder.matches(DUMMY_PASSWORD, DUMMY_BCRYPT_HASH);
                    log.warn("[Auth] Login attempt with unknown email");
                    throw new InvalidEntityException("UserAccount", AUTH_ERROR);
                });

        // Guard: OAuth-only accounts have no local password (passwordHash is null or "").
        // BCryptPasswordEncoder.matches() throws IllegalArgumentException on null/empty encoded password.
        // Return a clean auth error instead of a 500.
        if (userAccount.getPasswordHash() == null || userAccount.getPasswordHash().isEmpty()) {
            throw new InvalidEntityException("UserAccount", "Correo electrónico o contraseña incorrectos");
        }

        if (!passwordEncoder.matches(password, userAccount.getPasswordHash())) {
            throw new InvalidEntityException("UserAccount", "Correo electrónico o contraseña incorrectos");
        }
        
        if (!Boolean.TRUE.equals(userAccount.getEmailVerified())) {
            log.warn("Login attempt with unverified email: {}", email);
            throw new InvalidEntityException("EMAIL_NOT_VERIFIED");
        }
        
        if (!Boolean.TRUE.equals(userAccount.getIsActive())) {
            throw new InvalidEntityException("UserAccount", "Tu cuenta ha sido desactivada. Contacta al soporte");
        }
        
        log.info("User authenticated successfully: {}", email);
        return userAccount;
    }

    /**
     * @deprecated Refactor 2026-04-27: el AccountRole solo se cambia internamente por
     * AdminSeeder (USER → ADMIN para vindaappteam@gmail.com). Los roles intra-empresa
     * (OWNER, SUPERVISOR, PROFESSIONAL) se manejan via UserRoleAssignment. La firma vieja
     * tomaba un UserRole (que ya no incluye CLIENT/ADMINISTRATOR), por lo cual este método
     * tira IllegalStateException si lo invocan — interfaz se mantiene por backward-compat.
     */
    @Deprecated
    @Override
    @Transactional
    public UserAccount updateRole(Long userId, UserRole newRole) {
        log.warn("updateRole(UserRole) llamado para user id: {} con role: {}. Método deprecated post-refactor.",
                userId, newRole);
        throw new InvalidEntityException("UserAccount",
                "El AccountRole no se cambia via API pública. Los roles intra-empresa (OWNER/SUPERVISOR/PROFESSIONAL) " +
                "se manejan mediante UserRoleAssignment. ADMIN se promueve via AdminSeeder.");
    }

    @Override
    @Transactional
    public UserAccountResponseDTO registerOwner(String email, String password, String fullName, String phone) {
        log.info("Registering owner with email: {}", PiiMaskUtil.maskEmail(email));

        // SEC-02 fix (2026-05-17): normalizar el email ANTES de existsByEmail y antes de persistir.
        // Sin esto: juan@gmail.com y j.u.a.n+1@gmail.com se registraban como 2 cuentas DISTINTAS
        // PERO ambas autenticaban como "juan@gmail.com" (UserAccountServiceImpl.authenticate ya usa
        // EmailNormalizer). Resultado: cuenta sombra creable + ambigüedad de login + flood SMTP
        // trivial por plus-addressing.
        //
        // UserRegistrationStrategy ya aplica este patrón desde Q13-2026-05-11 — registerOwner se
        // quedó atrás. La persistencia normalizada elimina cualquier query stringly-comparada que
        // pueda hacer bypass.
        String normalizedEmail = EmailNormalizer.normalize(email);
        if (normalizedEmail == null || normalizedEmail.isBlank()) {
            throw new InvalidEntityException("UserAccount", "El correo electrónico no es válido.");
        }

        if (userAccountRepository.existsByEmail(normalizedEmail)) {
            // BP-03 (CWE-204): Generic message — do not expose the email value.
            log.warn("[OwnerAuth] Duplicate registration attempt for existing email");
            throw new InvalidEntityException("UserAccount", "User already exists");
        }

        UserAccount userAccount = UserAccount.builder()
                // SEC-02 fix: persistir el email YA normalizado. Cualquier findByEmail posterior
                // que use el helper EmailNormalizer matcheará exactamente. Previene también
                // duplicate-key violations on retry (mismo email "raw" con casing distinto).
                .email(normalizedEmail)
                .passwordHash(passwordEncoder.encode(password))
                .fullName(fullName)
                .phone(phone)
                .role(AccountRole.USER) // Refactor 2026-04-27: AccountRole.USER (antes UserRole.CLIENT)
                .emailVerified(false)
                // isActive=true explicit: @Builder.Default is true but setting it here is defensive
                // because omitting it caused is_active=0 in prod (Lombok @Builder.Default missed or
                // MySQL BIT(1) default-0 applied when Java null reached the INSERT). Fix 2026-05-16.
                .isActive(true)
                .build();

        userAccount = userAccountRepository.save(userAccount);
        // R-46: "email verified" was a misleading log message — emailVerified is false at this point.
        // Email verification happens asynchronously via the link sent to the user.
        log.info("Owner registered with id: {} (emailVerified=false — pending link click)", userAccount.getId());

        return mapToDTO(userAccount);
    }

    @Override
    @Transactional
    // Fix 2026-05-12: @CacheEvict so that subsequent findById() calls return fresh
    // emailVerified=true data. Without eviction, the wizard's getCurrentUserAccount()
    // could hit a stale cache entry (emailVerified=false) populated at registration time
    // and incorrectly throw a 412 Precondition Failed.
    // Fix 2026-05-16: also evict userActiveStatus — admin path gap. Without this,
    // isUserActive() returns stale false after admin-triggered email verification,
    // blocking owner panel access until cache TTL expires. Same fix applied to
    // EmailVerificationServiceImpl.verifyEmail(String token) — keep in sync.
    @Caching(evict = {
            @CacheEvict(value = "userAccounts", key = "#userId"),
            @CacheEvict(value = "userActiveStatus", key = "#userId")
    })
    public void verifyEmail(Long userId) {
        log.info("Verifying email for user id: {}", userId);

        UserAccount userAccount = findById(userId);
        userAccount.setEmailVerified(true);
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        userAccount.setEmailVerifiedAt(TimezoneUtils.nowDateTimeFallback());
        // isActive=true complements emailVerified: user can only log in once both flags are set.
        // Admin path gap: without this, manually verified users remain locked out of owner panel.
        userAccount.setIsActive(true);
        userAccountRepository.save(userAccount);

        log.info("Email verified for user id: {}", userId);
    }

    @Override
    @Transactional(readOnly = true)
    public Boolean isEmailVerified(Long userId) {
        UserAccount userAccount = findById(userId);
        return userAccount.getEmailVerified();
    }

    @Override
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = "userAccounts", key = "#userId"),
            @CacheEvict(value = "userActiveStatus", key = "#userId")
    })
    public void changePassword(Long userId, String currentPassword, String newPassword) {
        UserAccount user = findById(userId);
        if (user.getRole() == AccountRole.ADMIN) {
            throw new InvalidEntityException("UserAccount", "Los administradores de plataforma no pueden usar este endpoint");
        }
        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new InvalidEntityException("UserAccount", "La contraseña actual no es correcta");
        }
        if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw new InvalidEntityException("UserAccount", "La nueva contraseña debe ser distinta a la actual");
        }
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        userAccountRepository.save(user);
        // C03-10: audit trail Art 16. Hash values are credential-equivalent — log only the FACT
        // of the change (REDACTED markers); the actual hash never appears in the log row.
        recordChange(userId, userId, "passwordHash", UserAccountChangeLog.REDACTED, UserAccountChangeLog.REDACTED, "self-service password change");
        log.info("Password changed for user id: {}", userId);
    }

    @Override
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = "userAccounts", key = "#userId"),
            @CacheEvict(value = "userActiveStatus", key = "#userId")
    })
    public void changeEmail(Long userId, String currentPassword, String newEmail) {
        UserAccount user = findById(userId);
        if (user.getRole() == AccountRole.ADMIN) {
            throw new InvalidEntityException("UserAccount", "Los administradores de plataforma no pueden usar este endpoint");
        }
        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new InvalidEntityException("UserAccount", "La contraseña actual no es correcta");
        }
        // Q13-2026-05-11: usar EmailNormalizer para normalización Gmail (dots + plus-addressing).
        String normalized = EmailNormalizer.normalize(newEmail);
        if (normalized == null || normalized.isEmpty()) {
            throw new InvalidEntityException("UserAccount", "El correo no es válido");
        }
        if (normalized.equalsIgnoreCase(user.getEmail())) {
            return;
        }
        if (userAccountRepository.existsByEmail(normalized)) {
            throw new InvalidEntityException("UserAccount",
                    "Ya tenés una cuenta con este email (las variantes con puntos o + se consideran la misma cuenta).");
        }
        String previousEmail = user.getEmail();
        user.setEmail(normalized);
        userAccountRepository.save(user);
        // C03-10: audit trail Art 16. Email is non-sensitive (already known to the user),
        // so the actual values are stored in the log row.
        recordChange(userId, userId, "email", previousEmail, normalized, "self-service email change");
        log.info("Email changed for user id: {}", userId);
    }

    @Override
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = "userAccounts", key = "#userId"),
            @CacheEvict(value = "userActiveStatus", key = "#userId")
    })
    public void deactivateAccount(Long userId, String currentPassword) {
        UserAccount user = findById(userId);
        if (user.getRole() == AccountRole.ADMIN) {
            throw new InvalidEntityException("UserAccount", "Los administradores de plataforma no pueden darse de baja por este medio");
        }
        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new InvalidEntityException("UserAccount", "La contraseña no es correcta");
        }
        user.setIsActive(false);
        userAccountRepository.save(user);
        // C03-10: audit trail Art 16 — record self-service deactivation. Boolean transition
        // is not sensitive; useful in support tickets ("when did the user disable themselves").
        recordChange(userId, userId, "isActive", "true", "false", "self-service account deactivation");
        log.info("Account deactivated (soft) for user id: {}", userId);
    }

    /**
     * C03-10 (2026-04-25): write one row to {@link UserAccountChangeLog} per field
     * mutation. Values longer than 500 chars are truncated with a "[truncated]"
     * suffix to fit the column. Wrapped in a try/catch so an audit-trail failure
     * never prevents the actual user mutation from committing — best-effort log,
     * loud warn on failure for ops to follow up.
     */
    private void recordChange(Long userId,
                              Long changedByUserId,
                              String fieldChanged,
                              String oldValue,
                              String newValue,
                              String reason) {
        try {
            UserAccountChangeLog row = UserAccountChangeLog.builder()
                    .userId(userId)
                    .fieldChanged(fieldChanged)
                    .oldValue(truncate(oldValue))
                    .newValue(truncate(newValue))
                    .changedByUserId(changedByUserId)
                    .reason(reason)
                    .build();
            userAccountChangeLogRepository.save(row);
        } catch (RuntimeException e) {
            // Do not block the mutation if audit log write fails. Loud warn so ops
            // can detect a broken audit trail before AAIP comes asking for it.
            log.warn("[C03-10] Failed to write UserAccountChangeLog for userId={}, field={}: {}",
                    userId, fieldChanged, e.getMessage());
        }
    }

    /** Truncate to fit the 500-char column; mark truncation explicitly. */
    private static String truncate(String value) {
        if (value == null) return null;
        if (value.length() <= 500) return value;
        return value.substring(0, 488) + "[truncated]";
    }

    private UserAccountResponseDTO mapToDTO(UserAccount userAccount) {
        return UserAccountResponseDTO.builder()
                .id(userAccount.getId())
                .email(userAccount.getEmail())
                .role(userAccount.getRole()) // Rol global (AccountRole.USER o AccountRole.ADMIN)
                .createdAt(userAccount.getCreatedAt())
                .build();
    }
}

