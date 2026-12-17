package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.entity.EmailVerificationToken;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.EmailVerificationTokenRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import com.vinda.vinda.utils.TimezoneUtils;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HexFormat;

/**
 * Isolated helper responsible only for persisting the email verification token
 * within the caller's transaction.
 *
 * Extracting this into a separate Spring-managed bean keeps concerns separated
 * and allows the SHA-256 utility to be reused across services without coupling
 * them to each other.
 *
 * WHY NOT REQUIRES_NEW (Bug fix 2026-05-12 — Lock wait timeout):
 * The original REQUIRES_NEW propagation caused a deterministic MySQL InnoDB
 * lock-wait timeout on every registration:
 *   1. UnifiedRegisterServiceImpl.register() runs in TX-1 (REQUIRED).
 *   2. userAccountRepository.save() INSERTs the new user row inside TX-1
 *      (not yet committed — InnoDB holds an exclusive lock on the new row).
 *   3. tokenPersistenceHelper.createAndPersist() with REQUIRES_NEW opened TX-2
 *      on a SECOND DB connection.
 *   4. TX-2 INSERTs into email_verification_tokens with FK user_account_id pointing
 *      to the new user. MySQL InnoDB must validate the FK by reading that user row.
 *   5. The user row in TX-1 is not yet committed → TX-2 waits 50 s for the lock →
 *      Lock wait timeout → TX-2 explodes → TX-1 rolls back → 500/Cloudflare 520.
 *
 * The original rationale ("token survives SMTP failure") was also logically incorrect:
 * if SMTP fails and the outer TX rolls back, the user_account row is also gone, so
 * a committed orphan token referencing a non-existent user_account_id would violate
 * the FK constraint anyway. Correct behavior: token and user_account succeed/fail
 * atomically. If SMTP fails, both roll back and the user sees an error — expected.
 *
 * Fix: use REQUIRED (default) so createAndPersist joins the caller's TX.
 * The token INSERT happens in the same connection as the user INSERT, so InnoDB
 * can see the uncommitted user row within the same transaction without any lock wait.
 */
@Component
@RequiredArgsConstructor
public class EmailTokenPersistenceHelper {

    // 6-digit code flow (2026-05-16): replaces the 48-byte Base64 URL token.
    // CODE_TTL_MINUTES=15: short codes brute-force faster than long tokens, so TTL drops from 24h
    // to 15min. Mitigations layered: 15min TTL + max 5 attempts per token + 60s resend cooldown
    // per account + 3/hr resend rate-limit per account + 15/15min IP rate-limit on resend endpoint.
    // Effective brute-force surface: ~5 guesses against 1_000_000 codes per 15-min window per IP.
    private static final int CODE_TTL_MINUTES = 15;
    private static final int CODE_DIGITS = 6;

    private final EmailVerificationTokenRepository tokenRepository;

    /**
     * Generates a verification token, persists it within the caller's transaction,
     * and returns the raw token string.
     *
     * Runs with REQUIRED propagation (joins the outer TX) so the token INSERT and
     * the user_account INSERT share the same DB connection — eliminating the InnoDB
     * cross-connection FK lock-wait that occurred with REQUIRES_NEW.
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public String createAndPersist(UserAccount userAccount) {
        // 2026-05-16 migration: invalidate any prior active tokens for this user BEFORE inserting
        // a new one. Without this, resend would create a second active code while the first is
        // still valid — both would verify, defeating the "only one active code" invariant that
        // protects against brute-force via parallel code rotation.
        tokenRepository.invalidateActiveByUserId(userAccount.getId(), TimezoneUtils.nowDateTimeFallback());

        // SEC-13: Store SHA-256 hash of the raw 6-digit code, send raw code in email body.
        // Even if the DB is dumped, attacker cannot reverse the hash to recover the active code.
        String rawCode = generateCode();
        String codeHash = sha256Hex(rawCode);
        EmailVerificationToken evt = EmailVerificationToken.builder()
                .token(codeHash)
                .userAccount(userAccount)
                .expiresAt(TimezoneUtils.nowDateTimeFallback().plusMinutes(CODE_TTL_MINUTES))
                .attempts(0)
                .lastResendAt(TimezoneUtils.nowDateTimeFallback())
                .build();
        tokenRepository.save(evt);
        return rawCode;
    }

    /**
     * Generates a cryptographically secure 6-digit numeric code (000000-999999).
     *
     * Uses SecureRandom.nextInt(1_000_000) instead of Math.random(). Math.random uses a 48-bit
     * linear congruential generator that is predictable after observing a few outputs — fatal for
     * a verification code where an attacker who guesses the previous code can predict the next.
     * SecureRandom uses /dev/urandom (Linux) which is cryptographically seeded.
     *
     * Returns zero-padded string ("000042" not "42") so all codes have exactly CODE_DIGITS chars
     * — the frontend's 6-box input expects exactly 6 chars and the hash lookup must match.
     */
    private String generateCode() {
        int n = new SecureRandom().nextInt(1_000_000);
        return String.format("%0" + CODE_DIGITS + "d", n);
    }

    /**
     * SEC-13: Returns the lowercase hex SHA-256 digest of the given string.
     * Same pattern as PasswordResetServiceImpl.sha256Hex.
     */
    public static String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
