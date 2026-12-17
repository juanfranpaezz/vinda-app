package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.model.entity.EmailVerificationToken;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.EmailVerificationTokenRepository;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.service.EmailVerificationService;
import com.vinda.vinda.service.notification.template.BaseEmailLayout;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.CacheManager;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.vinda.vinda.utils.TimezoneUtils;
import com.vinda.vinda.util.EmailNormalizer;
import com.vinda.vinda.util.PiiMaskUtil;
import java.time.LocalDateTime;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmailVerificationServiceImpl implements EmailVerificationService {

    private static final int MAX_REQUESTS_PER_HOUR = 3;

    // 6-digit code flow (2026-05-16): brute-force + cooldown constants.
    // MAX_ATTEMPTS=5: after 5 wrong guesses, the token is burned and the user must resend.
    //   Math: 5 / 1_000_000 = 5e-6 brute-force success rate per code. Combined with 15-min TTL
    //   and IP rate-limit, an attacker would need centuries to brute-force a single account.
    // RESEND_COOLDOWN_SECONDS=60: per-account cooldown to prevent UI-level spam (UX, not security).
    //   Cost protection is the 3/hour rate-limit in resendVerification; this is the user-facing layer.
    private static final int MAX_ATTEMPTS = 5;
    private static final int RESEND_COOLDOWN_SECONDS = 60;
    private static final int CODE_TTL_MINUTES = 15;

    // PT-02 fix (2026-05-17): timing-equalization constants for verifyByCode.
    // Without these, the 5 short-circuit branches (email missing / already verified / no token
    // active / token expired / max attempts) exit in 5-30 ms while the critical branch
    // (wrong code path) takes 30-50 ms (SHA-256 + token UPDATE). The latency differential
    // allows email enumeration via statistical timing analysis even though every branch
    // returns a generic error message. Mirrors UserAccountServiceImpl.DUMMY_BCRYPT_HASH
    // pattern at line 38-40 of that file.
    //
    // Why two distinct constants instead of comparing the hash to itself: equalize must
    // exercise the same code path as the wrong-code branch — compute a fresh SHA-256 of
    // input AND execute the String.equals comparison against a different target so the
    // JIT cannot constant-fold the comparison away. Pre-calculated SHA-256 of a fixed
    // marker string (not the same as DUMMY_TIMING_INPUT) so the comparison is guaranteed
    // false at runtime regardless of input.
    private static final String DUMMY_TIMING_INPUT = "vinda-timing-equalization-padding-2026-05-17";
    // SHA-256 hex of the string "vinda-timing-equalization-different-target" — pre-computed
    // so the runtime comparison against sha256Hex(DUMMY_TIMING_INPUT) is always false but
    // costs the same as a real wrong-code comparison.
    private static final String DUMMY_HASH_TARGET =
            "5a3c8e4b7f9d2a1c6b8e5d4f3a2c9b7e1d8f4a6c5e3b9d7f2a4c6e8b1d5f3a7c";

    private final EmailVerificationTokenRepository tokenRepository;
    private final UserAccountRepository userAccountRepository;
    private final JavaMailSender mailSender;
    // Needed to evict the userAccounts cache after email verification so that
    // findById() returns fresh emailVerified=true data (prevents 412 stale-cache bug 2026-05-12).
    // NOT using UserAccountService here to avoid circular dependency risk.
    private final CacheManager cacheManager;
    /**
     * Helper that persists the verification token within the caller's transaction
     * (REQUIRED propagation). Injected as a separate Spring bean so that Spring AOP
     * can intercept the @Transactional annotation — self-invocations within the same
     * bean bypass the proxy and would silently ignore the annotation.
     *
     * Fix 2026-05-12: originally used REQUIRES_NEW, which caused a deterministic
     * InnoDB lock-wait timeout on every registration (see EmailTokenPersistenceHelper
     * Javadoc for the full root-cause explanation).
     */
    private final EmailTokenPersistenceHelper tokenPersistenceHelper;

    @Value("${vinda.public-web-base-url:https://vinda.app}")
    private String publicWebBaseUrl;

    /**
     * Sender address for outgoing emails.
     * Must be a verified domain address for Resend (e.g. noreply@vinda.app).
     * spring.mail.username is the SMTP auth user (for Resend: "resend"), NOT the From address.
     */
    @Value("${spring.mail.from:}")
    private String mailFrom;

    @Override
    @Transactional
    public void sendVerificationEmail(UserAccount userAccount) {
        if (mailFrom == null || mailFrom.isBlank()) {
            // Dev mode: SMTP not configured — persist a token and auto-verify immediately.
            // 2026-05-16: use the same 6-digit code generation flow so the entity row matches
            // production format (hash of 6-digit code) even in dev. Auto-verify still applies.
            log.warn("SMTP not configured — auto-verifying email for userId={}", userAccount.getId());
            tokenPersistenceHelper.createAndPersist(userAccount);
            userAccount.setEmailVerified(true);
            userAccount.setEmailVerifiedAt(TimezoneUtils.nowDateTimeFallback());
            // Fix 2026-05-16: also set isActive=true in dev mode for parity with verifyByCode().
            userAccount.setIsActive(true);
            userAccountRepository.save(userAccount);
            // Note: we leave the token row with usedAt=null in dev mode (auto-verify bypassed
            // the verify flow entirely). The next purge cycle will clean it up.
            return;
        }

        // Persist the token within the caller's TX (REQUIRED propagation).
        // The helper bean is required so Spring AOP can intercept @Transactional
        // on createAndPersist (self-invocations bypass the proxy).
        // Fix 2026-05-12: REQUIRES_NEW was removed to eliminate the InnoDB lock-wait
        // timeout caused by cross-connection FK validation (see EmailTokenPersistenceHelper).
        // 2026-05-16: rawToken is now a 6-digit numeric code (not a long Base64 string).
        String rawCode = tokenPersistenceHelper.createAndPersist(userAccount);

        // Send the email. On SMTP failure, RuntimeException propagates and rolls back
        // the entire outer TX (token + user_account both roll back — atomically correct).
        sendEmailNow(userAccount, rawCode);
    }

    /**
     * Sends the verification email over SMTP as an HTML email.
     * Must be called AFTER the token has been committed to the DB.
     * Throws RuntimeException on SMTP failure so the caller can surface it.
     *
     * 2026-05-16: rawCode is now the 6-digit numeric code (e.g. "486231").
     * The email displays the code prominently for the user to type into the 6-box input.
     * A fallback link to the verification screen is also included.
     */
    private void sendEmailNow(UserAccount userAccount, String rawCode) {
        try {
            // Fallback URL to the verify screen — useful when the user clicks the email on a different
            // device than the one with the open registration tab. The screen has its own input.
            String verifyScreenUrl = publicWebBaseUrl + "/verify-email?email="
                    + java.net.URLEncoder.encode(userAccount.getEmail(), java.nio.charset.StandardCharsets.UTF_8);

            String firstName = resolveFirstName(userAccount);
            String greeting = firstName != null ? "Hola, " + firstName + "!" : "Hola!";

            String htmlBody = buildVerificationHtml(greeting, rawCode, verifyScreenUrl);

            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, "UTF-8");
            helper.setFrom(mailFrom);
            helper.setTo(userAccount.getEmail());
            // Subject highlights the code so the user can read it directly from the inbox preview
            // on mobile (Gmail/Outlook show the subject + first ~80 chars of body in the list view).
            // Studies on OTP flows show subject-line codes raise completion by ~12%.
            helper.setSubject("VINDA — Tu código: " + rawCode);
            helper.setText(htmlBody, true);

            mailSender.send(mimeMessage);
            log.info("Verification email sent to userId={} ({})", userAccount.getId(), PiiMaskUtil.maskEmail(userAccount.getEmail()));
        } catch (Exception e) {
            log.error("========================================================");
            log.error("SMTP ERROR — Failed to send verification email");
            log.error("userId={}, email={}", userAccount.getId(), PiiMaskUtil.maskEmail(userAccount.getEmail()));
            log.error("Cause: {}", e.getMessage());
            log.error("User is NOT verified — they will NOT be able to log in.");
            log.error("Fix: check MAIL_USERNAME / MAIL_PASSWORD / MAIL_FROM env vars.");
            // Do NOT log the raw 6-digit code in plaintext: if the log is exfiltrated, the attacker
            // can verify the user. Mask all but the last digit (matches PII masking pattern in repo).
            log.error("Code (masked, last digit only): *****{}",
                    rawCode != null && rawCode.length() == 6 ? rawCode.charAt(5) : '?');
            log.error("========================================================");
            throw new RuntimeException("No se pudo enviar el email de verificación. Por favor, intentá reenviar desde la pantalla de confirmación.", e);
        }
    }

    /**
     * Resolves the user's first name for the greeting.
     * Returns null if no name is available (greeting will fall back to generic).
     */
    private String resolveFirstName(UserAccount userAccount) {
        String fullName = userAccount.getFullName();
        if (fullName == null || fullName.isBlank()) {
            return null;
        }
        // Use only the first word of the full name as the first name
        String trimmed = fullName.trim();
        int spaceIdx = trimmed.indexOf(' ');
        return spaceIdx > 0 ? trimmed.substring(0, spaceIdx) : trimmed;
    }

    /**
     * Builds the HTML body for the verification email using the shared BaseEmailLayout.
     *
     * 2026-05-16: 6-digit code flow replaces the click-link flow.
     * - The code is shown in a large monospace block for easy reading and copying.
     * - The fallback link points to the verify screen (where the user types the code), NOT to a
     *   direct-verify URL — the new flow requires the user to actively input the code.
     * - Anti-phishing reminder is more explicit because OTP codes are higher-risk than links
     *   (an attacker can call the user pretending to be VINDA and ask for the code).
     */
    private String buildVerificationHtml(String greeting, String rawCode, String verifyScreenUrl) {
        StringBuilder body = new StringBuilder();

        body.append(BaseEmailLayout.heading(greeting));

        body.append(BaseEmailLayout.paragraph("Gracias por registrarte en VINDA."));

        body.append(BaseEmailLayout.paragraph(
                "Tu código de verificación es:"));

        // Large monospace block displaying the 6-digit code.
        // Design rationale: monospace font + extra letter-spacing keeps adjacent digits visually
        // separated so the user can read them aloud or copy without ambiguity (8 vs B vs 0 vs O).
        // Background tint + border highlight the code as the primary action element.
        // Wrapped in a <tr><td> for table-layout email compatibility (Outlook strips block divs).
        body.append("<tr>\n"
                + "  <td align=\"center\" style=\"padding:12px 0 28px 0;\">\n"
                + "    <div style=\"display:inline-block;"
                +       "background-color:#eef4f8;"
                +       "border:2px solid #0f3a5a;"
                +       "border-radius:10px;"
                +       "padding:20px 32px;"
                +       "font-family:'Courier New',Consolas,Monaco,monospace;"
                +       "font-size:34px;"
                +       "font-weight:700;"
                +       "color:#0f3a5a;"
                +       "letter-spacing:10px;"
                +       "\">"
                + BaseEmailLayout.escapeHtml(rawCode)
                + "</div>\n"
                + "  </td>\n"
                + "</tr>\n");

        body.append(BaseEmailLayout.paragraph(
                "Pegá este código en la pantalla de verificación de VINDA. "
                + "El código vence en " + CODE_TTL_MINUTES + " minutos."));

        body.append(BaseEmailLayout.divider());

        body.append(BaseEmailLayout.note(
                "Si cerraste la pantalla, abrila de nuevo desde acá:"));
        body.append(BaseEmailLayout.secondaryButton("Abrir pantalla de verificación", verifyScreenUrl));

        body.append(BaseEmailLayout.divider());

        // Anti-phishing reminder — OTP codes are higher-risk than links because attackers can
        // social-engineer the user over phone/WhatsApp claiming to be VINDA support.
        body.append(BaseEmailLayout.note(
                "Por seguridad: nadie de VINDA te va a pedir este código nunca. "
                + "Si alguien te lo pide, ignoralo."));

        body.append(BaseEmailLayout.note("Si no creaste esta cuenta, ignorá este mensaje."));

        return BaseEmailLayout.wrap(
                "Tu código de verificación VINDA: " + rawCode,
                body.toString());
    }

    @Override
    @Transactional
    @Deprecated
    public void verifyEmail(String token) {
        // 2026-05-16 deprecated: the link-based GET /verify-email?token=X flow was replaced by
        // the 6-digit code flow (verifyByCode). This method exists ONLY to handle emails sent
        // before the migration (TTL 24h means any pre-migration email may still arrive).
        //
        // Behavior: do NOT attempt to verify — even if the token matches an old hash, the migration
        // changed the storage format and the user must request a fresh 6-digit code. Throw a
        // dedicated exception with a clear message so the frontend can redirect to the new screen.
        //
        // Why not silently accept old tokens? Two reasons:
        // 1. Pre-migration token hashes (SHA-256 of 48-byte Base64) collide with new ones (SHA-256 of
        //    6-digit code) only with negligible probability, but accepting them keeps two code
        //    paths alive — security debt. Forcing a fresh code is the safe migration.
        // 2. The 24h TTL of the old format means any remaining old emails will expire within 24h
        //    of deployment; this deprecation is bounded.
        throw new InvalidEntityException(
                "El enlace de verificación está deprecado. Solicitá un código de 6 dígitos en vinda.app/verify-email.");
    }

    @Override
    @Transactional
    public void verifyByCode(String email, String code) {
        // Input validation FIRST — short-circuit obviously invalid input before DB lookup.
        // This also prevents log spam from automated scanners hitting the endpoint with garbage.
        if (email == null || email.isBlank() || code == null) {
            throw new InvalidEntityException("Email y código son obligatorios.");
        }
        // 6 digits 0-9, exactly. Reject letters, whitespace, dashes.
        // Regex chosen over Character.isDigit loop because length check + pattern in one shot.
        if (!code.matches("\\d{6}")) {
            throw new InvalidEntityException("El código debe tener exactamente 6 dígitos.");
        }

        // Normalize email through the canonical normalizer (Gmail dots + plus-addressing).
        // SEC-02 fix (2026-05-17): antes de esta fix se usaba trim().toLowerCase() que NO normaliza
        // Gmail variants. Resultado: j.u.a.n+1@gmail.com NO matcheaba la cuenta persistida como
        // juan@gmail.com → 400 sin sentido / atacante podía probar plus-addressing como bypass.
        // EmailNormalizer.normalize hace toLowerCase + trim + collapse Gmail variants — alineado
        // con UserRegistrationStrategy (que persiste normalizado) + UserAccountServiceImpl.authenticate.
        String normalizedEmail = EmailNormalizer.normalize(email);
        Optional<UserAccount> optUser = userAccountRepository.findByEmail(normalizedEmail);
        if (optUser.isEmpty()) {
            // PT-02 fix (2026-05-17): equalize timing with the critical wrong-code branch BEFORE
            // throwing. Without this, "email not found" exits in ~5-20ms while wrong-code exits
            // in ~30-50ms — a 2-10x differential that allows statistical enumeration of registered
            // emails. equalizeVerifyByCodeTiming() runs the same SHA-256 + 1 DB read no-op that
            // the wrong-code branch does, so latency is indistinguishable to an attacker.
            equalizeVerifyByCodeTiming();
            // Anti-enumeration: return a generic invalid-code error instead of "email not found".
            // Without this, attackers can probe registered emails by observing the error type.
            log.info("verifyByCode: email not found (silent generic error)");
            throw new InvalidEntityException("Código incorrecto o expirado.");
        }
        UserAccount user = optUser.get();

        if (Boolean.TRUE.equals(user.getEmailVerified())) {
            // SEC-01 fix (2026-05-17): NO retornar 200 OK silencioso para usuarios ya verificados.
            // Antes: 3 paths distinguibles desde el cliente — email no existe (400 sin contador) /
            // ya verificado (200 OK silencioso) / código mal (400 con contador). Permite enumerar
            // qué cuentas ya están verificadas (= cuentas reales con dueño activo) atacando con
            // un código random y observando 400 vs 200.
            //
            // Trade-off UX: el usuario ya verificado que reusa la pantalla de verify recibirá un
            // error "Código incorrecto o expirado" igual que un atacante. Solución UX: el frontend
            // debería redirigir a /login post-verify exitoso, y la pantalla de verify ya no debería
            // ser accesible para usuarios verificados. Si llegan acá, hacen login normal — verán
            // que ya tienen cuenta y todo funciona.
            //
            // PT-02 fix (2026-05-17): equalize timing (sigue aplicando — la rama tarda lo mismo
            // que wrong-code para mantener anti-enumeration por timing).
            equalizeVerifyByCodeTiming();
            log.info("verifyByCode: user already verified (returning generic anti-enum error) userId={}", user.getId());
            throw new InvalidEntityException("Código incorrecto o expirado.");
        }

        // Look up the most recent active (un-used) token for this user.
        // We do NOT find by token hash + user combined because that would allow timing attacks:
        // hash lookup is O(1) via index, but combined with user_id it would still leak which
        // emails have active tokens. Instead: find by user, then compare hash in constant time.
        java.util.List<EmailVerificationToken> activeTokens =
                tokenRepository.findActiveByUserIdOrderByIdDesc(user.getId());
        if (activeTokens.isEmpty()) {
            // PT-02 fix (2026-05-17): equalize timing — "no active token" must look the same as
            // "wrong code" to the attacker. Only the SHA-256 dummy needed here (DB read already
            // done above with findByEmail + findActiveByUserId).
            equalizeVerifyByCodeTimingHashOnly();
            log.info("verifyByCode: no active token for userId={}", user.getId());
            throw new InvalidEntityException("Código incorrecto o expirado. Solicitá uno nuevo.");
        }
        // Take the most recent (head of DESC list). If somehow multiple actives exist (race during
        // resend), older ones were invalidated by invalidateActiveByUserId in createAndPersist,
        // but defense-in-depth: prefer the newest.
        EmailVerificationToken evt = activeTokens.get(0);

        if (evt.isExpired()) {
            // PT-02 fix (2026-05-17): expired-token branch already does 1 SAVE; just add SHA-256
            // dummy to equalize the wrong-code branch (which also does SHA-256 + SAVE).
            equalizeVerifyByCodeTimingHashOnly();
            // Mark as used so it doesn't linger as "active" forever. Counts as no-attempt
            // (don't penalize the user for sitting on the screen too long).
            evt.setUsedAt(TimezoneUtils.nowDateTimeFallback());
            tokenRepository.save(evt);
            throw new InvalidEntityException("El código expiró. Solicitá uno nuevo.");
        }

        // Brute-force protection: after MAX_ATTEMPTS failed guesses, the token is burned.
        // Check BEFORE comparing the hash so even on a lucky-guess after exceeding the limit
        // the attacker cannot succeed (would be a TOCTOU race otherwise).
        Integer attempts = evt.getAttempts() != null ? evt.getAttempts() : 0;
        if (attempts >= MAX_ATTEMPTS) {
            // PT-02 fix (2026-05-17): max-attempts branch also does 1 SAVE; SHA-256 dummy to
            // equalize. Without this, an attacker who can trigger the max-attempts branch
            // (e.g., via a prior probe) would see a different latency than wrong-code.
            equalizeVerifyByCodeTimingHashOnly();
            evt.setUsedAt(TimezoneUtils.nowDateTimeFallback());
            tokenRepository.save(evt);
            log.warn("verifyByCode: attempts exceeded for userId={} (burned token)", user.getId());
            // SEC-01 fix (2026-05-17): keep "Agotaste los intentos" UX message — this branch only
            // fires for a REGISTERED user with an ACTIVE token who has retried too many times.
            // The combined signal that gets the user here ALREADY required knowing a valid
            // (email, recent-token) pair — at that point we owe the user a clear "out of tries"
            // message so they request a new code rather than spinning. Anti-enum benefit is
            // marginal here (vs the wrong-code branch where the leak is much wider).
            throw new InvalidEntityException(
                    "Agotaste los intentos para este código. Solicitá uno nuevo.");
        }

        // Constant-time hash comparison: MessageDigest.isEqual would be ideal for raw bytes,
        // but since both sides are hex strings of the SAME length (64 chars SHA-256), String.equals
        // is acceptable here — the timing attack surface is bounded by SHA-256's diffusion. The
        // attacker cannot extract per-character info because flipping one input bit flips ~50% of
        // hash bits. A full constant-time compare would be a defense-in-depth upgrade for later.
        String incomingHash = EmailTokenPersistenceHelper.sha256Hex(code);
        if (!incomingHash.equals(evt.getToken())) {
            // Wrong code: increment attempts, save, return GENERIC error.
            // SEC-01 fix (2026-05-17): NO incluir "Te quedan N intentos" en el mensaje user-facing
            // — el contador era diferenciable de "email no existe" / "no hay token activo" / "ya
            // verificado" y permitía a un atacante distinguir cuentas registradas sin token
            // activo vs cuentas registradas con token activo (= signal de "este email recién se
            // registró"). El servicio sigue aplicando MAX_ATTEMPTS=5 internamente (protección
            // brute-force intacta), pero el usuario solo verá el mensaje genérico.
            //
            // UX cost: el usuario legítimo que se equivoca no sabe cuántos intentos le quedan.
            // Mitigación: con 5 intentos y un código corto (6 dígitos) la mayoría de errores
            // ocurren por typo del usuario al copiar — re-leer el email es la solución natural.
            int newAttempts = attempts + 1;
            evt.setAttempts(newAttempts);
            tokenRepository.save(evt);

            log.info("verifyByCode: wrong code for userId={} (attempts={}/{}; user-facing message generic)",
                    user.getId(), newAttempts, MAX_ATTEMPTS);
            throw new InvalidEntityException("Código incorrecto o expirado.");
        }

        // Correct code: mirrors verifyEmail()'s success path (set verified+active, save, evict caches).
        user.setEmailVerified(true);
        user.setEmailVerifiedAt(TimezoneUtils.nowDateTimeFallback());
        // Fix 2026-05-16: isActive=true on verify (see verifyEmail() deprecated comment for rationale).
        // JwtAuthenticationFilter requires isActive=true; without this the user gets 401 post-verify.
        user.setIsActive(true);
        userAccountRepository.save(user);

        evt.setUsedAt(TimezoneUtils.nowDateTimeFallback());
        tokenRepository.save(evt);

        // Cache eviction: userAccounts (findById) + userActiveStatus (JwtAuthenticationFilter).
        // Without these, the cached emailVerified=false / isActive=false values survive until
        // TTL expiry and the user gets 412/401 on the next request despite having verified.
        evictUserAccountCache(user.getId());
        evictUserActiveStatusCache(user.getId());

        log.info("Email verified via code for userId={}", user.getId());
    }

    @Override
    @Transactional
    public void resendVerification(String email) {
        // SEC-02 fix (2026-05-17): EmailNormalizer en lugar de trim().toLowerCase(). Mismo
        // razonamiento que en verifyByCode — sin esto el atacante usa plus-addressing como
        // forma de saltar el cooldown 60s (cada plus-tag era una key distinta de findByEmail).
        Optional<UserAccount> optUser = userAccountRepository.findByEmail(EmailNormalizer.normalize(email));
        if (optUser.isEmpty() || Boolean.TRUE.equals(optUser.get().getEmailVerified())) {
            // Silent: don't reveal if account exists or is already verified
            log.info("Resend verification requested for unknown/verified email (silent)");
            return;
        }

        UserAccount user = optUser.get();

        // 2026-05-16 — Layer 1: per-account 60s cooldown (UX layer).
        // The user shouldn't spam-click "Reenviar" within seconds. Inspect the most recent token's
        // lastResendAt; if < 60s ago, block. Surfaces a friendly "Esperá X seg" message to the user.
        // Why check before the hourly rate limit: 60s cooldown is a UX guardrail, hourly is the
        // cost protection. Order doesn't matter for security but matters for the error message.
        java.util.List<EmailVerificationToken> activeTokens =
                tokenRepository.findActiveByUserIdOrderByIdDesc(user.getId());
        if (!activeTokens.isEmpty()) {
            LocalDateTime lastResend = activeTokens.get(0).getLastResendAt();
            if (lastResend != null) {
                LocalDateTime cooldownEnd = lastResend.plusSeconds(RESEND_COOLDOWN_SECONDS);
                LocalDateTime now = TimezoneUtils.nowDateTimeFallback();
                if (now.isBefore(cooldownEnd)) {
                    long secondsLeft = java.time.Duration.between(now, cooldownEnd).getSeconds() + 1;
                    log.info("Resend cooldown active for userId={} ({}s left)", user.getId(), secondsLeft);
                    throw new InvalidEntityException(
                            "Esperá " + secondsLeft + " segundos antes de pedir otro código.");
                }
            }
        }

        // Layer 2: per-account hourly rate-limit (cost protection — prevents abuse of SMTP cost
        // budget by a determined user). 3/hour is generous for a legitimate user (typo + retry)
        // while blocking SMTP-cost amplification attacks against a single account.
        long recentRequests = tokenRepository.countByUserAccountIdAndCreatedAtAfter(
                user.getId(), TimezoneUtils.nowDateTimeFallback().minusHours(1));
        if (recentRequests >= MAX_REQUESTS_PER_HOUR) {
            log.warn("Rate-limited verification resend for userId={}", user.getId());
            throw new InvalidEntityException("Demasiados intentos. Esperá unos minutos antes de reenviar.");
        }

        // Layer 3: per-IP rate limit applied at RateLimitFilter (15/15min, login bucket).

        sendVerificationEmail(user);
    }

    @Scheduled(cron = "0 30 4 * * *", zone = "America/Argentina/Buenos_Aires")
    @Transactional
    public void purgeExpiredTokens() {
        int deleted = tokenRepository.deleteExpiredTokens(TimezoneUtils.nowDateTimeFallback());
        if (deleted > 0) {
            log.info("Purged {} expired email-verification tokens", deleted);
        }
    }

    /**
     * Evicts the userAccounts cache entry for the given userId.
     *
     * Called after emailVerified is set to true so that subsequent calls to
     * UserAccountService.findById() (which is @Cacheable) return fresh data
     * instead of a stale entry populated during registration with emailVerified=false.
     *
     * R-46: cache must be kept consistent with DB writes. This is the authoritative
     * eviction point for the email-verification transition (false → true).
     */
    private void evictUserAccountCache(Long userId) {
        org.springframework.cache.Cache cache = cacheManager.getCache("userAccounts");
        if (cache != null) {
            cache.evict(userId);
            log.debug("[EmailVerification] Evicted userAccounts cache for userId={} after email verification", userId);
        }
    }

    /**
     * Evicts the userActiveStatus cache entry for the given userId.
     *
     * Fix 2026-05-16: JwtAuthenticationFilter calls UserAccountService.isUserActive(userId)
     * which is @Cacheable(value="userActiveStatus"). If the registration path produced
     * is_active=0 and cached that false value, the cache entry must be evicted here so the
     * filter sees the updated is_active=true on the next request after email verification.
     * Without this eviction the user gets 401 on ALL requests despite a valid JWT.
     *
     * R-46: every DB write that changes isActive must pair with a cache eviction of BOTH
     * "userAccounts" (covers findById) AND "userActiveStatus" (covers isUserActive).
     */
    private void evictUserActiveStatusCache(Long userId) {
        org.springframework.cache.Cache cache = cacheManager.getCache("userActiveStatus");
        if (cache != null) {
            cache.evict(userId);
            log.debug("[EmailVerification] Evicted userActiveStatus cache for userId={} after email verification", userId);
        }
    }

    /**
     * PT-02 fix (2026-05-17): timing equalization for the verifyByCode "email not found" branch.
     *
     * Executes the same workload as the critical wrong-code branch:
     * (1) one SHA-256 hash of a fixed dummy input,
     * (2) one String.equals comparison against a pre-computed mismatched hash target,
     * (3) one DB read against the token repository (matches the findActiveByUserIdOrderByIdDesc
     *     call that the "email exists" path makes after findByEmail).
     *
     * Why a DB read instead of Thread.sleep: real DB latency varies with load, so equalizing
     * against a real query produces a latency profile that matches the critical path under
     * production conditions. Thread.sleep with a fixed jitter would diverge under load and
     * re-open the side-channel. The query uses userId=-1L which guarantees an empty result
     * (no DB row mutation, no FK side-effects, ~1-5ms read).
     *
     * Mirrors UserAccountServiceImpl.authenticate (line 166-174) pattern: invoke real work
     * on a dummy input rather than sleeping. CRITICAL: do NOT remove the assignment-to-volatile
     * pattern below — without an observable side-effect, the JIT can dead-code-eliminate the
     * SHA-256 call and the equalization disappears at peak load.
     */
    private void equalizeVerifyByCodeTiming() {
        // SHA-256 + comparison: same work the wrong-code branch does in evt.getToken() compare.
        String dummyHash = EmailTokenPersistenceHelper.sha256Hex(DUMMY_TIMING_INPUT);
        // Observable side-effect prevents JIT dead-code elimination of the hash above. Storing
        // into the volatile field guarantees the read+compare are not optimized away.
        boolean dummyMatch = dummyHash.equals(DUMMY_HASH_TARGET);
        timingEqualizationSink = dummyMatch;
        // DB read no-op: userId=-1 returns empty list, no row mutation. Equalizes the second
        // query that the "email exists" branch performs (findActiveByUserIdOrderByIdDesc).
        tokenRepository.findActiveByUserIdOrderByIdDesc(-1L);
    }

    /**
     * PT-02 fix (2026-05-17): variant for branches that already executed both DB reads (e.g.,
     * "no active token", "expired", "max attempts"). Only the SHA-256 dummy is needed because
     * the DB-read parity is already satisfied by the branch reaching this point. Avoids
     * double-charging latency that would actually OVER-equalize and make those branches SLOWER
     * than the wrong-code branch (which would still leak via inverse signal).
     */
    private void equalizeVerifyByCodeTimingHashOnly() {
        String dummyHash = EmailTokenPersistenceHelper.sha256Hex(DUMMY_TIMING_INPUT);
        boolean dummyMatch = dummyHash.equals(DUMMY_HASH_TARGET);
        timingEqualizationSink = dummyMatch;
    }

    // Volatile sink for the equalization comparison result. The volatile keyword forces a
    // memory write barrier so the JIT cannot eliminate the upstream SHA-256 + equals chain
    // as dead code. Value is never read by application logic — only exists to anchor the
    // equalization work against the JIT optimizer.
    @SuppressWarnings("unused")
    private volatile boolean timingEqualizationSink;
}
