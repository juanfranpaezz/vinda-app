package com.vinda.vinda.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Service to manage blacklisted JWT tokens.
 * Tokens are blacklisted when users logout or tokens are revoked.
 * 
 * Uses in-memory cache for now. In production with multiple instances,
 * should use Redis or distributed cache.
 */
@Slf4j
@Service
public class TokenBlacklistService {

    // In-memory storage for blacklisted tokens
    // Key: SHA-256 hash of full token, Value: expiration timestamp
    private final Map<String, Long> blacklistedTokens = new ConcurrentHashMap<>();

    private String hashToken(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(token.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashBytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    /**
     * Add a token to the blacklist.
     * The token will be considered invalid until it expires naturally.
     *
     * SEC-03: Uses only SHA-256 hashing via ConcurrentHashMap.
     * @Cacheable/@CacheEvict were removed because they used the raw token as cache key
     * while this map uses SHA-256 — the inconsistency allowed tokens to bypass the blacklist
     * if the Spring cache answered before the map check.
     *
     * @param token The JWT token to blacklist
     * @param expirationTimeMillis The expiration time of the token in milliseconds
     */
    public void blacklistToken(String token, long expirationTimeMillis) {
        String tokenKey = hashToken(token);
        blacklistedTokens.put(tokenKey, expirationTimeMillis);
        log.debug("Token blacklisted. Hash: {}..., Expiration: {}", tokenKey.substring(0, 8), expirationTimeMillis);
    }

    /**
     * Check if a token is blacklisted.
     *
     * @param token The JWT token to check
     * @return true if the token is blacklisted, false otherwise
     */
    public boolean isTokenBlacklisted(String token) {
        String tokenKey = hashToken(token);
        Long expirationTime = blacklistedTokens.get(tokenKey);
        
        if (expirationTime == null) {
            log.debug("Token not in blacklist. Hash: {}...", tokenKey.substring(0, 8));
            return false;
        }

        // If token has expired naturally, remove from blacklist
        if (expirationTime < System.currentTimeMillis()) {
            blacklistedTokens.remove(tokenKey);
            log.debug("Token expired and removed from blacklist. Hash: {}...", tokenKey.substring(0, 8));
            return false;
        }

        log.debug("Token IS blacklisted. Hash: {}...", tokenKey.substring(0, 8));
        return true;
    }

    /**
     * Remove expired tokens from blacklist periodically.
     * Runs every hour to clean up expired entries.
     */
    @Scheduled(fixedRate = 3600000) // 1 hour
    public void cleanupExpiredTokens() {
        long now = System.currentTimeMillis();
        final java.util.concurrent.atomic.AtomicInteger removed = new java.util.concurrent.atomic.AtomicInteger(0);
        
        blacklistedTokens.entrySet().removeIf(entry -> {
            if (entry.getValue() < now) {
                removed.incrementAndGet();
                return true;
            }
            return false;
        });
        
        if (removed.get() > 0) {
            log.debug("Cleaned up {} expired tokens from blacklist", removed.get());
        }
    }

    /**
     * Clear all blacklisted tokens (useful for testing or emergency).
     */
    public void clearBlacklist() {
        blacklistedTokens.clear();
        log.info("Token blacklist cleared");
    }

    /**
     * Get the number of blacklisted tokens (for monitoring).
     */
    public int getBlacklistSize() {
        return blacklistedTokens.size();
    }
}

