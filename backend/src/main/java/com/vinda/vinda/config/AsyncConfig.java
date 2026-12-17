package com.vinda.vinda.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.security.concurrent.DelegatingSecurityContextExecutor;

import java.time.Clock;
import java.time.ZoneId;
import java.util.concurrent.Executor;

/**
 * Configuración para ejecución asíncrona de tareas y tareas programadas.
 *
 * Habilita @Async para procesamiento asíncrono de eventos,
 * mejorando el rendimiento al no bloquear transacciones principales.
 * Habilita @Scheduled para tareas programadas (limpieza de cache, etc.).
 *
 * SEC FIX-1 (2026-04-11): Executor wrapped with DelegatingSecurityContextExecutor
 * to propagate the caller's SecurityContext into @Async threads.
 * Without this, any @Async method that calls SecurityContextHolder.getContext()
 * (directly or via Spring Security interceptors) gets an empty/anonymous context,
 * which can cause authorization failures or — more critically — bypass tenant
 * filtering if a future @Async method reads companyId from the SecurityContext.
 * Defense-in-depth: current @Async methods (event listeners) do not rely on
 * SecurityContext for auth decisions, but the wrapped executor ensures correctness
 * for all future @Async additions without additional code changes.
 */
@Configuration
@EnableAsync
@EnableScheduling
public class AsyncConfig {

    /**
     * System clock bean — injected into schedulers (e.g. TrialExpiryScheduler) for testability.
     * Tests supply a fixed Clock via @MockBean or constructor; production uses BSAS-pinned clock.
     *
     * F1-10 (2026-05-06): pinned to America/Argentina/Buenos_Aires (was systemDefaultZone()).
     * Reason: production servers may run UTC or a different host TZ; relying on the host default
     * silently produces off-by-N-hour bugs in cron-driven jobs (TrialExpiryScheduler, scheduled
     * email reminders, daily summaries). All VINDA business logic is BSAS-anchored — making the
     * Clock bean explicit eliminates a class of "works locally, breaks in prod" defects.
     */
    @Bean
    public Clock clock() {
        return Clock.system(ZoneId.of("America/Argentina/Buenos_Aires"));
    }

    /**
     * Configures the executor for asynchronous tasks.
     * Wrapped with DelegatingSecurityContextExecutor to propagate SecurityContext
     * from the calling thread into @Async worker threads.
     *
     * @return SecurityContext-propagating Executor
     */
    @Bean(name = "taskExecutor")
    public Executor taskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(5);
        executor.setMaxPoolSize(10);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("async-");
        executor.initialize();
        // SEC: Wrap to propagate SecurityContext into async threads (FIX-1)
        return new DelegatingSecurityContextExecutor(executor);
    }
}
