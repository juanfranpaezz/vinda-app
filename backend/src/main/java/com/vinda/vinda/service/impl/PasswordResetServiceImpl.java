package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.model.entity.PasswordResetToken;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.PasswordResetTokenRepository;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.service.PasswordResetService;
import com.vinda.vinda.service.notification.template.BaseEmailLayout;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.MessageDigest;
import com.vinda.vinda.utils.TimezoneUtils;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class PasswordResetServiceImpl implements PasswordResetService {

    private static final int TOKEN_BYTES = 48;
    private static final int TOKEN_TTL_MINUTES = 60;
    private static final int MAX_REQUESTS_PER_HOUR = 5;

    // W2-RT-02 (2026-05-08 audit): pre-computed bcrypt hash used to equalize response timing
    // between existing and non-existing emails. Without this, attackers can distinguish
    // "email exists" (~68ms) from "email not found" (~17ms) via a 4x timing differential.
    // BCrypt.matches() is ~50-100ms regardless of outcome — chosen over Thread.sleep for
    // deterministic timing that scales with actual bcrypt work factor changes.
    // Hash generated with: BCrypt.hashpw("timing-equalization-dummy", BCrypt.gensalt(10))
    // NOT a real password — exists only to force bcrypt work during timing equalization.
    private static final String DUMMY_BCRYPT_HASH =
            "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lh7y";
    private static final String DUMMY_PASSWORD = "timing-equalization-dummy";

    private final PasswordResetTokenRepository tokenRepository;
    private final UserAccountRepository userAccountRepository;
    private final PasswordEncoder passwordEncoder;
    private final JavaMailSender mailSender;

    @Value("${vinda.public-web-base-url:https://vinda.app}")
    private String publicWebBaseUrl;

    // A-09 (2026-05-26): spring.mail.username is the SMTP auth user (for Resend: "resend"),
    // NOT the From address. Consistent with EmailVerificationServiceImpl pattern (see L88-90 there).
    @Value("${spring.mail.from:}")
    private String mailFrom;

    @Override
    @Transactional
    public void requestReset(String email) {
        Optional<UserAccount> optUser = userAccountRepository.findByEmail(email.trim().toLowerCase());
        if (optUser.isEmpty() || !optUser.get().getIsActive()) {
            // W2-RT-02 (2026-05-08 audit): equalize timing for non-existent/inactive emails.
            // BCrypt.matches() takes ~50-100ms — eliminates the 4x differential (17ms vs 68ms)
            // that would let an attacker enumerate valid emails via response time measurement.
            passwordEncoder.matches(DUMMY_PASSWORD, DUMMY_BCRYPT_HASH);
            log.info("Password reset requested for unknown or inactive email (silent)");
            return;
        }

        UserAccount user = optUser.get();

        long recentRequests = tokenRepository.countByUserAccountIdAndCreatedAtAfter(
                user.getId(), TimezoneUtils.nowDateTimeFallback().minusHours(1));
        if (recentRequests >= MAX_REQUESTS_PER_HOUR) {
            log.warn("Rate-limited password reset for userId={}", user.getId());
            return;
        }

        // SEC-12: Store SHA-256 hash of the token in the DB, not the raw token.
        // The raw token travels only in the email URL — never stored at rest.
        String rawToken = generateToken();
        String tokenHash = sha256Hex(rawToken);
        PasswordResetToken prt = PasswordResetToken.builder()
                .token(tokenHash)
                .userAccount(user)
                .expiresAt(TimezoneUtils.nowDateTimeFallback().plusMinutes(TOKEN_TTL_MINUTES))
                .build();
        tokenRepository.save(prt);

        sendResetEmail(user, rawToken);
    }

    @Override
    @Transactional
    public void resetPassword(String token, String newPassword) {
        // SEC-12: The raw token arrives from the URL — hash it to look up the stored hash.
        String tokenHash = sha256Hex(token);
        PasswordResetToken prt = tokenRepository.findByToken(tokenHash)
                .orElseThrow(() -> new InvalidEntityException("Token de recuperación inválido o expirado."));

        if (prt.isUsed()) {
            throw new InvalidEntityException("Este enlace de recuperación ya fue utilizado.");
        }
        if (prt.isExpired()) {
            throw new InvalidEntityException("El enlace de recuperación expiró. Solicitá uno nuevo.");
        }

        // SEC-PWD-MIN: mínimo 8 caracteres, consistente con todos los DTOs de registro (CreateUserRequest, RegisterOwnerRequest).
        // Antes era < 6, lo que permitía contraseñas más débiles al hacer reset que al registrarse — inconsistencia de seguridad.
        if (newPassword == null || newPassword.length() < 8) {
            throw new InvalidEntityException("La contraseña debe tener al menos 8 caracteres.");
        }

        UserAccount user = prt.getUserAccount();
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        userAccountRepository.save(user);

        prt.setUsedAt(TimezoneUtils.nowDateTimeFallback());
        tokenRepository.save(prt);

        log.info("Password reset completed for userId={}", user.getId());
    }

    void sendResetEmail(UserAccount user, String token) {
        if (mailFrom == null || mailFrom.isBlank()) {
            log.warn("SMTP not configured — password reset email NOT sent for userId={}", user.getId());
            return;
        }
        try {
            String resetUrl   = publicWebBaseUrl + "/reset-password?token=" + token;
            String firstName  = resolveFirstName(user);
            String greeting   = firstName != null ? firstName : "usuario";

            String bodyHtml = buildPasswordResetBody(greeting, resetUrl);

            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, "UTF-8");
            helper.setFrom(mailFrom);
            helper.setTo(user.getEmail());
            helper.setSubject("VINDA — Restablecer tu contraseña");
            helper.setText(bodyHtml, true);

            mailSender.send(mimeMessage);
            log.info("Password reset email sent to userId={}", user.getId());
        } catch (Exception e) {
            log.error("Failed to send password reset email for userId={}", user.getId(), e);
        }
    }

    private String buildPasswordResetBody(String firstName, String resetUrl) {
        StringBuilder body = new StringBuilder();

        body.append(BaseEmailLayout.heading("Restablecer tu contraseña"));

        body.append(BaseEmailLayout.paragraph(
                "Hola " + firstName + ", recibimos una solicitud para restablecer "
                + "la contraseña de tu cuenta en VINDA."));

        body.append(BaseEmailLayout.paragraph(
                "Hacé clic en el botón de abajo para crear una nueva contraseña. "
                + "El enlace es válido por " + TOKEN_TTL_MINUTES + " minutos."));

        body.append(BaseEmailLayout.ctaButton("Restablecer contraseña", resetUrl));

        body.append(BaseEmailLayout.divider());

        body.append(BaseEmailLayout.note(
                "Si el botón no funciona, copiá y pegá este enlace en tu navegador:"));
        body.append(BaseEmailLayout.urlFallback(resetUrl));

        body.append(BaseEmailLayout.note(
                "Si no solicitaste este cambio, ignorá este mensaje. "
                + "Tu contraseña actual no se verá afectada."));

        return BaseEmailLayout.wrap(
                "Restablecé tu contraseña de VINDA — válido por " + TOKEN_TTL_MINUTES + " minutos",
                body.toString());
    }

    private String resolveFirstName(UserAccount user) {
        String fullName = user.getFullName();
        if (fullName == null || fullName.isBlank()) return null;
        String trimmed = fullName.trim();
        int spaceIdx = trimmed.indexOf(' ');
        return spaceIdx > 0 ? trimmed.substring(0, spaceIdx) : trimmed;
    }

    @Scheduled(cron = "0 0 4 * * *", zone = "America/Argentina/Buenos_Aires")
    @Transactional
    public void purgeExpiredTokens() {
        int deleted = tokenRepository.deleteExpiredTokens(TimezoneUtils.nowDateTimeFallback());
        if (deleted > 0) {
            log.info("Purged {} expired password-reset tokens", deleted);
        }
    }

    private String generateToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /**
     * SEC-12: Returns the lowercase hex SHA-256 digest of the given string.
     * Used to hash password-reset tokens before storing them in the DB.
     * SHA-256 is non-invertible — a compromised DB does not expose the raw tokens.
     */
    private String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 is mandated by the JVM spec — this can never happen in practice
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
