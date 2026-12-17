package com.vinda.vinda.aspect;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks methods that send WhatsApp Business outbound messages for rate limiting.
 *
 * Usage:
 * - CONSUMER_PAIR: limits messages per (companyId, consumerPhone) pair
 * - COMPANY_TOTAL: limits total messages per companyId across all consumers
 *
 * Default limits (configurable via application.properties):
 * - CONSUMER_PAIR: 50 messages/day
 * - COMPANY_TOTAL: 200 messages/day
 *
 * Created: 2026-04-20
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface WabRateLimited {

    /**
     * Type of rate limit to apply.
     */
    RateLimitType type();

    enum RateLimitType {
        /**
         * Limit messages per (companyId, consumerPhone) pair.
         * Prevents spam to individual consumers.
         */
        CONSUMER_PAIR,

        /**
         * Limit total messages per companyId across all consumers.
         * Prevents company-wide quota exhaustion.
         */
        COMPANY_TOTAL
    }
}
