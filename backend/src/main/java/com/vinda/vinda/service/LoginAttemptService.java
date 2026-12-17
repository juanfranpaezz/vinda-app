package com.vinda.vinda.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * N-30: Per-account failed login counter with 15-minute automatic lockout.
 *
 * Uses an in-memory Caffeine cache (already a project dependency via Bucket4j).
 * Cache TTL = 15 min → auto-expiry = auto-unlock. No DB writes needed.
 *
 * Rules:
 *  - On failed login: increment counter for that email.
 *  - If counter >= MAX_ATTEMPTS: block login for 15 min.
 *  - On successful login: clear the counter.
 *  - Counter resets automatically after 15 min of inactivity (Caffeine expireAfterWrite).
 */
@Slf4j
@Service
public class LoginAttemptService {

    /** Maximum failed attempts before lockout. */
    private static final int MAX_ATTEMPTS = 5;

    /** Lockout duration in minutes. */
    private static final long LOCKOUT_MINUTES = 15;

    /**
     * Cache: email (lowercase) -> failed attempt count.
     * expireAfterWrite = 15 min → auto-unlock after lockout period.
     */
    private final Cache<String, AtomicInteger> attemptsCache = Caffeine.newBuilder()
            .expireAfterWrite(LOCKOUT_MINUTES, TimeUnit.MINUTES)
            .maximumSize(10_000)
            .build();

    /**
     * Call this BEFORE authentication on every login attempt.
     * Throws 429 Too Many Requests if the account is locked.
     *
     * @param email the login email (case-insensitive)
     */
    public void checkNotLocked(String email) {
        String key = email.toLowerCase();
        AtomicInteger attempts = attemptsCache.getIfPresent(key);
        if (attempts != null && attempts.get() >= MAX_ATTEMPTS) {
            log.warn("[SECURITY] Account temporarily locked due to too many failed attempts: {}", email);
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Cuenta temporalmente bloqueada por demasiados intentos fallidos. Intente nuevamente en " + LOCKOUT_MINUTES + " minutos.");
        }
    }

    /**
     * Call this AFTER a failed authentication attempt.
     *
     * @param email the login email
     */
    public void recordFailure(String email) {
        String key = email.toLowerCase();
        AtomicInteger counter = attemptsCache.get(key, k -> new AtomicInteger(0));
        int current = counter.incrementAndGet();
        log.info("[SECURITY] Failed login attempt #{} for email: {}", current, email);
        if (current >= MAX_ATTEMPTS) {
            log.warn("[SECURITY] Account locked after {} failed attempts: {}", current, email);
        }
    }

    /**
     * Call this AFTER a successful authentication.
     * Clears the counter so the account is unlocked immediately.
     *
     * @param email the login email
     */
    public void recordSuccess(String email) {
        String key = email.toLowerCase();
        attemptsCache.invalidate(key);
        log.debug("[SECURITY] Login success — cleared failed attempt counter for: {}", email);
    }

    /**
     * PENTEST-03 fix: admin-initiated unlock for accounts locked by too many failed attempts.
     *
     * Without this, an attacker could maintain perpetual lockout of any owner account by sending
     * 5 wrong-password requests every 14 minutes (just before the 15-min auto-expiry). This method
     * is exposed only via the ADMINISTRATOR-only unlock endpoint. R-PENTEST-03.
     *
     * @param email the account email to unlock (case-insensitive)
     */
    public void clearFailures(String email) {
        String key = email.toLowerCase();
        attemptsCache.invalidate(key);
        log.info("[SECURITY] Admin-initiated unlock: cleared failed attempt counter for: {}", email);
    }
}
