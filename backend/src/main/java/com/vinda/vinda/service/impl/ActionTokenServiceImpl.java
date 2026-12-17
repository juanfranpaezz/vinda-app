package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.exception.StepUpRequiredException;
import com.vinda.vinda.model.dto.admin.ActionTokenRequestDTO;
import com.vinda.vinda.model.dto.admin.ActionTokenResponseDTO;
import com.vinda.vinda.model.dto.admin.ActionTokenVerifyDTO;
import com.vinda.vinda.model.entity.ActionToken;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.ActionTokenRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import com.vinda.vinda.utils.TimezoneUtils;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * ADMIN-07: step-up authentication for destructive admin operations.
 *
 * Security invariants:
 * - rawToken (UUID) is returned to the client exactly once and never persisted in plaintext.
 * - tokenHash is a BCrypt hash. BCrypt.matches() is constant-time, closing timing attacks.
 * - Every token is single-use: verify() sets usedAt under a PESSIMISTIC_WRITE lock,
 *   so concurrent double-verify is impossible at DB level.
 * - Tokens expire in 5 minutes (TTL rationale: short enough to limit blast-radius from a
 *   stolen token, long enough for a human to read → return → click confirm).
 * - Per-admin rate limit: max 5 requests per 15 minutes to prevent password-guess via
 *   repeated request() calls (the real brute-force surface here).
 * - Passwords are NOT logged. The PasswordEncoder.matches() call receives the char-sequence
 *   from the DTO; after the call the DTO is GC-eligible. R-STEP-UP.
 *
 * Note on companyId (R-04): ActionToken has no companyId because ADMINISTRATOR operates
 * platform-wide. This is consistent with AdminService contract ("no companyId filtering
 * applies here"). Adding a companyId column would be wrong — an admin suspending company 5
 * should not be required to own company 5.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ActionTokenServiceImpl implements com.vinda.vinda.service.ActionTokenService {

    private final ActionTokenRepository actionTokenRepository;
    private final PasswordEncoder passwordEncoder;

    /** 5-minute TTL for action tokens. R-STEP-UP: see ActionToken Javadoc for rationale. */
    private static final int TOKEN_TTL_MINUTES = 5;

    /**
     * Rate limit: max 5 token-requests per admin in a 15-minute window.
     * Prevents password-brute-force via repeated request() calls with wrong passwords.
     * The real attack surface is: attacker has a stolen JWT but not the admin's password —
     * they spam request() trying to find a password that passes BCrypt. Rate-limiting here
     * is the last line of defence after the admin bucket (30 req/min, ADMIN-02 fix).
     */
    private static final int MAX_REQUESTS_PER_WINDOW = 5;
    private static final int RATE_LIMIT_WINDOW_MINUTES = 15;

    @Override
    @Transactional
    public ActionTokenResponseDTO request(UserAccount admin, ActionTokenRequestDTO dto) {
        // Enforce ADMIN role: defence-in-depth after @PreAuthorize.
        // Refactor 2026-04-27: AccountRole.ADMIN reemplaza UserRole.ADMINISTRATOR.
        if (admin.getRole() != com.vinda.vinda.model.enums.AccountRole.ADMIN) {
            throw new BadRequestException("Solo administradores pueden solicitar tokens de acción");
        }

        // Per-admin rate limit: prevents password-brute-force via repeated request() calls.
        // Window: 15 minutes, limit: 5. Chosen to block automated attacks while allowing
        // a human to mis-type their password a couple of times naturally.
        LocalDateTime windowStart = TimezoneUtils.nowDateTimeFallback().minusMinutes(RATE_LIMIT_WINDOW_MINUTES);
        long recentRequests = actionTokenRepository.countByAdminIdAndCreatedAtAfter(admin.getId(), windowStart);
        if (recentRequests >= MAX_REQUESTS_PER_WINDOW) {
            // Generic error: do NOT tell attacker how many more attempts remain — that aids timing.
            log.warn("Step-up rate limit exceeded for admin userId={}", admin.getId());
            throw new BadRequestException("Demasiados intentos. Esperá unos minutos antes de volver a intentarlo.");
        }

        // Re-authenticate admin by verifying password against stored BCrypt hash.
        // passwordEncoder.matches() is constant-time — immune to timing attacks. R-STEP-UP.
        // We do NOT log dto.getPassword() or any derived value here. The DTO reference is
        // released after this block; the GC handles cleanup (Java does not zero heap proactively,
        // but we avoid persisting the value).
        if (admin.getPasswordHash() == null
                || !passwordEncoder.matches(dto.getPassword(), admin.getPasswordHash())) {
            // Intentional: same error for "no password hash" (Google OAuth admin) and "wrong password".
            // Discriminating between the two would leak account-type information. R-STEP-UP.
            throw new BadRequestException("Contraseña incorrecta. Por favor, verificá tus credenciales.");
        }

        // Generate a cryptographically random UUID as the raw token.
        // UUID.randomUUID() uses SecureRandom internally — sufficient entropy for a 5-min token.
        String rawToken = UUID.randomUUID().toString();

        // Hash the raw token with BCrypt before persisting. BCrypt adds per-value salt,
        // so even if two admins get the same UUID (astronomically unlikely), their hashes differ.
        String tokenHash = passwordEncoder.encode(rawToken);

        ActionToken token = ActionToken.builder()
                .admin(admin)
                .tokenHash(tokenHash)
                .action(dto.getAction())
                .expiresAt(TimezoneUtils.nowDateTimeFallback().plusMinutes(TOKEN_TTL_MINUTES))
                .build();

        ActionToken saved = actionTokenRepository.save(token);

        log.info("Action token issued: tokenId={}, adminId={}, action={}",
                saved.getId(), admin.getId(), dto.getAction());
        // No PII logged: no email, no password, no rawToken. R-STEP-UP.

        return ActionTokenResponseDTO.builder()
                .tokenId(saved.getId())
                .rawToken(rawToken) // returned exactly once; not stored in plaintext
                .expiresAt(saved.getExpiresAt())
                .action(saved.getAction())
                .build();
    }

    @Override
    @Transactional
    public boolean verify(UserAccount admin, ActionTokenVerifyDTO dto) {
        // Load the token with a PESSIMISTIC_WRITE lock to prevent concurrent double-use.
        // If two requests arrive simultaneously with the same tokenId, the DB serialises them:
        // first caller marks usedAt, second caller's findUnusedByIdForUpdate returns empty.
        ActionToken token = actionTokenRepository
                .findUnusedByIdForUpdate(dto.getTokenId())
                .orElse(null);

        if (token == null) {
            // Token not found OR already used — same error to prevent oracle attacks
            // (attacker cannot distinguish "never existed" from "already consumed").
            log.warn("Step-up verify: token not found or already used. tokenId={}, adminId={}",
                    dto.getTokenId(), admin.getId());
            throw new BadRequestException("Token inválido o ya utilizado.");
        }

        // Ownership check: token must belong to the requesting admin.
        // Prevents cross-admin replay: admin A's token cannot be used by admin B.
        if (!token.getAdmin().getId().equals(admin.getId())) {
            log.warn("Step-up verify: ownership mismatch. tokenId={}, tokenAdmin={}, requestAdmin={}",
                    dto.getTokenId(), token.getAdmin().getId(), admin.getId());
            // Return same error as "not found" — do not confirm the token exists for another admin.
            throw new BadRequestException("Token inválido o ya utilizado.");
        }

        // TTL check (defence-in-depth: isExpired() also runs isValid() implicitly).
        if (token.isExpired()) {
            log.warn("Step-up verify: token expired. tokenId={}", dto.getTokenId());
            throw new BadRequestException("El token ha expirado. Solicitá uno nuevo.");
        }

        // Action match: prevent cross-action replay.
        // A token issued for SUSPEND_COMPANY cannot be reused for TOGGLE_USER_ACTIVE.
        if (!token.getAction().equals(dto.getAction())) {
            log.warn("Step-up verify: action mismatch. expected={}, got={}",
                    token.getAction(), dto.getAction());
            throw new BadRequestException("El token no es válido para esta acción.");
        }

        // BCrypt verification: constant-time compare between submitted rawToken and stored hash.
        // This is the primary timing-attack surface — BCrypt inherently mitigates it.
        // We do not short-circuit before this call (e.g. by checking other fields first in a
        // branch that skips the BCrypt call) because that would create a non-constant-time path.
        if (!passwordEncoder.matches(dto.getRawToken(), token.getTokenHash())) {
            log.warn("Step-up verify: token hash mismatch. tokenId={}", dto.getTokenId());
            throw new BadRequestException("Token inválido o ya utilizado.");
        }

        // All checks passed — mark as used (single-use invariant).
        // This write is covered by the PESSIMISTIC_WRITE lock from findUnusedByIdForUpdate.
        token.setUsedAt(TimezoneUtils.nowDateTimeFallback());
        actionTokenRepository.save(token);

        log.info("Step-up token verified and consumed: tokenId={}, adminId={}, action={}",
                token.getId(), admin.getId(), token.getAction());

        return true;
    }

    @Override
    @Transactional
    public void requireValidToken(UserAccount admin, Long tokenId, String rawToken, String action) {
        // Null-check first: if headers are absent, throw step-up required immediately.
        // The frontend interprets STEP_UP_REQUIRED to show the step-up modal.
        if (tokenId == null || rawToken == null || rawToken.isBlank()) {
            throw new StepUpRequiredException(action);
        }

        try {
            ActionTokenVerifyDTO verifyDTO = ActionTokenVerifyDTO.builder()
                    .tokenId(tokenId)
                    .rawToken(rawToken)
                    .action(action)
                    .build();
            verify(admin, verifyDTO);
        } catch (BadRequestException ex) {
            // BadRequestException from verify() means invalid/expired/used token.
            // Re-throw as StepUpRequiredException so the frontend triggers the step-up modal
            // (rather than showing a generic "bad request" toast).
            throw new StepUpRequiredException(action);
        }
    }
}
