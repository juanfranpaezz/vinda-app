package com.vinda.vinda.aspect;

import org.aspectj.lang.annotation.Aspect;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.stereotype.Component;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for WabRateLimitAspect.
 *
 * Uses a minimal Spring slice context (no JPA/MySQL required) — SpringJUnitConfig
 * loads only WabRateLimitAspect + WabRateLimitConfig + TestService beans.
 * This avoids the full @SpringBootTest context that triggers Hibernate DDL.
 *
 * Verifies:
 * - Happy path under limit (CONSUMER_PAIR and COMPANY_TOTAL)
 * - CONSUMER_PAIR quota exceeded after N calls
 * - COMPANY_TOTAL quota exceeded after N calls
 * - Bucket independence: different keys don't share quota
 * - Missing required parameters throw IllegalArgumentException
 *
 * Created: 2026-04-20
 */
@SpringJUnitConfig(WabRateLimitAspectTest.TestConfig.class)
@TestPropertySource(properties = {
        "wab.rate-limit.consumer-daily=3",  // Low limit for easy testing
        "wab.rate-limit.company-daily=5"    // Low limit for easy testing
})
class WabRateLimitAspectTest {

    @Autowired
    private WabRateLimitConfig config;

    @Autowired
    private TestService testService;

    @BeforeEach
    void setUp() {
        // Verify config loaded correctly with test overrides
        assertEquals(3, config.getConsumerDailyLimit());
        assertEquals(5, config.getCompanyDailyLimit());
    }

    @Test
    void testConsumerPairLimit_HappyPath() {
        Long companyId = 1L;
        String phone = "+5491112345678";

        // First 3 calls should succeed (limit = 3)
        assertDoesNotThrow(() -> testService.sendMessageConsumerPair(companyId, phone));
        assertDoesNotThrow(() -> testService.sendMessageConsumerPair(companyId, phone));
        assertDoesNotThrow(() -> testService.sendMessageConsumerPair(companyId, phone));

        // 4th call should fail
        WabQuotaExceededException ex = assertThrows(WabQuotaExceededException.class,
                () -> testService.sendMessageConsumerPair(companyId, phone));

        assertEquals("CONSUMER_PAIR", ex.getQuotaType());
        assertTrue(ex.getKey().contains(companyId.toString()));
    }

    @Test
    void testConsumerPairLimit_DifferentPairsIndependent() {
        Long companyId1 = 10L;
        Long companyId2 = 20L;
        String phone1 = "+5491112345678";
        String phone2 = "+5491187654321";

        // Exhaust quota for pair (companyId1, phone1)
        assertDoesNotThrow(() -> testService.sendMessageConsumerPair(companyId1, phone1));
        assertDoesNotThrow(() -> testService.sendMessageConsumerPair(companyId1, phone1));
        assertDoesNotThrow(() -> testService.sendMessageConsumerPair(companyId1, phone1));
        assertThrows(WabQuotaExceededException.class,
                () -> testService.sendMessageConsumerPair(companyId1, phone1));

        // Different phone, same company — independent bucket, should still work
        assertDoesNotThrow(() -> testService.sendMessageConsumerPair(companyId1, phone2));
        assertDoesNotThrow(() -> testService.sendMessageConsumerPair(companyId1, phone2));

        // Different company, same phone — independent bucket, should still work
        assertDoesNotThrow(() -> testService.sendMessageConsumerPair(companyId2, phone1));
        assertDoesNotThrow(() -> testService.sendMessageConsumerPair(companyId2, phone1));
    }

    @Test
    void testCompanyTotalLimit_HappyPath() {
        Long companyId = 30L;

        // First 5 calls should succeed (limit = 5)
        for (int i = 0; i < 5; i++) {
            assertDoesNotThrow(() -> testService.sendMessageCompanyTotal(companyId));
        }

        // 6th call should fail
        WabQuotaExceededException ex = assertThrows(WabQuotaExceededException.class,
                () -> testService.sendMessageCompanyTotal(companyId));

        assertEquals("COMPANY_TOTAL", ex.getQuotaType());
        assertEquals(companyId.toString(), ex.getKey());
    }

    @Test
    void testCompanyTotalLimit_DifferentCompaniesIndependent() {
        Long companyId1 = 40L;
        Long companyId2 = 50L;

        // Exhaust company1 quota
        for (int i = 0; i < 5; i++) {
            assertDoesNotThrow(() -> testService.sendMessageCompanyTotal(companyId1));
        }
        assertThrows(WabQuotaExceededException.class,
                () -> testService.sendMessageCompanyTotal(companyId1));

        // Company2 quota is independent — should still work
        for (int i = 0; i < 5; i++) {
            assertDoesNotThrow(() -> testService.sendMessageCompanyTotal(companyId2));
        }
        // Company2 now also exhausted
        assertThrows(WabQuotaExceededException.class,
                () -> testService.sendMessageCompanyTotal(companyId2));
    }

    @Test
    void testMissingCompanyIdParameter() {
        // Method without companyId parameter should throw IllegalArgumentException
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> testService.sendMessageMissingCompanyId("+5491112345678"));

        assertTrue(ex.getMessage().contains("companyId"));
    }

    @Test
    void testMissingConsumerPhoneParameter() {
        // CONSUMER_PAIR without consumerPhone should throw IllegalArgumentException
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> testService.sendMessageMissingPhone(100L));

        assertTrue(ex.getMessage().contains("consumerPhone"));
    }

    // ── Minimal Spring context: only aspect + config + test service bean ────────

    /**
     * Slim test configuration: loads only the beans needed to test the aspect.
     * No JPA, no DataSource, no MySQL required.
     *
     * @EnableAspectJAutoProxy: activates AOP proxy so @WabRateLimited interception works.
     */
    @Configuration
    @EnableAspectJAutoProxy
    static class TestConfig {

        @Bean
        public WabRateLimitConfig wabRateLimitConfig() {
            return new WabRateLimitConfig();
        }

        @Bean
        public WabRateLimitAspect wabRateLimitAspect(WabRateLimitConfig config) {
            return new WabRateLimitAspect(config);
        }

        @Bean
        public TestService testService() {
            return new TestService();
        }
    }

    /**
     * Test service with annotated methods.
     * Must be a Spring-managed bean so that AOP proxying applies.
     */
    static class TestService {

        @WabRateLimited(type = WabRateLimited.RateLimitType.CONSUMER_PAIR)
        public void sendMessageConsumerPair(Long companyId, String consumerPhone) {
            // Simulates WAB outbound call (aspect intercepts before execution)
        }

        @WabRateLimited(type = WabRateLimited.RateLimitType.COMPANY_TOTAL)
        public void sendMessageCompanyTotal(Long companyId) {
            // Simulates WAB outbound call — no consumerPhone needed for COMPANY_TOTAL
        }

        @WabRateLimited(type = WabRateLimited.RateLimitType.CONSUMER_PAIR)
        public void sendMessageMissingCompanyId(String consumerPhone) {
            // Missing companyId — aspect should throw IllegalArgumentException
        }

        @WabRateLimited(type = WabRateLimited.RateLimitType.CONSUMER_PAIR)
        public void sendMessageMissingPhone(Long companyId) {
            // Missing consumerPhone for CONSUMER_PAIR — aspect should throw IllegalArgumentException
        }
    }
}
