package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.dto.company.settings.CoordinatorSendCodeResponse;
import com.vinda.vinda.model.dto.company.settings.CoordinatorVerifyCodeResponse;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.CoordinatorWhatsappVerificationToken;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.entity.UserRoleAssignment;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.CoordinatorWhatsappVerificationTokenRepository;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.repository.UserRoleAssignmentRepository;
import com.vinda.vinda.service.CoordinatorWhatsappVerifyService;
import com.vinda.vinda.service.WhatsAppMessageService;
import com.vinda.vinda.utils.TimezoneUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

/**
 * Implementación de la verificación del WhatsApp del coordinador via OTP Meta Cloud API.
 * Q-Coordinator-Verify 2026-05-29.
 *
 * Pattern espejo de EmailVerificationServiceImpl pero:
 *   - Discriminador company_id (no user_id).
 *   - Channel WhatsApp (WhatsAppMessageService.sendTextMessage) — NO mail.
 *   - TTL 10 min (vs 15 mail) — costo Meta + UX.
 *   - Sin reset cooldown 1h (V1.0 simple; rate-limit hour queda como TODO M-08).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CoordinatorWhatsappVerifyServiceImpl implements CoordinatorWhatsappVerifyService {

    private static final int CODE_TTL_MINUTES = 10;
    private static final int MAX_ATTEMPTS = 5;
    private static final int RESEND_COOLDOWN_SECONDS = 60;
    /** Regex E.164: + seguido de 7-15 dígitos. Espejo de Company.validateBookingWindow. */
    private static final String E164_REGEX = "\\+[0-9]{7,15}";

    private final CoordinatorWhatsappVerificationTokenRepository tokenRepo;
    private final UserRoleAssignmentRepository roleAssignmentRepo;
    private final UserAccountRepository userRepo;
    private final CompanyRepository companyRepo;
    private final WhatsAppMessageService whatsAppMessageService;
    private final SecureRandom secureRandom = new SecureRandom();

    /**
     * Si TRUE y no hay config Meta cargada → auto-verifica sin mandar WA (dev mode).
     * Default FALSE (producción real). En dev/test setear true para flow sin Meta.
     * Espejo de EmailVerificationServiceImpl que auto-verifica si SMTP no configurado.
     */
    @Value("${vinda.coordinator-verify.dev-auto:false}")
    private boolean devAutoVerify;

    @Override
    @Transactional
    public CoordinatorSendCodeResponse sendCode(Company company, Long userId, String phoneOverride) {
        // 1. Validar candidato: el userId debe ser OWNER o SUPERVISOR activo de ESA empresa.
        //    Sin esta validación: IDOR — owner de empresa A podría asignar coordinator de B.
        UserRoleAssignment candidateAssignment = roleAssignmentRepo
                .findCoordinatorCandidatesByCompany(company)
                .stream()
                .filter(ura -> ura.getUserAccount().getId().equals(userId))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "El usuario seleccionado no es OWNER ni SUPERVISOR activo de esta empresa"));

        UserAccount candidate = candidateAssignment.getUserAccount();

        // 2. Resolver teléfono: phoneOverride si vino + es válido E.164, sino User.phone.
        //    Si ninguno es E.164 → error (no podemos mandar WA).
        String phoneE164 = resolvePhone(phoneOverride, candidate.getPhone());
        if (phoneE164 == null) {
            throw new IllegalArgumentException(
                    "El coordinador seleccionado no tiene WhatsApp cargado. Ingresá un número en formato +5491112345678.");
        }

        // 3. Cooldown check: si hay token activo creado hace < 60s, bloqueamos resend.
        //    Layer UX para evitar spam click. Cost-protection real son los rate-limits Meta.
        Optional<CoordinatorWhatsappVerificationToken> existing = tokenRepo.findActiveByCompany(company);
        if (existing.isPresent()) {
            CoordinatorWhatsappVerificationToken prev = existing.get();
            LocalDateTime now = TimezoneUtils.nowDateTimeFallback();
            long secondsSinceLast = ChronoUnit.SECONDS.between(prev.getCreatedAt(), now);
            if (secondsSinceLast < RESEND_COOLDOWN_SECONDS) {
                long remaining = RESEND_COOLDOWN_SECONDS - secondsSinceLast;
                return new CoordinatorSendCodeResponse(
                        "COOLDOWN",
                        maskPhone(phoneE164),
                        (int) remaining,
                        prev.getExpiresAt()
                );
            }
        }

        // 4. Borrar tokens previos (defensive — siempre 0 o 1 activos en steady state).
        //    El delete cascade del FK al borrar Company también limpia esto.
        tokenRepo.deleteAllByCompany(company);

        // 5. Generar código 6 dígitos numéricos (uniform random, NOT String.format de int).
        //    Usar SecureRandom + leading-zero-safe formatting.
        String code = generateSixDigitCode();
        String tokenHash = sha256Hex(code);

        // 6. Persistir token.
        LocalDateTime now = TimezoneUtils.nowDateTimeFallback();
        CoordinatorWhatsappVerificationToken token = CoordinatorWhatsappVerificationToken.builder()
                .company(company)
                .tokenHash(tokenHash)
                .phoneE164(phoneE164)
                .userId(userId)
                .expiresAt(now.plusMinutes(CODE_TTL_MINUTES))
                .attempts(0)
                .build();
        tokenRepo.save(token);

        // 7. Mandar WA. Si Meta no está configurado y dev-auto está activo, auto-verify
        //    (espejo EmailVerificationServiceImpl pattern para dev sin SMTP).
        //    Si Meta está configurado, sendTextMessage no tira excepción incluso si Meta
        //    devuelve 4xx (loguea, suma counter). El owner verá COOLDOWN/SENT en el response
        //    igual; si el WA no llegó, va a tener que esperar TTL y pedir resend.
        if (devAutoVerify) {
            log.warn("[CoordinatorVerify][DEV] Auto-verify ENABLED — code for company {} is: {} (NO WA sent)",
                    company.getId(), code);
        } else {
            // R-46: mensaje plain text + corto. NO usar template Meta porque
            // (a) el template "vinda_coordinator_verify" no existe aún en Meta Console (TODO CEO);
            // (b) plain text funciona en sandbox + ventana 24h post-interaction;
            // (c) si falla (re-engagement required), WhatsAppMessageService loguea + counter
            //     y el owner verá que el WA no llegó (debe resend o cambiar template).
            String message = String.format(
                    "Hola! Tu código de verificación VINDA es: %s\n\n" +
                    "Vence en %d minutos. No lo compartas con nadie.\n\n" +
                    "Si no pediste este código, ignorá este mensaje.",
                    code, CODE_TTL_MINUTES);
            // sendTextMessage NO tira excepción — fail-soft con log + counter.
            whatsAppMessageService.sendTextMessage(stripPlusForMeta(phoneE164), message);
        }

        log.info("[CoordinatorVerify] OTP enviado para company={}, candidate userId={}, maskedPhone={}",
                company.getId(), userId, maskPhone(phoneE164));

        return new CoordinatorSendCodeResponse(
                "SENT",
                maskPhone(phoneE164),
                RESEND_COOLDOWN_SECONDS,
                token.getExpiresAt()
        );
    }

    @Override
    @Transactional
    public CoordinatorVerifyCodeResponse verifyCode(Company company, String code) {
        // 1. Buscar token activo de la empresa.
        CoordinatorWhatsappVerificationToken token = tokenRepo.findActiveByCompany(company)
                .orElseThrow(() -> new IllegalArgumentException(
                        "No hay código activo. Pedí uno nuevo."));

        // 2. Expirado?
        if (token.isExpired()) {
            throw new IllegalStateException("El código venció. Pedí uno nuevo.");
        }

        // 3. Max attempts? (defensive — token quemado nunca debería retornar findActive,
        //    pero igual chequeamos por simetría con email pattern).
        if (token.getAttempts() != null && token.getAttempts() >= MAX_ATTEMPTS) {
            // Marcar burned para que la próxima búsqueda no lo retorne.
            token.setUsedAt(TimezoneUtils.nowDateTimeFallback());
            tokenRepo.save(token);
            throw new IllegalArgumentException(
                    "Demasiados intentos fallidos. Pedí un código nuevo.");
        }

        // 4. Comparar hash. SHA-256 de input vs persistido. NO usar Objects.equals para timing —
        //    pero MessageDigest.isEqual es constant-time vs String.equals que NO lo es.
        //    Trade-off acá: estamos comparando HEX strings (cada char es 4 bits), un timing leak
        //    de String.equals filtra 0-1 bit por iteración. En el peor caso un atacante puede
        //    derivar la longitud (siempre 64) pero NO el contenido porque sha256 colisiona.
        //    Usamos MessageDigest.isEqual igual para defensa en profundidad.
        String inputHash = sha256Hex(code);
        boolean codeMatches = MessageDigest.isEqual(
                inputHash.getBytes(StandardCharsets.UTF_8),
                token.getTokenHash().getBytes(StandardCharsets.UTF_8)
        );

        if (!codeMatches) {
            // Incrementar attempts + persistir.
            token.setAttempts(token.getAttempts() + 1);
            tokenRepo.save(token);
            int remaining = MAX_ATTEMPTS - token.getAttempts();
            if (remaining <= 0) {
                throw new IllegalArgumentException(
                        "Código incorrecto. Demasiados intentos — pedí un código nuevo.");
            }
            throw new IllegalArgumentException(
                    String.format("Código incorrecto. Te quedan %d intento%s.",
                            remaining, remaining == 1 ? "" : "s"));
        }

        // 5. Código correcto. Marcar token usado + persistir Company.
        token.setUsedAt(TimezoneUtils.nowDateTimeFallback());
        tokenRepo.save(token);

        UserAccount candidate = userRepo.findById(token.getUserId())
                .orElseThrow(() -> new IllegalStateException(
                        "El candidato del token ya no existe en la base de datos"));

        // 6. Persistir en Company.
        //    R-46: NO sobreescribimos coordinatorName si ya estaba seteado por el owner
        //    manualmente (puede haber puesto "Andy" en lugar del User.fullName "Andrés Pérez").
        //    Si está vacío → autopopulamos con User.fullName.
        if (company.getCoordinatorName() == null || company.getCoordinatorName().isBlank()) {
            company.setCoordinatorName(candidate.getFullName());
        }
        company.setCoordinatorUserId(token.getUserId());
        company.setCoordinatorWhatsapp(token.getPhoneE164());
        company.setCoordinatorWhatsappVerified(true);
        companyRepo.save(company);

        log.info("[CoordinatorVerify] OTP confirmado: company={}, coordinator userId={}, name={}",
                company.getId(), token.getUserId(), company.getCoordinatorName());

        return new CoordinatorVerifyCodeResponse(
                true,
                company.getCoordinatorName(),
                true,
                company.getCoordinatorUserId(),
                true
        );
    }

    // ── Helpers ─────────────────────────────────────────────────────────────────

    /**
     * Devuelve phoneOverride (trim) si no es null/blank AND matches E.164.
     * Sino fallback a userPhone si matches E.164. Sino null.
     */
    private String resolvePhone(String override, String userPhone) {
        if (override != null && !override.isBlank()) {
            String trimmed = override.trim();
            if (trimmed.matches(E164_REGEX)) return trimmed;
            // Override inválido → no caer al fallback (el owner quiso ese número, le devolvemos error).
            throw new IllegalArgumentException(
                    "El WhatsApp debe estar en formato +5491112345678");
        }
        if (userPhone != null && !userPhone.isBlank()) {
            String trimmed = userPhone.trim();
            if (trimmed.matches(E164_REGEX)) return trimmed;
        }
        return null;
    }

    /**
     * Meta Cloud API espera "to" sin el "+" leading.
     * Ej "+5491112345678" → "5491112345678".
     */
    private String stripPlusForMeta(String e164Phone) {
        return e164Phone.startsWith("+") ? e164Phone.substring(1) : e164Phone;
    }

    /**
     * Genera código 6 dígitos uniforme (000000-999999) con leading zeros.
     * SecureRandom.nextInt(1_000_000) → 0..999_999. String.format %06d preserva ceros.
     */
    private String generateSixDigitCode() {
        int n = secureRandom.nextInt(1_000_000);
        return String.format("%06d", n);
    }

    /**
     * Hex string SHA-256 de input. Espejo del helper de EmailVerificationServiceImpl
     * (mantenido in-line acá para no acoplar servicios y mantener cohesión local).
     */
    private String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(64);
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 is in every Java stdlib — esta excepción jamás ocurre.
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    /**
     * Enmascara teléfono para devolver al frontend. Ej "+5491112345678" → "+549*****5678".
     * Espejo del masking de WhatsAppMessageService pero conserva prefijo país + last4.
     */
    private String maskPhone(String phone) {
        if (phone == null || phone.length() < 8) return "***";
        // 4 chars iniciales (+549) + asteriscos + last 4 chars.
        String head = phone.substring(0, Math.min(4, phone.length() - 4));
        String tail = phone.substring(phone.length() - 4);
        return head + "*****" + tail;
    }
}
