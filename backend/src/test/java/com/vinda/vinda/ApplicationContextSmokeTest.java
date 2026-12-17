package com.vinda.vinda;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * Smoke test: asserts that the Spring ApplicationContext loads without errors.
 *
 * This catches missing @Bean definitions, broken @Qualifier injections, and
 * misconfigured @Configuration classes at test time — before reaching production.
 *
 * Use case: C-phase-1 (W42, 2026-04-24) injected @Qualifier("discountValidateBucketSupplier")
 * in RateLimitFilter but omitted the matching @Bean declarations in RateLimitConfig,
 * causing NoSuchBeanDefinitionException at boot. That class of bug is invisible to
 * mvn compile and unit tests — only a full context load catches it.
 *
 * Profile "test": skips RateLimitFilter (@Profile("!test")) and other prod-only components
 * so the context loads without external dependencies (DB, Redis, etc.) where possible.
 */
@SpringBootTest
@ActiveProfiles("test")
class ApplicationContextSmokeTest {

    /**
     * If the ApplicationContext fails to load (missing bean, misconfigured class, etc.),
     * Spring throws an exception before this method body runs — the test fails with a
     * clear NoSuchBeanDefinitionException or similar diagnostic message.
     */
    @Test
    void contextLoads() {
        // No assertions needed: Spring itself validates the context during @SpringBootTest startup.
        // A healthy context = this test passes; any bean wiring error = explicit failure.
    }
}
