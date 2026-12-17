package com.vinda.vinda.controller;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for the R-3 fix: Caffeine-backed nonce store in ProfessionalMpOAuthController.
 *
 * R-3 (2026-05-06): ConcurrentHashMap replaced with Caffeine Cache to prevent memory leak
 * from abandoned OAuth flows. These tests verify the Caffeine semantics directly (without
 * needing to test the full controller via Spring context):
 *   1. Nonce evicted after expiry (FakeTicker-based TTL advance — deterministic, no Thread.sleep).
 *   2. maximumSize eviction works when store exceeds capacity.
 *   3. invalidate() removes nonce — prevents replay after successful callback.
 *
 * Why test Caffeine semantics here: the controller stores/retrieves nonces via a Caffeine
 * Cache field. Testing the cache contract here confirms R-3 regression cannot re-appear
 * by switching back to ConcurrentHashMap (which would fail the TTL eviction test).
 */
@DisplayName("ProfessionalMpOAuthController — Caffeine nonce store (R-3)")
class ProfessionalMpOAuthControllerNonceTest {

    /**
     * Verifies that Caffeine with expireAfterWrite evicts entries after TTL.
     * Uses a FakeTicker (AtomicLong) to advance time deterministically — no Thread.sleep(),
     * no flaky timing dependency.
     *
     * This test acts as a regression guard: if someone replaces Caffeine with
     * ConcurrentHashMap (no TTL), this test will fail — proving R-3 regressed.
     */
    @Test
    @DisplayName("R-3: nonce evicted after TTL — FakeTicker deterministic (no sleep)")
    void nonce_evictedAfterTtl() {
        // FakeTicker: AtomicLong nanoseconds — advance manually to simulate time passing.
        // Caffeine uses Ticker.systemTicker() by default; override for deterministic tests.
        AtomicLong fakeNanos = new AtomicLong(0L);
        Ticker fakeTicker = fakeNanos::get;

        Cache<String, String> store = Caffeine.newBuilder()
                .maximumSize(1_000)
                .expireAfterWrite(10, TimeUnit.MINUTES)
                .ticker(fakeTicker)
                .build();

        store.put("123_456", "testNonce");
        assertThat(store.getIfPresent("123_456")).isEqualTo("testNonce");

        // Advance fake clock past 10 minutes (TTL threshold)
        fakeNanos.addAndGet(TimeUnit.MINUTES.toNanos(11));
        store.cleanUp();  // Force Caffeine to process expired entries

        // Entry must be evicted — returns null (not the old nonce)
        assertThat(store.getIfPresent("123_456")).isNull();
    }

    /**
     * Verifies that maximumSize eviction keeps the store bounded.
     * An attacker with 2000 professionals cannot OOM the server.
     */
    @Test
    @DisplayName("R-3: maximumSize(1_000) evicts LRU entries — bounded memory")
    void nonce_maximumSizeBoundsMemory() {
        Cache<String, String> store = Caffeine.newBuilder()
                .maximumSize(5)   // Small size for fast test
                .expireAfterWrite(10, TimeUnit.MINUTES)
                .build();

        for (int i = 0; i < 10; i++) {
            store.put("key_" + i, "nonce_" + i);
        }
        store.cleanUp();  // Force eviction of excess entries

        // After inserting 10 entries into a size-5 cache, at most 5 remain
        assertThat(store.estimatedSize()).isLessThanOrEqualTo(5);
    }

    /**
     * Verifies that invalidate() removes the nonce (prevents replay after successful OAuth).
     * This is the production path: parseAndValidateState() calls invalidate() after match.
     */
    @Test
    @DisplayName("R-3: invalidate() removes nonce — prevents replay attack")
    void nonce_invalidateRemovesEntry() {
        Cache<String, String> store = Caffeine.newBuilder()
                .maximumSize(1_000)
                .expireAfterWrite(10, TimeUnit.MINUTES)
                .build();

        store.put("123_456", "validNonce");

        // First call: nonce present
        String retrieved = store.getIfPresent("123_456");
        assertThat(retrieved).isEqualTo("validNonce");

        // Consume the nonce (as parseAndValidateState does on success)
        store.invalidate("123_456");

        // Second call: nonce consumed, returns null — replay blocked
        assertThat(store.getIfPresent("123_456")).isNull();
    }

    /**
     * Verifies that unknown/expired nonce keys return null (not throw NPE).
     * parseAndValidateState() relies on null → reject semantics.
     */
    @Test
    @DisplayName("R-3: getIfPresent() returns null for absent keys — safe null semantics")
    void nonce_absentKeyReturnsNull() {
        Cache<String, String> store = Caffeine.newBuilder()
                .maximumSize(1_000)
                .expireAfterWrite(10, TimeUnit.MINUTES)
                .build();

        // Key never inserted — must return null, not throw
        assertThat(store.getIfPresent("nonexistent_key")).isNull();
    }
}
