package com.vinda.vinda.service.impl;

import com.google.i18n.phonenumbers.NumberParseException;
import com.google.i18n.phonenumbers.PhoneNumberUtil;
import com.google.i18n.phonenumbers.Phonenumber;
import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.model.dto.consumer.ConsumerRegisterDTO;
import com.vinda.vinda.model.dto.consumer.ConsumerRegisterStartDTO;
import com.vinda.vinda.model.dto.consumer.ConsumerVerifyOtpDTO;
import com.vinda.vinda.model.dto.user.LoginResponseDTO;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.RefreshToken;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.dto.security.CompanyRoleEntry;
import com.vinda.vinda.model.enums.AccountRole;
import com.vinda.vinda.model.enums.AccountStatus;
import com.vinda.vinda.repository.ClientProfileRepository;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.service.ConsumerAuthService;
import com.vinda.vinda.service.EmailNotificationService;
import com.vinda.vinda.service.JwtService;
import com.vinda.vinda.service.OtpService;
import com.vinda.vinda.service.RefreshTokenService;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.Refill;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.vinda.vinda.utils.TimezoneUtils;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;

/**
 * Implementación de ConsumerAuthService con rate limiting MF-1.
 *
 * MF-1: Rate limit OTP bombing — 3 requests per phone per hour.
 * Usa Bucket4j con patrón R-19 (Supplier per key, not shared singleton).
 *
 * D-SEC-5: validación E.164 + OTP storage (plaintext OK — transient field).
 */
@Slf4j
@Service
public class ConsumerAuthServiceImpl implements ConsumerAuthService {

    private final UserAccountRepository userAccountRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final OtpService otpService;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final EmailNotificationService emailNotificationService;

    // MF-1 / SEC-03: Caffeine replaces ConcurrentHashMap + nuclear otpRateLimitCache.clear().
    // The old clear() fired when 10K unique phones were registered — an attacker could flood
    // 10K fake phone numbers to reset ALL per-phone OTP counters simultaneously, re-enabling
    // OTP bombing on previously rate-limited phones (SEC_DEEP_AUDIT_2026-04-21 FINDING-SEC-03).
    // Caffeine: LRU eviction at maximumSize(10K) + expireAfterWrite(1h) matches the OTP
    // refill window exactly (3 OTPs per hour) — inactive phones expire naturally, no clear needed.
    // Same R-19 pattern applied to RateLimitFilter (2026-04-01) and WabRateLimitAspect (2026-04-21).
    private final Cache<String, Bucket> otpRateLimitCache = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterWrite(1, TimeUnit.HOURS)
            .build();

    private static final int OTP_LENGTH = 6;
    private static final int OTP_EXPIRY_MINUTES = 10;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    // H-3 (2026-05-11): hash dummy pre-computado para equalizar timing en verifyOtp().
    // Cuando el teléfono no existe en la BD, la rama de "no encontrado" retorna en ~1ms
    // (1 query SQL → null). Cuando existe con OTP incorrecto, tarda ~150ms (bcrypt.matches).
    // Un atacante que mida la latencia puede enumerar teléfonos registrados (timing oracle).
    // Fix: si el teléfono no existe, de todas formas ejecutamos un bcrypt compare contra este
    // hash dummy para que el tiempo de respuesta sea equivalente a la rama "OTP incorrecto".
    // El hash se pre-computa en startup para no calcular bcrypt en cada request de phone-not-found.
    // El valor dummy "000000" nunca será un OTP real (el generador usa 100000-999999).
    private volatile String dummyOtpHash;  // lazy-init en primer uso por PasswordEncoder

    // BP-09: Generic response for all registration paths — new user and existing user return
    // the same shape so the caller cannot distinguish "phone exists" from "email exists" from "new user".
    private static final String GENERIC_REGISTER_RESPONSE =
            "Si los datos son válidos, vas a recibir un código de verificación.";

    @Autowired
    public ConsumerAuthServiceImpl(
            UserAccountRepository userAccountRepository,
            ClientProfileRepository clientProfileRepository,
            OtpService otpService,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            RefreshTokenService refreshTokenService,
            EmailNotificationService emailNotificationService) {
        this.userAccountRepository = userAccountRepository;
        this.clientProfileRepository = clientProfileRepository;
        this.otpService = otpService;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.refreshTokenService = refreshTokenService;
        this.emailNotificationService = emailNotificationService;
    }

    @Override
    @Transactional
    public ConsumerRegisterStartDTO registerConsumer(ConsumerRegisterDTO dto) {
        // D-SEC-5: Validate E.164 phone format using libphonenumber
        String phone = validateAndNormalizePhone(dto.getPhone());

        // MF-1: Check rate limit BEFORE creating user (prevents OTP bombing)
        checkOtpRateLimit(phone);

        // BP-09: Generic response prevents user enumeration — both new and existing phone/email
        // return same shape; internal log captures real reason (CWE-204).
        // Phone-exists path: re-send OTP to existing account so the consumer can complete login.
        // Email-exists-with-different-phone path: silently log + return generic response (no new user created).
        java.util.Optional<UserAccount> existingByPhone = userAccountRepository.findByPhone(phone);
        if (existingByPhone.isPresent()) {
            log.warn("[ConsumerAuth] DEDUP register attempt — phone already registered, re-sending OTP to phone ending in {}",
                    maskPhone(phone));
            UserAccount existing = existingByPhone.get();
            // Re-generate OTP and update existing account (treat as new OTP request)
            String otpCode = generateOtp();
            LocalDateTime expiry = TimezoneUtils.nowDateTimeFallback().plusMinutes(OTP_EXPIRY_MINUTES);
            existing.setPhoneVerificationCode(passwordEncoder.encode(otpCode));
            existing.setPhoneVerificationExpiry(expiry);
            userAccountRepository.save(existing);
            try {
                otpService.sendOtp(phone, otpCode);
            } catch (Exception e) {
                log.error("[ConsumerAuth] Failed to re-send OTP to existing phone ending in {}: {}",
                        maskPhone(phone), e.getMessage());
                // BP-09: Even on OTP send failure, return generic response — don't leak phone existence
            }
            return ConsumerRegisterStartDTO.builder()
                    .otpSentChannel(otpService.getProviderName())
                    .expiresInSeconds(OTP_EXPIRY_MINUTES * 60)
                    .build();
        }

        if (userAccountRepository.findByEmail(dto.getEmail()).isPresent()) {
            // BP-09: Email already registered with a different phone — log internally, return generic response.
            // Do NOT create a new account. Do NOT throw a distinguishable error.
            log.warn("[ConsumerAuth] DEDUP register attempt — email already registered, returning generic response");
            return ConsumerRegisterStartDTO.builder()
                    .otpSentChannel(otpService.getProviderName())
                    .expiresInSeconds(OTP_EXPIRY_MINUTES * 60)
                    .build();
        }

        // Generate 6-digit OTP
        String otpCode = generateOtp();
        LocalDateTime expiry = TimezoneUtils.nowDateTimeFallback().plusMinutes(OTP_EXPIRY_MINUTES);

        // D-SEC-5: Hash OTP with bcrypt before storage — never store plaintext OTP in DB
        String hashedOtp = passwordEncoder.encode(otpCode);

        // Ley 25.326 Art 5.2: capture server-side consent timestamp at registration (OR-07)
        // dto consent fields are @NotNull @Min(1) — validated by caller before reaching here
        if (dto.getAcceptedTosVersion() == null || dto.getAcceptedTosVersion() < 1
                || dto.getAcceptedPrivacyVersion() == null || dto.getAcceptedPrivacyVersion() < 1) {
            throw new InvalidEntityException("Debés aceptar los Términos y Condiciones y la Política de Privacidad para registrarte");
        }
        LocalDateTime consentAt = TimezoneUtils.nowDateTimeFallback();

        // Create UserAccount with phoneVerified=false, accountStatus=ACTIVE (standard registration, not ghost)
        UserAccount userAccount = UserAccount.builder()
                .email(dto.getEmail())
                .fullName(dto.getFullName())
                .phone(phone)
                // Refactor 2026-04-27: pre-refactor era UserRole.CLIENT. Post-refactor todos
                // los consumers son AccountRole.USER (default). El "ser cliente" deja de ser
                // un rol formal — se infiere por la presencia de ClientProfile.
                .role(AccountRole.USER)
                .emailVerified(false)  // Email verification is separate flow
                .phoneVerified(false)  // Will be set to true on OTP verification
                .phoneVerificationCode(hashedOtp)  // D-SEC-5: bcrypt-hashed, not plaintext
                .phoneVerificationExpiry(expiry)
                .accountStatus(AccountStatus.ACTIVE)  // Standard registration (not ghost)
                .isActive(true)
                // Ley 25.326 Art 5.2: server-side timestamp, never trust client clock for legal proof
                .acceptedTosVersion(dto.getAcceptedTosVersion())
                .acceptedTosAt(consentAt)
                .acceptedPrivacyVersion(dto.getAcceptedPrivacyVersion())
                .acceptedPrivacyAt(consentAt)
                .build();

        userAccount = userAccountRepository.save(userAccount);

        // Create ClientProfile
        ClientProfile clientProfile = ClientProfile.builder()
                .userAccount(userAccount)
                .fullName(dto.getFullName())
                .phone(phone)
                .build();
        clientProfileRepository.save(clientProfile);

        // Send OTP via WhatsApp
        try {
            otpService.sendOtp(phone, otpCode);
        } catch (Exception e) {
            log.error("[ConsumerAuth] Failed to send OTP to phone ending in {}: {}",
                    maskPhone(phone), e.getMessage());
            throw new InvalidEntityException("OTP",
                    "No pudimos enviar el código de verificación. Intentá nuevamente en unos minutos.");
        }

        log.info("[ConsumerAuth] Consumer registration started for userId={}, phone ending in {}",
                userAccount.getId(), maskPhone(phone));

        return ConsumerRegisterStartDTO.builder()
                .otpSentChannel(otpService.getProviderName())
                .expiresInSeconds(OTP_EXPIRY_MINUTES * 60)
                .build();
    }

    @Override
    @Transactional
    public LoginResponseDTO verifyOtp(ConsumerVerifyOtpDTO dto) {
        String phone = validateAndNormalizePhone(dto.getPhone());

        // BP-03 2026-04-20: Generic error message for all OTP failure paths to prevent
        // user enumeration (CWE-204). Internally still log the real reason.
        // All three failure cases (no account / wrong code / expired) return the same message.
        final String GENERIC_OTP_ERROR = "Código o teléfono inválido. Verificá los datos.";

        // Find user by phone — generic message prevents phone enumeration (BP-03)
        // H-3 (2026-05-11): si el teléfono no existe, ejecutamos un bcrypt dummy para equalizar
        // tiempos de respuesta con la rama "OTP incorrecto" (~150ms bcrypt) y así eliminar el
        // timing oracle. Sin este dummy, "phone no existe" retorna en ~1ms mientras "OTP malo"
        // tarda ~150ms — diferencia medible que permite enumerar teléfonos registrados.
        // El dummyOtpHash se pre-computa lazy en primer request (no en static initializer porque
        // PasswordEncoder es inyectado por Spring, no disponible en tiempo de carga de clase).
        java.util.Optional<UserAccount> maybeUser = userAccountRepository.findByPhone(phone);
        if (maybeUser.isEmpty()) {
            // Always-do-the-work: forzar timing equivalente a "OTP incorrecto"
            if (dummyOtpHash == null) {
                // Lazy init thread-safe por doble check — el peor caso es 2 hashes en arranque, sin impacto
                synchronized (this) {
                    if (dummyOtpHash == null) {
                        dummyOtpHash = passwordEncoder.encode("000000");
                    }
                }
            }
            // otpCode es @NotBlank en DTO — nunca null aquí, pero usamos "" como fallback
            // defensivo para que BCrypt no lance NPE si el DTO bypasara la validación por algún motivo.
            String otpForDummy = dto.getOtpCode() != null ? dto.getOtpCode() : "";
            passwordEncoder.matches(otpForDummy, dummyOtpHash);  // consume ~150ms
            log.warn("[ConsumerAuth] verifyOtp — phone not found: {}", maskPhone(phone));
            throw new InvalidEntityException("OTP", GENERIC_OTP_ERROR);
        }
        UserAccount userAccount = maybeUser.get();

        // Check OTP expiry — generic message (BP-03)
        if (userAccount.getPhoneVerificationExpiry() == null ||
                userAccount.getPhoneVerificationExpiry().isBefore(TimezoneUtils.nowDateTimeFallback())) {
            // Clear expired OTP
            userAccount.setPhoneVerificationCode(null);
            userAccount.setPhoneVerificationExpiry(null);
            userAccountRepository.save(userAccount);
            log.warn("[ConsumerAuth] Expired OTP for phone ending in {}", maskPhone(phone));
            throw new InvalidEntityException("OTP", GENERIC_OTP_ERROR);
        }

        // D-SEC-5: Verify OTP against bcrypt-hashed phoneVerificationCode
        if (!passwordEncoder.matches(dto.getOtpCode(), userAccount.getPhoneVerificationCode())) {
            // BP-02 2026-04-20: Clear OTP after first wrong attempt to prevent brute-force
            // across the 10-min OTP window. Comment previously stated this intent but code
            // never executed the clear — now aligned with stated security policy.
            // BP-03: same generic error message (anti-enumeration)
            userAccount.setPhoneVerificationCode(null);
            userAccount.setPhoneVerificationExpiry(null);
            userAccountRepository.save(userAccount);
            log.warn("[ConsumerAuth] Wrong OTP for phone ending in {} — OTP cleared", maskPhone(phone));
            throw new InvalidEntityException("OTP", GENERIC_OTP_ERROR);
        }

        // BP-07 2026-04-20: Capture lastLoginAt BEFORE update to detect first-time verification.
        // lastLoginAt == null ↔ this is the very first OTP the consumer has ever verified.
        // Welcome email must only fire on first verify, not on every subsequent OTP re-login.
        boolean isFirstVerification = (userAccount.getLastLoginAt() == null);

        // Set phoneVerified=true, clear OTP
        userAccount.setPhoneVerified(true);
        userAccount.setPhoneVerificationCode(null);
        userAccount.setPhoneVerificationExpiry(null);
        userAccount.setLastLoginAt(TimezoneUtils.nowDateTimeFallback());
        userAccount = userAccountRepository.save(userAccount);

        // Find ClientProfile
        ClientProfile clientProfile = clientProfileRepository.findByUserAccount(userAccount)
                .orElseThrow(() -> new InvalidEntityException("ClientProfile",
                        "Perfil de cliente no encontrado"));

        // Refactor 2026-04-27: nueva firma generateToken — accountRole + companies[].
        // Los consumers no participan en empresas (companies vacío). Si en el futuro un
        // consumer es invitado como PROFESSIONAL/SUPERVISOR/OWNER, ese flow asigna el
        // UserRoleAssignment correspondiente y el próximo login va a poblar companies[].
        String accessToken = jwtService.generateToken(
                userAccount.getId(),
                userAccount.getEmail(),
                userAccount.getRole(),
                java.util.List.<CompanyRoleEntry>of(),
                clientProfile.getId()
        );

        // Generate refresh token
        RefreshToken refreshToken = refreshTokenService.createRefreshToken(userAccount);

        log.info("[ConsumerAuth] OTP verified for userId={}, phone ending in {}",
                userAccount.getId(), maskPhone(phone));

        // BP-07 2026-04-20: Only send welcome email on first-time OTP verification.
        // Returning consumers (lastLoginAt was set) re-verify for login — they must NOT receive
        // a second "¡Bienvenido/a!" email on every re-login (CWE-840 business logic error).
        if (isFirstVerification) {
            emailNotificationService.sendConsumerWelcome(userAccount.getEmail(), userAccount.getFullName());
        }

        return LoginResponseDTO.builder()
                .token(accessToken)
                .refreshToken(refreshToken.getToken())
                .userId(userAccount.getId())
                .email(userAccount.getEmail())
                // Refactor 2026-04-27: role → accountRole + companies[] (vacío para consumers).
                .accountRole(userAccount.getRole())
                .companies(java.util.List.of())
                .profileId(clientProfile.getId())
                .build();
    }

    // ==================== PRIVATE HELPERS ====================

    /**
     * MF-1: Rate limiter per phone (not per IP) to prevent OTP bombing cross-IP.
     *
     * Pattern R-19: Each phone gets its own Bucket from a Supplier, not a shared singleton.
     * Limit: 3 OTP requests per hour.
     *
     * @throws InvalidEntityException if rate limit exceeded
     */
    private void checkOtpRateLimit(String phone) {
        // R-19 / SEC-03: Caffeine.get() — per-phone bucket, LRU+TTL eviction.
        // No nuclear clear: entries expire individually after 1h (matches refill window).
        Bucket bucket = otpRateLimitCache.get(phone, k ->
                Bucket.builder()
                        .addLimit(Bandwidth.classic(3, Refill.intervally(3, Duration.ofHours(1))))
                        .build()
        );

        if (!bucket.tryConsume(1)) {
            log.warn("[ConsumerAuth] OTP rate limit exceeded for phone ending in {}", maskPhone(phone));
            throw new InvalidEntityException("OTP",
                    "Superaste el límite de códigos por hora. Intentá nuevamente en 60 minutos.");
        }
    }

    /**
     * Validates and normalizes phone to E.164 format using libphonenumber.
     *
     * @throws InvalidEntityException if phone is invalid
     */
    private String validateAndNormalizePhone(String phone) {
        PhoneNumberUtil phoneUtil = PhoneNumberUtil.getInstance();
        try {
            Phonenumber.PhoneNumber numberProto = phoneUtil.parse(phone, "AR");
            if (!phoneUtil.isValidNumber(numberProto)) {
                throw new InvalidEntityException("Phone",
                        "El número de teléfono no es válido");
            }
            return phoneUtil.format(numberProto, PhoneNumberUtil.PhoneNumberFormat.E164);
        } catch (NumberParseException e) {
            throw new InvalidEntityException("Phone",
                    "El número de teléfono no es válido. Usá el formato internacional (+54...)");
        }
    }

    /**
     * Generates a secure 6-digit OTP.
     */
    private String generateOtp() {
        int otp = SECURE_RANDOM.nextInt(900000) + 100000;  // 100000-999999
        return String.valueOf(otp);
    }

    /**
     * Masks phone for logging (PII protection).
     */
    private String maskPhone(String phone) {
        if (phone == null || phone.length() < 4) {
            return "****";
        }
        return "***" + phone.substring(phone.length() - 4);
    }
}
