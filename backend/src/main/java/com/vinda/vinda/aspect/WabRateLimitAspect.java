package com.vinda.vinda.aspect;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.Refill;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * AOP aspect that enforces rate limits on WhatsApp Business outbound messages.
 *
 * Pattern R-19: Uses Bucket4j Supplier<Bucket> per key, NOT shared singleton.
 * Each (companyId, phone) pair and each companyId gets its own independent bucket.
 *
 * Limits (configurable via WabRateLimitConfig):
 * - CONSUMER_PAIR: 50 msg/day per (companyId, consumerPhone)
 * - COMPANY_TOTAL: 200 msg/day per companyId
 *
 * Usage: Annotate methods with @WabRateLimited(type=CONSUMER_PAIR|COMPANY_TOTAL).
 * Method must have parameters named 'companyId' (Long) and 'consumerPhone' (String).
 *
 * Created: 2026-04-20
 */
@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class WabRateLimitAspect {

    private final WabRateLimitConfig config;

    // SEC-02 / R-19: Caffeine replaces ConcurrentHashMap + nuclear cache.clear().
    // MAX_CACHE_SIZE constant removed — Caffeine maximumSize(50_000) enforces the bound internally.
    // cache.clear() wiped ALL company buckets when any attacker flooded 50K fake keys
    // (see SEC_DEEP_AUDIT_2026-04-21 FINDING-SEC-02 exploit sketch — Meta billing DoS).
    // Caffeine maximumSize gives LRU eviction per-key; expireAfterWrite resets only
    // inactive keys after 1 day (matches daily quota window) — not the full cache.
    // Same pattern applied to RateLimitFilter on 2026-04-01 (R-19 fix).
    // Inline-initialized: NOT injected by @RequiredArgsConstructor (Lombok skips fields with initializers).
    private final Cache<String, Bucket> consumerPairBuckets = Caffeine.newBuilder()
            .maximumSize(50_000)
            .expireAfterWrite(1, TimeUnit.DAYS)
            .build();

    private final Cache<String, Bucket> companyTotalBuckets = Caffeine.newBuilder()
            .maximumSize(50_000)
            .expireAfterWrite(1, TimeUnit.DAYS)
            .build();

    /**
     * Intercepts methods annotated with @WabRateLimited and enforces rate limits.
     *
     * @throws WabQuotaExceededException if rate limit exceeded
     * @throws IllegalArgumentException if required parameters not found
     */
    @Before("@annotation(wabRateLimited)")
    public void checkRateLimit(JoinPoint joinPoint, WabRateLimited wabRateLimited) {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        Method method = signature.getMethod();
        Object[] args = joinPoint.getArgs();

        // Extract companyId and consumerPhone from method parameters
        Long companyId = extractParameter(method, args, "companyId", Long.class);
        String consumerPhone = extractParameter(method, args, "consumerPhone", String.class);

        if (companyId == null) {
            throw new IllegalArgumentException(
                    "@WabRateLimited method must have 'companyId' parameter (Long): " + method.getName());
        }

        WabRateLimited.RateLimitType type = wabRateLimited.type();

        switch (type) {
            case CONSUMER_PAIR:
                if (consumerPhone == null || consumerPhone.isEmpty()) {
                    throw new IllegalArgumentException(
                            "@WabRateLimited(CONSUMER_PAIR) method must have 'consumerPhone' parameter (String): "
                                    + method.getName());
                }
                checkConsumerPairLimit(companyId, consumerPhone);
                break;

            case COMPANY_TOTAL:
                checkCompanyTotalLimit(companyId);
                break;

            default:
                throw new IllegalArgumentException("Unknown rate limit type: " + type);
        }
    }

    /**
     * Checks CONSUMER_PAIR rate limit: max N messages per (companyId, consumerPhone) per day.
     *
     * @throws WabQuotaExceededException if limit exceeded
     */
    private void checkConsumerPairLimit(Long companyId, String consumerPhone) {
        String key = companyId + ":" + consumerPhone;

        // R-19 / SEC-02: Caffeine.get() is equivalent to ConcurrentHashMap.computeIfAbsent
        // but backed by LRU + TTL eviction — no nuclear clear needed.
        Bucket bucket = consumerPairBuckets.get(key, k ->
                Bucket.builder()
                        .addLimit(Bandwidth.classic(
                                config.getConsumerDailyLimit(),
                                Refill.intervally(config.getConsumerDailyLimit(), Duration.ofDays(1))
                        ))
                        .build()
        );

        if (!bucket.tryConsume(1)) {
            log.warn("[WabRateLimit] CONSUMER_PAIR quota exceeded for key={}", maskKey(key));
            throw new WabQuotaExceededException("CONSUMER_PAIR", key);
        }
    }

    /**
     * Checks COMPANY_TOTAL rate limit: max N messages per companyId per day across all consumers.
     *
     * @throws WabQuotaExceededException if limit exceeded
     */
    private void checkCompanyTotalLimit(Long companyId) {
        String key = String.valueOf(companyId);

        // R-19 / SEC-02: Caffeine.get() — per-key LRU+TTL eviction (no nuclear clear).
        Bucket bucket = companyTotalBuckets.get(key, k ->
                Bucket.builder()
                        .addLimit(Bandwidth.classic(
                                config.getCompanyDailyLimit(),
                                Refill.intervally(config.getCompanyDailyLimit(), Duration.ofDays(1))
                        ))
                        .build()
        );

        if (!bucket.tryConsume(1)) {
            log.warn("[WabRateLimit] COMPANY_TOTAL quota exceeded for companyId={}", companyId);
            throw new WabQuotaExceededException("COMPANY_TOTAL", key);
        }
    }

    /**
     * Extracts parameter value by name from method signature.
     *
     * @return parameter value or null if not found
     */
    @SuppressWarnings("unchecked")
    private <T> T extractParameter(Method method, Object[] args, String paramName, Class<T> paramType) {
        Parameter[] parameters = method.getParameters();
        for (int i = 0; i < parameters.length; i++) {
            if (parameters[i].getName().equals(paramName)) {
                Object value = args[i];
                if (value == null) {
                    return null;
                }
                if (!paramType.isInstance(value)) {
                    throw new IllegalArgumentException(
                            String.format("Parameter '%s' must be of type %s, found %s",
                                    paramName, paramType.getSimpleName(), value.getClass().getSimpleName()));
                }
                return (T) value;
            }
        }
        return null;
    }

    /**
     * Masks key for logging (PII protection for phone numbers).
     */
    private String maskKey(String key) {
        if (key == null || !key.contains(":")) {
            return "***";
        }
        String[] parts = key.split(":", 2);
        String companyId = parts[0];
        String phone = parts[1];
        String maskedPhone = phone.length() > 4
                ? "***" + phone.substring(phone.length() - 4)
                : "****";
        return companyId + ":" + maskedPhone;
    }
}
