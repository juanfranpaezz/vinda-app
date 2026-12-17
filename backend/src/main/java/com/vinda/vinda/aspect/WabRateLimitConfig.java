package com.vinda.vinda.aspect;

import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

/**
 * Configurable rate limits for WhatsApp Business outbound messages.
 *
 * Defaults (can be overridden in application.properties):
 * - wab.rate-limit.consumer-daily=50 (messages per companyId+phone per day)
 * - wab.rate-limit.company-daily=200 (total messages per companyId per day)
 *
 * Created: 2026-04-20
 */
@Getter
@Configuration
public class WabRateLimitConfig {

    /**
     * Max messages per (companyId, consumerPhone) pair per day.
     * Prevents spam to individual consumers.
     */
    @Value("${wab.rate-limit.consumer-daily:50}")
    private int consumerDailyLimit;

    /**
     * Max total messages per companyId per day across all consumers.
     * Prevents company-wide quota exhaustion.
     */
    @Value("${wab.rate-limit.company-daily:200}")
    private int companyDailyLimit;
}
