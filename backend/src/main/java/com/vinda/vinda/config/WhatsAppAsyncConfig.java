package com.vinda.vinda.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/**
 * Bounded executor for WhatsApp webhook async processing.
 *
 * Why separate from AsyncConfig.taskExecutor:
 * WhatsApp processing is I/O-bound and blocks on Anthropic (0-30s per call).
 * Sharing the general taskExecutor would starve other @Async paths (e.g. event
 * listeners, email dispatch) when Anthropic is slow. Isolation prevents starvation.
 *
 * Sizing rationale (WAB_WEBHOOK_AUDIT_2026-04-23 P1-1):
 *   corePoolSize=4  → handles steady traffic for a single tenant demo (1-4 concurrent users)
 *   maxPoolSize=16  → burst headroom for multi-tenant prod (e.g. 4 tenants × 4 users each)
 *   queueCapacity=50 → absorbs short bursts without rejecting; at 100ms avg Anthropic latency
 *                       50 queued = ~5 extra seconds backlog — acceptable for WA async model
 *   keepAlive=60s   → idle threads released quickly to reduce memory footprint
 *
 * Rejection policy: CallerRunsPolicy is intentionally NOT used here.
 * If the pool + queue are full, the webhook handler has already returned 200 to Meta.
 * Running the rejected task on the caller thread would block the Tomcat worker thread
 * (preventing it from accepting new HTTP connections). Instead, the default
 * AbortPolicy is used: rejected tasks throw RejectedExecutionException which is caught
 * in receiveMessage() and logged — the message is dropped but Meta will retry.
 *
 * @since 2026-04-23 (WAB P1-1 bounded executor hardening)
 */
@Configuration
public class WhatsAppAsyncConfig {

    /**
     * Bounded thread pool for WhatsApp webhook message processing.
     *
     * Thread name prefix "wa-webhook-async-" makes it identifiable in thread dumps
     * and heap profilers when diagnosing Anthropic latency spikes.
     */
    @Bean(name = "waWebhookExecutor")
    public Executor waWebhookExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(16);
        executor.setQueueCapacity(50);
        executor.setKeepAliveSeconds(60);
        executor.setThreadNamePrefix("wa-webhook-async-");
        // AbortPolicy (default): rejected tasks throw RejectedExecutionException,
        // caught in receiveMessage() — message is dropped, Meta retry handles recovery.
        // Avoids blocking the Tomcat thread that already returned 200 to Meta (R-46).
        executor.initialize();
        // ThreadPoolTaskExecutor implements Executor directly (Spring 6/Boot 3+) —
        // getObject() was removed; return the executor instance directly.
        return executor;
    }
}
