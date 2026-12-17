package com.vinda.vinda.service.registration.impl;

import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.model.dto.user.RegisterDTO;
import com.vinda.vinda.model.dto.user.UserAccountResponseDTO;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.AccountRole;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.service.ClientProfileService;
import com.vinda.vinda.service.ProfessionalProfileService;
import com.vinda.vinda.service.impl.UserAccountServiceImpl;
import com.vinda.vinda.util.EmailNormalizer;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Estrategia única de registro post-refactor 2026-04-27 C-phase HR-Strategies.
 *
 * Decisión CEO Bloque H #6 (voto A): borrar {@code ProfessionalRegistrationStrategy} +
 * renombrar {@code ClientRegistrationStrategy} → {@code UserRegistrationStrategy} +
 * eliminar factory pattern entero.
 *
 * Esta clase consolida ambos paths (consumer + profesional independiente):
 *  - Crea {@link UserAccount} con {@link AccountRole#USER} SIEMPRE (g11 allowlist
 *    ya rechaza valores OWNER/SUPERVISOR antes de llegar acá).
 *  - {@link #createProfile} crea {@link ClientProfile} cuando {@code RegisterDTO.role}
 *    es null (consumer puro) y {@link ProfessionalProfile} cuando es
 *    {@link UserRole#PROFESSIONAL}.
 *  - El rol intra-empresa (PROFESSIONAL/SUPERVISOR/OWNER) se asigna recién después
 *    via {@code UserRoleAssignment} (invitación de OWNER, complete-setup, etc.).
 *
 * Nota: la interfaz {@code RegistrationStrategy} también fue eliminada en este commit
 * porque con una sola implementación el polymorphism no aporta valor — el factory pattern
 * que justificaba la abstracción ya no existe.
 */
@Slf4j
@Component
public class UserRegistrationStrategy {

    private final ClientProfileService clientProfileService;
    private final ProfessionalProfileService professionalProfileService;
    private final UserAccountRepository userAccountRepository;
    private final PasswordEncoder passwordEncoder;
    private final UserAccountServiceImpl userAccountService;

    public UserRegistrationStrategy(
            ClientProfileService clientProfileService,
            ProfessionalProfileService professionalProfileService,
            UserAccountRepository userAccountRepository,
            PasswordEncoder passwordEncoder,
            @Lazy UserAccountServiceImpl userAccountService) {
        this.clientProfileService = clientProfileService;
        this.professionalProfileService = professionalProfileService;
        this.userAccountRepository = userAccountRepository;
        this.passwordEncoder = passwordEncoder;
        this.userAccountService = userAccountService;
    }

    /**
     * Registra un usuario (crea UserAccount con AccountRole.USER, sin importar
     * si será consumer o profesional independiente).
     */
    public UserAccountResponseDTO register(RegisterDTO registerDTO) {
        boolean isProfessional = registerDTO.getRole() == UserRole.PROFESSIONAL;

        // Q13-2026-05-11: normalizar Gmail antes de existsByEmail y de persistir.
        // Elimina dots + trunca en '+' para Gmail/Googlemail; trim+lowercase para el resto.
        String normalizedEmail = EmailNormalizer.normalize(registerDTO.getEmail());
        registerDTO.setEmail(normalizedEmail);

        log.debug("Registering user (kind={}) with email: {}",
                isProfessional ? "PROFESSIONAL" : "CONSUMER",
                PiiMaskUtil.maskEmail(normalizedEmail));

        if (userAccountRepository.existsByEmail(normalizedEmail)) {
            // BP-03 (CWE-204): Generic message — no email leak in exception.
            log.warn("[UserRegistration] Duplicate registration attempt for existing email");
            throw new InvalidEntityException("UserAccount",
                    "Ya tenés una cuenta con este email (las variantes con puntos o + se consideran la misma cuenta).");
        }

        // Refactor 2026-04-27: AccountRole.USER siempre. El rol intra-empresa
        // (PROFESSIONAL/SUPERVISOR/OWNER) se asigna después via UserRoleAssignment.
        UserAccount userAccount = UserAccount.builder()
                .email(normalizedEmail)
                .passwordHash(passwordEncoder.encode(registerDTO.getPassword()))
                .role(AccountRole.USER)
                .isActive(true)
                .emailVerified(false)
                .build();

        userAccount = userAccountRepository.save(userAccount);
        log.info("User registered with id: {} (kind={}; AccountRole.USER)",
                userAccount.getId(), isProfessional ? "PROFESSIONAL" : "CONSUMER");

        // Invalidar caché para que isUserActive=true se refleje en el siguiente login.
        userAccountService.invalidateUserCache(userAccount.getId());

        return UserAccountResponseDTO.builder()
                .id(userAccount.getId())
                .email(userAccount.getEmail())
                .role(userAccount.getRole())
                .createdAt(userAccount.getCreatedAt())
                .build();
    }

    /**
     * Crea el perfil específico tras el registro:
     *  - {@link UserRole#PROFESSIONAL} → crea {@link ProfessionalProfile} con bio + slot config.
     *  - null o cualquier otro valor → crea {@link ClientProfile} (consumer puro).
     *
     * @return ID del perfil creado (ProfessionalProfile o ClientProfile según el path).
     */
    public Long createProfile(UserAccount userAccount, RegisterDTO registerDTO) {
        if (registerDTO.getRole() == UserRole.PROFESSIONAL) {
            return createProfessionalProfile(userAccount, registerDTO);
        }
        return createClientProfile(userAccount, registerDTO);
    }

    private Long createClientProfile(UserAccount userAccount, RegisterDTO registerDTO) {
        log.debug("Creating client profile for user id: {}", userAccount.getId());
        ClientProfile profile = clientProfileService.create(
                userAccount,
                registerDTO.getFullName(),
                registerDTO.getPhone(),
                registerDTO.getBirthDate()
        );
        log.info("Client profile created with id: {}", profile.getId());
        return profile.getId();
    }

    private Long createProfessionalProfile(UserAccount userAccount, RegisterDTO registerDTO) {
        log.debug("Creating professional profile for user id: {}", userAccount.getId());
        ProfessionalProfile profile = professionalProfileService.create(
                userAccount,
                registerDTO.getFullName(),
                registerDTO.getPhone(),
                registerDTO.getBio(),
                registerDTO.getDefaultSlotMinutes() != null ? registerDTO.getDefaultSlotMinutes() : 45,
                registerDTO.getTimezone() != null ? registerDTO.getTimezone() : "America/Argentina/Buenos_Aires"
        );
        log.info("Professional profile created with id: {}", profile.getId());
        return profile.getId();
    }

    /**
     * Hook abierto para futuras reglas de validación específicas. Bean Validation cubre
     * el DTO; este método queda para validaciones cross-field o dependientes del kind.
     */
    public void validate(RegisterDTO registerDTO) {
        log.debug("Validating user registration data (kind={})",
                registerDTO.getRole() == UserRole.PROFESSIONAL ? "PROFESSIONAL" : "CONSUMER");
    }
}
