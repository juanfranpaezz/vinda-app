package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.UserAccount;

public interface EmailVerificationService {

    /**
     * Creates a verification token and sends the verification email.
     * If SMTP is not configured, auto-verifies the account (dev mode).
     */
    void sendVerificationEmail(UserAccount userAccount);

    /**
     * Legacy link-based verification (2026-05-16 deprecated).
     * Kept temporarily to gracefully handle emails sent before the 6-digit migration.
     * Returns the verification result message; throws InvalidEntityException with a
     * "deprecated" message so the frontend can redirect to the new code-input screen.
     * @throws com.vinda.vinda.exception.InvalidEntityException always — this endpoint is deprecated.
     * @deprecated since 2026-05-16. Use {@link #verifyByCode(String, String)}.
     */
    @Deprecated
    void verifyEmail(String token);

    /**
     * 6-digit code verification (2026-05-16). Replaces the legacy link-based verifyEmail.
     *
     * Looks up the active token for the given email, hashes the incoming code, compares
     * against stored hash. On success: marks user verified + active, evicts caches.
     * On failure: increments attempts. After {@code maxAttempts} failures, the token
     * is invalidated and the user must request a new one.
     *
     * @param email Email address of the user (used to look up active token).
     * @param code  6-digit numeric code as typed by the user (must be exactly 6 digits 0-9).
     * @throws com.vinda.vinda.exception.InvalidEntityException if code invalid, expired,
     *         already used, attempts exceeded, or email not found.
     */
    void verifyByCode(String email, String code);

    /**
     * Resends the verification email. Rate-limited.
     * Silent if email doesn't exist (security — prevents user enumeration).
     */
    void resendVerification(String email);
}
